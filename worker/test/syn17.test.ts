// SYN-17 (docs/criteres.md), niveau W : le serveur valide chaque mutation ; une valeur hors règle fait refuser
// le lot (422), la réponse nomme la mutation, rien n'est écrit. Les exemples sont ceux de la ligne.
import { describe, expect, it } from "vitest";
import { creerCarnet, enroler, envoyer, etatDuServeur, mutation, suffixe } from "./outils";

const EMOJI = "\u{1F600}";

async function essayer(entite: string, champs: Record<string, unknown>) {
  const utilisateur = suffixe("utilisateur");
  const carnet = await creerCarnet("carnet", [utilisateur]);
  const { jeton, appareil } = await enroler("appareil", utilisateur);
  const visee = mutation(carnet, appareil, { entite, champs });
  const reponse = await envoyer(jeton, [mutation(carnet, appareil), visee]);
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
    ["page 84", "recette", livre("84")],
    ["page vide", "recette", livre("")],
    ["livre sans champ", "recette", { source: { type: "livre" } }],
    ["lien en majuscules", "recette", insta("HTTPS://www.instagram.com/p/abc")],
    ["lien vide", "recette", insta("")],
    ["recette adaptée", "recette", { source: { type: "adaptee", origine: "Blanquette de veau" } }],
  ])("%s", async (_cas, entite, champs) => {
    const { reponse, visee, etat } = await essayer(entite, champs);
    expect(reponse.status, "SYN-17 : statut").toBe(200);
    expect(etat[visee.fiche], "SYN-17 : écrit tel quel").toEqual(champs);
  });
});
