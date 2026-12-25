// SYN-16 (docs/criteres.md), niveau W : un envoi de photo refusé n'écrit rien dans R2. Les exemples sont ceux de la ligne.
import { describe, expect, it } from "vitest";
import { ADRESSE, appelerLeWorker, enroler, envoyer, etatDuServeur, mutation, suffixe } from "./outils";
import { clesR2, creerProduit, envoyerPhoto, hlc, jpeg, lirePhoto, poste } from "./photos";

describe("SYN-16 : photos refusées", () => {
  const png = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  const flux = () => new Response(jpeg()).body!.pipeThrough(new TransformStream());

  it.each<[string, () => Uint8Array<ArrayBuffer> | ReadableStream, string | undefined]>([
    ["sans Content-Length", flux, undefined],
    ["JPEG de 2 000 001 octets", () => jpeg(2_000_001), undefined],
    ["JPEG de 2 000 001 octets annoncé plus petit", () => jpeg(2_000_001), "1000"],
    ["fichier PNG", () => png, undefined],
    ["fichier vide", () => new Uint8Array(0), undefined],
    ["signature coupée", () => new Uint8Array([0xff, 0xd8]), undefined],
    ["Content-Length illisible", () => jpeg(), "mille"],
  ])("%s : 422 qui nomme la fiche, aucun objet R2", async (_cas, corps, longueur) => {
    const p = await poste();
    const fiche = await creerProduit(p);

    const reponse = await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), corps(), { longueur });

    expect(reponse.status, "SYN-16 : statut").toBe(422);
    expect(await reponse.json()).toEqual({ refusee: fiche });
    expect(await clesR2(fiche), "SYN-16 : objets R2").toEqual([]);
    expect(await etatDuServeur(p.carnet)).toEqual({ [fiche]: { creation: true } });
  });

  it("corps sans fin sous un petit Content-Length : 422, lecture arrêtée à la longueur annoncée", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    let fournis = 0;
    const sansFin = new ReadableStream<Uint8Array>({
      pull(sortie) {
        // Garde-fou du test : 10 Mo, puis la fin.
        if (fournis >= 10_000_000) return sortie.close();
        fournis += 100_000;
        sortie.enqueue(jpeg(100_000));
      },
    });

    const reponse = await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), sansFin, { longueur: "150000" });

    expect(reponse.status, "SYN-16 : statut").toBe(422);
    expect(fournis, "SYN-16 : octets lus").toBeLessThan(1_000_000);
    expect(await clesR2(fiche), "SYN-16 : objets R2").toEqual([]);
  });

  it("fiche d'un autre carnet : 403, en envoi comme en lecture", async () => {
    const [k1, k2] = [await poste(), await poste()];
    const fiche = await creerProduit(k2);

    const reponse = await envoyerPhoto(k1.jeton, fiche, hlc(2, k1.appareil), jpeg());
    expect(reponse.status, "SYN-16 : statut d'un autre carnet").toBe(403);
    expect(await reponse.json()).toEqual({ refusee: fiche });
    expect(await clesR2(fiche), "SYN-16 : objets R2").toEqual([]);

    const cle = `${fiche}/${hlc(2, k2.appareil)}`;
    expect((await envoyerPhoto(k2.jeton, fiche, hlc(2, k2.appareil), jpeg())).status).toBe(200);
    expect((await lirePhoto(k1.jeton, cle)).status, "SYN-16 : lecture d'un autre carnet").toBe(404);
    expect((await lirePhoto(k2.jeton, cle)).status).toBe(200);
  });

  it("fiche supprimée, inconnue, ou recette ; HLC mal formée ou d'un autre appareil : 422", async () => {
    const p = await poste();
    const supprimee = await creerProduit(p);
    await envoyer(p.jeton, [mutation(p.carnet, p.appareil, { fiche: supprimee, hlc: hlc(2, p.appareil), champs: { supprimee: true } })]);
    const recette = await creerProduit(p, "recette");
    const produit = await creerProduit(p);

    for (const [fiche, heure] of [
      [supprimee, hlc(3, p.appareil)],
      [crypto.randomUUID(), hlc(3, p.appareil)],
      ["pas-un-uuid", hlc(3, p.appareil)],
      [recette, hlc(3, p.appareil)],
      [produit, "demain"],
      [produit, hlc(3, "un-autre-appareil")],
    ]) {
      const reponse = await envoyerPhoto(p.jeton, fiche, heure, jpeg());
      expect(reponse.status, "SYN-16 : statut").toBe(422);
      expect(await reponse.json()).toEqual({ refusee: fiche });
      expect(await clesR2(fiche), "SYN-16 : objets R2").toEqual([]);
    }
  });

  it("champ `photo` dans /sync/push : 422, seul le serveur le pose", async () => {
    const p = await poste();
    const visee = mutation(p.carnet, p.appareil, { champs: { creation: true, photo: { cle: "x" } } });
    const reponse = await envoyer(p.jeton, [visee]);
    expect(reponse.status, "SYN-16 : statut").toBe(422);
    expect(await reponse.json()).toEqual({ refusee: visee.id });
  });

  it("sans jeton : 401 ; autre méthode ou autre chemin : 404", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    const cle = `${fiche}/${hlc(2, p.appareil)}`;
    expect((await envoyerPhoto("", fiche, hlc(2, p.appareil), jpeg())).status).toBe(401);
    expect((await lirePhoto("", cle)).status).toBe(401);
    expect((await lirePhoto(p.jeton, cle)).status, "photo absente").toBe(404);
    expect((await lirePhoto(p.jeton, fiche)).status, "clé sans HLC").toBe(404);
    const suppression = new Request(`${ADRESSE}/photos/${cle}`, { method: "DELETE", headers: { Authorization: `Bearer ${p.jeton}` } });
    expect((await appelerLeWorker(suppression)).status).toBe(404);
  });
});

describe("SYN-16 : photo acceptée", () => {
  it("JPEG de 2 000 000 octets : 200, rendu tel quel à l'autre membre du carnet", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    const image = jpeg(2_000_000, 7);

    const reponse = await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), image);

    expect(reponse.status, "SYN-16 : statut").toBe(200);
    const cle = `${fiche}/${hlc(2, p.appareil)}`;
    expect(await reponse.json()).toEqual({ photo: { cle }, heure: expect.any(Number) });
    const autre = await enroler("autre", p.utilisateur);
    const lue = await lirePhoto(autre.jeton, cle);
    expect(lue.status).toBe(200);
    expect(lue.headers.get("Content-Type")).toBe("image/jpeg");
    expect(new Uint8Array(await lue.arrayBuffer())).toEqual(image);
  });
});

describe("SYN-16 : authentification avant tout", () => {
  it("un jeton inconnu ne lit rien", async () => {
    expect((await lirePhoto(suffixe("jeton-inconnu-assez-long-pour-la-forme"), "a/b")).status).toBe(401);
  });
});
