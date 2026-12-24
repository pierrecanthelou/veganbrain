// SYN-17 (docs/criteres.md), niveau W : le serveur valide chaque mutation ; une valeur hors règle fait refuser
// le lot (422), la réponse nomme la mutation, rien n'est écrit. Les exemples sont ceux de la ligne.
import { describe, expect, it } from "vitest";
import { creerCarnet, enroler, envoyer, etatDuServeur, mutation, suffixe } from "./outils";

const EMOJI = "\u{1F600}";

async function essayer(entite: string, champs: Record<string, unknown>) {
  const utilisateur = suffixe("utilisateur");
  const carnet = await creerCarnet("carnet", [utilisateur]);
  const { jeton, appareil } = await enroler("appareil", utilisateur);
  // La fiche est créée juste avant, dans le même lot : seule la valeur éprouvée peut faire refuser la mutation.
  const creation = mutation(carnet, appareil, { entite, champs: { creation: true } });
  const visee = mutation(carnet, appareil, { entite, fiche: creation.fiche, hlc: `001797148800000-00002-${appareil}`, champs });
  const reponse = await envoyer(jeton, [creation, visee]);
  return { reponse, visee, etat: await etatDuServeur(carnet) };
}

const livre = (page: unknown) => ({ source: { type: "livre", page } });
const insta = (lien: unknown) => ({ source: { type: "insta", lien } });

describe("SYN-17 : valeurs refusées", () => {
  it.each<[string, string, Record<string, unknown>]>([
    ["note inconnue", "produit", { note: "Excellent" }],
    ["note d'un autre type", "produit", { note: 1 }],
    ["recette sans note", "recette", { note: null }],
    ["champ inconnu", "produit", { prix: 3 }],
    ["champ d'un produit sur une recette", "recette", { marque: "Coco & Compagnie" }],
    ["champ d'une recette sur un produit", "produit", { ajustements: "" }],
    ["champ hérité d'Object", "produit", { constructor: "x" }],
    ["nom qui n'est pas un texte", "produit", { nom: null }],
    ["avis de 10 001 caractères", "produit", { avis: "a".repeat(10_001) }],
    ["avis de 10 001 émojis", "produit", { avis: EMOJI.repeat(10_001) }],
    ["ajustements de 10 001 caractères", "recette", { ajustements: "a".repeat(10_001) }],
    ["création à faux", "produit", { creation: false }],
    ["suppression annulée", "produit", { supprimee: false }],
    ["suppression avec un autre champ", "produit", { supprimee: true, note: "bon" }],
    ["source en texte", "recette", { source: "livre" }],
    ["source de type « blog »", "recette", { source: { type: "blog" } }],
    ["source sans type", "recette", { source: {} }],
    ["source de type « constructor »", "recette", { source: { type: "constructor" } }],
    ["livre qui porte un lien, même vide", "recette", { source: { type: "livre", lien: "" } }],
    ["titre de livre trop long", "recette", { source: { type: "livre", livre: "a".repeat(10_001) } }],
    ["page 084", "recette", livre("084")],
    ["page 0", "recette", livre("0")],
    ["page 12345", "recette", livre("12345")],
    ["page 84-85", "recette", livre("84-85")],
    ["page en chiffres arabes orientaux", "recette", livre("٨٤")],
    ["page suivie d'un saut de ligne", "recette", livre("84\n")],
    ["page en nombre", "recette", livre(84)],
    ["lien sans protocole", "recette", insta("instagram.com/p/abc")],
    ["lien précédé d'une espace", "recette", insta(" https://www.instagram.com/p/abc")],
    ["lien suivi d'une espace", "recette", insta("https://www.instagram.com/p/abc ")],
    ["code-barres de 5 chiffres", "produit", { code_barres: "12345" }],
    ["code-barres de 12 chiffres", "produit", { code_barres: "200000000000" }],
    ["code-barres en nombre", "produit", { code_barres: 2000000000008 }],
    ["code-barres suivi d'une espace", "produit", { code_barres: "2000000000008 " }],
    ["code-barres en chiffres arabes orientaux", "produit", { code_barres: "٢٠٠٠٠٠٠٤" }],
    ["code-barres vide", "produit", { code_barres: "" }],
    ["code-barres sur une recette", "recette", { code_barres: "2000000000008" }],
    ["données OFF à faux", "produit", { off: false }],
    ["données OFF sur une recette", "recette", { off: true }],
  ])("%s", async (_cas, entite, champs) => {
    const { reponse, visee, etat } = await essayer(entite, champs);
    expect(reponse.status, "SYN-17 : statut").toBe(422);
    expect(await reponse.json()).toEqual({ refusee: visee.id });
    expect(etat, "SYN-17 : rien d'écrit").toEqual({});
  });
});

describe("SYN-17 : valeurs acceptées", () => {
  it.each<[string, string, Record<string, unknown>]>([
    ["avis de 10 000 caractères", "produit", { avis: "a".repeat(10_000) }],
    ["avis de 10 000 émojis", "produit", { avis: EMOJI.repeat(10_000) }],
    ["produit sans note", "produit", { note: null }],
    ["produit sans nom (SCN-15)", "produit", { nom: "" }],
    ["tous les champs d'un produit", "produit", { nom: "Tofu", marque: "", categorie: "", note: "super", avis: "", lieu_achat: "", creation: true }],
    ["code-barres EAN-13 (SCN-07)", "produit", { code_barres: "2000000000008" }],
    ["code-barres EAN-8 (SCN-16)", "produit", { code_barres: "20000004" }],
    ["produit prérempli par OFF (FPR-13)", "produit", { nom: "Tofu", code_barres: "2000000000008", off: true }],
    ["page 84", "recette", livre("84")],
    ["page vide", "recette", livre("")],
    ["livre sans champ", "recette", { source: { type: "livre" } }],
    ["lien en majuscules", "recette", insta("HTTPS://www.instagram.com/p/abc")],
    ["lien vide", "recette", insta("")],
    ["recette adaptée", "recette", { source: { type: "adaptee", origine: "Blanquette de veau" } }],
  ])("%s", async (_cas, entite, champs) => {
    const { reponse, visee, etat } = await essayer(entite, champs);
    expect(reponse.status, "SYN-17 : statut").toBe(200);
    expect(etat[visee.fiche], "SYN-17 : écrit tel quel").toEqual({ creation: true, ...champs });
  });
});

