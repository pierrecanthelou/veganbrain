// SYN-08 (docs/criteres.md), niveau C, part de la tranche 1 : la suppression gagne sur une modification
// concurrente, et une modification renvoyée longtemps après ne fait pas réapparaître la fiche. La pierre
// tombale est le champ `supprimee` (docs/contrat-synchro.md) ; les autres champs de la fiche sont effacés.
// Même fichier : un produit et une recette ajoutés, modifiés puis supprimés se retrouvent ainsi dans D1.
import { describe, expect, it } from "vitest";
import { ClientSimule } from "./client-simule";
import { appelerLeWorker, creerCarnet, enroler, envoyer, etatDuServeur, mutation, suffixe } from "./outils";

const HEURE = 3_600_000;
const MATIN = Date.UTC(2026, 11, 19, 8);

async function deuxClients() {
  const ua = suffixe("utilisateur-a");
  const ub = suffixe("utilisateur-b");
  const carnet = await creerCarnet("carnet", [ua, ub]);
  const a = await enroler("appareil-a", ua);
  const b = await enroler("appareil-b", ub);
  return {
    carnet,
    a: new ClientSimule(a.appareil, a.jeton, appelerLeWorker),
    b: new ClientSimule(b.appareil, b.jeton, appelerLeWorker),
  };
}

const PRODUIT = { nom: "Nuggets de blé", marque: "Atelier du Blé", note: "pas_bon", avis: "Trop secs.", creation: true };
const RECETTE = { nom: "Chili sin carne", source: { type: "livre" }, note: "bon", ajustements: "Avec du seitan.", creation: true };

describe("SYN-08 : la suppression gagne", () => {
  it.each([
    ["la suppression arrive d'abord, la note est plus récente", true, 3],
    ["la note arrive d'abord, la note est plus récente", false, 3],
    ["la suppression arrive d'abord, six mois après", true, 24 * 180],
    ["la note arrive d'abord, la suppression est plus récente", false, 1],
  ])("%s", async (_cas, suppressionDabord, heuresDeLaNote) => {
    const { carnet, a, b } = await deuxClients();
    const fiche = crypto.randomUUID();
    a.modifier(carnet, fiche, PRODUIT, MATIN);
    await a.synchroniser();
    await b.synchroniser();

    a.modifier(carnet, fiche, { supprimee: true }, MATIN + 2 * HEURE);
    b.modifier(carnet, fiche, { note: "bon" }, MATIN + heuresDeLaNote * HEURE);
    for (const client of suppressionDabord ? [a, b, a] : [b, a, b]) await client.synchroniser();

    const attendu = { [fiche]: { supprimee: true } };
    expect(await etatDuServeur(carnet), "SYN-08 : fiche sur le serveur").toEqual(attendu);
    expect(a.etat(carnet), "SYN-08 : fiche chez A").toEqual(attendu);
    expect(b.etat(carnet), "SYN-08 : fiche chez B").toEqual(attendu);
  });

  it("un nouveau téléphone ne reçoit que la pierre tombale", async () => {
    const utilisateur = suffixe("utilisateur");
    const carnet = await creerCarnet("carnet", [utilisateur]);
    const un = await enroler("appareil-1", utilisateur);
    const deux = await enroler("appareil-2", utilisateur);
    const client = new ClientSimule(un.appareil, un.jeton, appelerLeWorker);
    const fiche = crypto.randomUUID();
    client.modifier(carnet, fiche, PRODUIT, MATIN);
    client.modifier(carnet, fiche, { supprimee: true }, MATIN + HEURE);
    await client.synchroniser();

    const recus = await new ClientSimule(deux.appareil, deux.jeton, appelerLeWorker).tirer();

    expect(recus.map((c) => c.champ), "SYN-08 : champs reçus").toEqual(["supprimee"]);
  });
});

describe("tranche 1 : ajouter, modifier, supprimer se retrouve dans D1", () => {
  it.each([
    ["produit", PRODUIT, { note: null, avis: "" }],
    ["recette", RECETTE, { note: "super", source: { type: "insta" } }],
  ] as const)("%s", async (entite, creation, changement) => {
    const { carnet, a, b } = await deuxClients();
    const fiche = crypto.randomUUID();

    a.modifier(carnet, fiche, creation, MATIN, entite);
    await a.synchroniser();
    expect(await etatDuServeur(carnet), "ajout").toEqual({ [fiche]: creation });

    a.modifier(carnet, fiche, changement, MATIN + HEURE, entite);
    await a.synchroniser();
    await b.synchroniser();
    expect(await etatDuServeur(carnet), "modification").toEqual({ [fiche]: { ...creation, ...changement } });
    expect(b.etat(carnet), "modification reçue par l'autre téléphone").toEqual({ [fiche]: { ...creation, ...changement } });

    a.modifier(carnet, fiche, { supprimee: true }, MATIN + 2 * HEURE, entite);
    await a.synchroniser();
    expect(await etatDuServeur(carnet), "suppression").toEqual({ [fiche]: { supprimee: true } });
  });
});

describe("renvoi d'un lot dont la réponse s'est perdue (part de SYN-03)", () => {
  it("accusé une seconde fois, sans rien changer ni réémettre", async () => {
    const utilisateur = suffixe("utilisateur");
    const carnet = await creerCarnet("carnet", [utilisateur]);
    const { jeton, appareil } = await enroler("appareil", utilisateur);
    const lot = [mutation(carnet, appareil, { champs: PRODUIT })];
    const client = new ClientSimule(appareil, jeton, appelerLeWorker);
    expect((await envoyer(jeton, lot)).status).toBe(200);
    expect((await client.tirer()).length).toBe(Object.keys(PRODUIT).length);

    const reponse = await envoyer(jeton, lot);

    expect(reponse.status).toBe(200);
    expect(((await reponse.json()) as { acceptees: string[] }).acceptees).toEqual([lot[0].id]);
    expect(await client.tirer(), "aucun changement réémis").toEqual([]);
  });

  it("la date de création (LIS-06) ne change plus, même sur un envoi plus récent", async () => {
    const utilisateur = suffixe("utilisateur");
    const carnet = await creerCarnet("carnet", [utilisateur]);
    const { jeton, appareil } = await enroler("appareil", utilisateur);
    const premiere = mutation(carnet, appareil, { champs: PRODUIT });
    await envoyer(jeton, [premiere]);
    await envoyer(jeton, [
      mutation(carnet, appareil, { fiche: premiere.fiche, hlc: `001797999900000-00000-${appareil}`, champs: { creation: true } }),
    ]);
    const recus = await new ClientSimule(appareil, jeton, appelerLeWorker).tirer();
    expect(recus.find((c) => c.champ === "creation")?.hlc).toBe(premiere.hlc);
  });
});

describe("heure du serveur dans chaque réponse (SYN-04, SYN-05)", () => {
  it("push, push vide et pull la portent", async () => {
    const utilisateur = suffixe("utilisateur");
    const carnet = await creerCarnet("carnet", [utilisateur]);
    const { jeton, appareil } = await enroler("appareil", utilisateur);
    const avant = Date.now();
    const pull = new Request("https://api.veganbrain.invalid/sync/pull", { headers: { Authorization: `Bearer ${jeton}` } });
    const reponses = [await envoyer(jeton, [mutation(carnet, appareil)]), await envoyer(jeton, []), await appelerLeWorker(pull)];
    for (const reponse of reponses) {
      const { heure } = (await reponse.json()) as { heure: number };
      expect(heure).toBeGreaterThanOrEqual(avant);
      expect(heure).toBeLessThanOrEqual(Date.now());
    }
  });
});
