// SYN-12 et SUP-03 (docs/criteres.md), part du serveur : une fiche n'a qu'un objet R2, celui de sa photo en place ;
// l'ancien est effacé au changement, le dernier à la suppression.
import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import { ADRESSE, appelerLeWorker, enroler, envoyer, etatDuServeur, mutation } from "./outils";
import { clesR2, creerProduit, envoyerPhoto, hlc, jpeg, lirePhoto, poste, type Poste } from "./photos";

const supprimer = (p: Poste, fiche: string, compteur: number) =>
  envoyer(p.jeton, [mutation(p.carnet, p.appareil, { fiche, hlc: hlc(compteur, p.appareil), champs: { supprimee: true } })]);

async function verifier(p: Poste, fiche: string, photo: { cle: string; off?: true }) {
  expect((await etatDuServeur(p.carnet))[fiche].photo, "SYN-12 : photo de la fiche").toEqual(photo);
  expect(await clesR2(fiche), "SYN-12 : objets R2").toEqual([photo.cle]);
}

describe("SYN-12 : photo d'une fiche", () => {
  it("le changement de photo part dans le pull et efface l'ancien objet", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), jpeg());
    expect((await envoyerPhoto(p.jeton, fiche, hlc(3, p.appareil), jpeg())).status).toBe(200);

    const cle = `${fiche}/${hlc(3, p.appareil)}`;
    await verifier(p, fiche, { cle });
    const pull = await appelerLeWorker(new Request(`${ADRESSE}/sync/pull`, { headers: { Authorization: `Bearer ${p.jeton}` } }));
    const { changements } = (await pull.json()) as { changements: { champ: string; valeur: unknown; hlc: string }[] };
    expect(changements.filter((c) => c.champ === "photo")).toMatchObject([{ valeur: { cle }, hlc: hlc(3, p.appareil) }]);
  });

  it("le même envoi répété ne change rien", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    for (let i = 0; i < 2; i += 1) {
      expect((await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), jpeg())).status).toBe(200);
      await verifier(p, fiche, { cle: `${fiche}/${hlc(2, p.appareil)}` });
    }
  });

  // Revue Codex T1-R1 : une clé garde toujours la même image, celle que les téléphones ont en cache.
  it("un envoi sous une clé déjà prise ne remplace pas son image", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), jpeg(1_000, 1));
    expect((await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), jpeg(1_000, 2))).status).toBe(200);

    const cle = `${fiche}/${hlc(2, p.appareil)}`;
    await verifier(p, fiche, { cle });
    const rangee = new Uint8Array(await (await lirePhoto(p.jeton, cle)).arrayBuffer());
    expect(rangee, "SYN-12 : image de la clé").toEqual(jpeg(1_000, 1));
  });

  it("une photo plus ancienne, arrivée après : 200 avec la photo en place, son objet effacé", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    await envoyerPhoto(p.jeton, fiche, hlc(3, p.appareil), jpeg());

    const reponse = await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), jpeg());

    const photo = { cle: `${fiche}/${hlc(3, p.appareil)}` };
    expect(reponse.status).toBe(200);
    expect(await reponse.json()).toMatchObject({ photo });
    await verifier(p, fiche, photo);
  });

  // FPR-09, SCN-14 : l'image d'OFF ne remplace jamais une photo prise ou choisie, quelle que soit l'HLC.
  it("l'image d'OFF cède devant une photo de l'autre téléphone, même plus ancienne", async () => {
    const p = await poste();
    const autre = await enroler("autre", p.utilisateur);
    const fiche = await creerProduit(p);
    await envoyerPhoto(p.jeton, fiche, hlc(5, p.appareil), jpeg(), { off: true });
    await verifier(p, fiche, { cle: `${fiche}/${hlc(5, p.appareil)}/off`, off: true });

    await envoyerPhoto(autre.jeton, fiche, hlc(2, autre.appareil), jpeg());
    const prise = { cle: `${fiche}/${hlc(2, autre.appareil)}` };
    await verifier(p, fiche, prise);

    const reponse = await envoyerPhoto(p.jeton, fiche, hlc(9, p.appareil), jpeg(), { off: true });
    await verifier(p, fiche, prise);
    expect(await reponse.json()).toMatchObject({ photo: prise });
  });

  // Revue Codex T2-R1 : sous une même clé, l'image d'OFF renvoyée comme photo prise repassait devant celle qui l'avait
  // battue, alors que son objet partait à l'effacement.
  it("l'origine fait partie de la clé : une même HLC sous les deux origines donne deux objets", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), jpeg(1_000, 1), { off: true });
    await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), jpeg(1_000, 2));

    const cle = `${fiche}/${hlc(2, p.appareil)}`;
    await verifier(p, fiche, { cle });
    const rangee = new Uint8Array(await (await lirePhoto(p.jeton, cle)).arrayBuffer());
    expect(rangee, "SYN-12 : image de la clé").toEqual(jpeg(1_000, 2));
    expect((await lirePhoto(p.jeton, `${cle}/off`)).status).toBe(404);
  });

  it("deux envois simultanés : il reste un seul objet, celui de la fiche", async () => {
    const p = await poste();
    const fiche = await creerProduit(p);
    await Promise.all([2, 3, 4].map((n) => envoyerPhoto(p.jeton, fiche, hlc(n, p.appareil), jpeg())));
    await verifier(p, fiche, { cle: `${fiche}/${hlc(4, p.appareil)}` });
  });
});

describe("SUP-03 : photo d'une fiche supprimée", () => {
  it("la pierre tombale efface l'objet R2", async () => {
    const p = await poste();
    const [visee, gardee] = [await creerProduit(p), await creerProduit(p)];
    for (const fiche of [visee, gardee]) await envoyerPhoto(p.jeton, fiche, hlc(2, p.appareil), jpeg());

    expect((await supprimer(p, visee, 3)).status).toBe(200);

    expect(await clesR2(visee), "SUP-03 : objets R2").toEqual([]);
    expect((await etatDuServeur(p.carnet))[visee]).toEqual({ supprimee: true });
    expect(await clesR2(gardee)).toHaveLength(1);
  });

  it("un objet laissé par un incident R2 est effacé au push suivant", async () => {
    const p = await poste();
    const orpheline = `${crypto.randomUUID()}/x`;
    await env.PHOTOS.put(orpheline, jpeg());
    await env.DB.prepare("INSERT INTO photos_a_effacer (cle) VALUES (?)").bind(orpheline).run();

    await creerProduit(p);

    expect(await env.PHOTOS.head(orpheline), "SUP-03 : objet en attente").toBeNull();
    expect(await env.DB.prepare("SELECT cle FROM photos_a_effacer WHERE cle = ?").bind(orpheline).first()).toBeNull();
  });
});