// Revue Codex T1-R1 du 2026-12-19 : sans `creation`, la fiche n'a pas de date d'ajout (LIS-06) et le téléphone
// ne l'affiche pas. Le serveur refuse donc de créer une fiche par une mutation qui ne la porte pas.
describe("SYN-17 : première mutation d'une fiche", () => {
  async function appareilEtCarnet() {
    const utilisateur = suffixe("utilisateur");
    const carnet = await creerCarnet("carnet", [utilisateur]);
    return { carnet, ...(await enroler("appareil", utilisateur)) };
  }

  it.each<[string, Record<string, unknown>]>([
    ["modification", { note: "bon" }],
    ["suppression", { supprimee: true }],
  ])("%s d'une fiche inconnue : 422 qui la nomme, rien n'est écrit", async (_cas, champs) => {
    const { carnet, jeton, appareil } = await appareilEtCarnet();
    const orpheline = mutation(carnet, appareil, { champs });

    const reponse = await envoyer(jeton, [mutation(carnet, appareil), orpheline]);

    expect(reponse.status, "SYN-17 : statut sans création").toBe(422);
    expect(await reponse.json()).toEqual({ refusee: orpheline.id });
    expect(await etatDuServeur(carnet), "SYN-17 : rien d'écrit").toEqual({});
  });

  it("modification placée avant la création dans le lot : 422 ; après elle, ou dans un lot suivant : 200", async () => {
    const { carnet, jeton, appareil } = await appareilEtCarnet();
    const creation = mutation(carnet, appareil);
    const suite = mutation(carnet, appareil, { fiche: creation.fiche, hlc: `001797148800000-00002-${appareil}`, champs: { note: "super" } });

    const alEnvers = await envoyer(jeton, [suite, creation]);
    expect(alEnvers.status, "SYN-17 : statut sans création").toBe(422);
    expect(await alEnvers.json()).toEqual({ refusee: suite.id });

    expect((await envoyer(jeton, [creation, suite])).status).toBe(200);
    expect((await envoyer(jeton, [{ ...suite, id: suffixe("mutation"), hlc: `001797148800000-00003-${appareil}`, champs: { avis: "Bon." } }])).status).toBe(200);
    expect(await etatDuServeur(carnet)).toEqual({ [creation.fiche]: { creation: true, note: "super", avis: "Bon." } });
  });
});

// Revue Codex T2-R1 du 2026-12-19 : les champs admis dépendent de l'entité annoncée par la mutation. Une
// entité qui n'est pas celle de la fiche laisserait écrire la source d'une recette sur un produit.
describe("SYN-17 : entité d'une fiche", () => {
  async function ficheCreee(entite: string) {
    const utilisateur = suffixe("utilisateur");
    const carnet = await creerCarnet("carnet", [utilisateur]);
    const { jeton, appareil } = await enroler("appareil", utilisateur);
    const creation = mutation(carnet, appareil, { entite });
    const suite = (autres: Parameters<typeof mutation>[2]) =>
      mutation(carnet, appareil, { fiche: creation.fiche, hlc: `001797148800000-00002-${appareil}`, ...autres });
    return { carnet, jeton, creation, suite };
  }

  it.each<[string, string, string, Record<string, unknown>]>([
    ["source d'une recette sur un produit", "produit", "recette", { source: { type: "livre", page: "84" } }],
    ["marque d'un produit sur une recette", "recette", "produit", { marque: "Coco & Compagnie" }],
    ["champ commun aux deux entités", "produit", "recette", { note: "super" }],
    ["suppression", "produit", "recette", { supprimee: true }],
  ])("%s : 422 qui la nomme, la fiche ne change pas", async (_cas, entite, autre, champs) => {
    const { carnet, jeton, creation, suite } = await ficheCreee(entite);
    expect((await envoyer(jeton, [creation])).status).toBe(200);
    const avant = suite({ entite, champs: { nom: "Nuggets de blé" } });
    const visee = suite({ entite: autre, champs });

    const reponse = await envoyer(jeton, [avant, visee]);

    expect(reponse.status, "SYN-17 : statut d'une autre entité").toBe(422);
    expect(await reponse.json()).toEqual({ refusee: visee.id });
    expect(await etatDuServeur(carnet), "SYN-17 : rien d'écrit").toEqual({ [creation.fiche]: creation.champs });
  });

  it("fiche créée plus haut dans le même lot : 422, rien n'est écrit", async () => {
    const { carnet, jeton, creation, suite } = await ficheCreee("produit");
    const visee = suite({ entite: "recette", champs: { ajustements: "Moins de sel." } });

    const reponse = await envoyer(jeton, [creation, visee]);

    expect(reponse.status, "SYN-17 : statut d'une autre entité").toBe(422);
    expect(await reponse.json()).toEqual({ refusee: visee.id });
    expect(await etatDuServeur(carnet), "SYN-17 : rien d'écrit").toEqual({});
  });
});
