// Validation des champs d'une mutation (SYN-17, docs/criteres.md ; liste des champs : docs/contrat-synchro.md).
// Le serveur ne corrige rien : une valeur hors règle fait refuser le lot, pour ne jamais écrire autre chose
// que ce que le téléphone a enregistré.

type Regle = (valeur: unknown) => boolean;
export type Entite = "produit" | "recette";

// Le même plafond pour tous les textes, en points de code Unicode : 😀 compte pour un.
export const PLAFOND_TEXTE = 10_000;

function texte(valeur: unknown): valeur is string {
  if (typeof valeur !== "string") return false;
  // Un point de code occupe une ou deux unités : on ne compte que si la longueur laisse un doute.
  if (valeur.length <= PLAFOND_TEXTE) return true;
  return valeur.length <= 2 * PLAFOND_TEXTE && [...valeur].length <= PLAFOND_TEXTE;
}

const vrai: Regle = (valeur) => valeur === true;
const note: Regle = (valeur) => valeur === "super" || valeur === "bon" || valeur === "pas_bon";
// Page et lien, sous la forme que le formulaire enregistre (RCT-04).
const page: Regle = (valeur) => typeof valeur === "string" && /^([1-9][0-9]{0,3})?$/.test(valeur);
// Code-barres d'un produit scanné ou saisi (SCN-07, SCN-16) : 8 ou 13 chiffres ASCII. La clé est contrôlée
// par le téléphone, qui ne garde qu'un code lu par le scanner ou accepté par SCN-16.
const codeBarres: Regle = (valeur) => typeof valeur === "string" && /^([0-9]{8}|[0-9]{13})$/.test(valeur);
const lien: Regle = (valeur) =>
  texte(valeur) && (valeur === "" || (/^https?:\/\//i.test(valeur) && valeur.trim() === valeur));

// Bloc source d'une recette (RCT-03) : une seule valeur, son type et les seuls champs de ce type, facultatifs.
const SOURCES = new Map<unknown, Map<string, Regle>>([
  ["insta", new Map([["lien", lien]])],
  ["livre", new Map([["livre", texte], ["page", page]])],
  ["adaptee", new Map([["origine", texte]])],
]);

const source: Regle = (valeur) => {
  if (typeof valeur !== "object" || valeur === null || Array.isArray(valeur)) return false;
  const { type, ...champs } = valeur as Record<string, unknown>;
  const regles = SOURCES.get(type);
  return regles !== undefined && respecte(champs, regles);
};

// `creation` et `supprimee` ne valent que `true` : leur HLC est la date de création (LIS-06) et celle de la
// pierre tombale (SYN-08).
const CHAMPS: Record<Entite, Map<string, Regle>> = {
  produit: new Map<string, Regle>([
    ["nom", texte],
    ["marque", texte],
    ["categorie", texte],
    ["note", (valeur) => valeur === null || note(valeur)],
    ["avis", texte],
    ["lieu_achat", texte],
    ["code_barres", codeBarres],
    // Fiche préremplie par Open Food Facts : elle porte le lien ODbL (FPR-13).
    ["off", vrai],
    ["creation", vrai],
  ]),
  recette: new Map<string, Regle>([
    ["nom", texte],
    ["source", source],
    ["note", note],
    ["ajustements", texte],
    ["creation", vrai],
  ]),
};

function respecte(champs: Record<string, unknown>, regles: Map<string, Regle>): boolean {
  return Object.entries(champs).every(([nom, valeur]) => regles.get(nom)?.(valeur) === true);
}

export function estEntite(x: unknown): x is Entite {
  return x === "produit" || x === "recette";
}

// Une suppression ne porte rien d'autre : la fiche n'a plus de champ ensuite.
export function champsValides(entite: Entite, champs: Record<string, unknown>): boolean {
  if ("supprimee" in champs) return champs.supprimee === true && Object.keys(champs).length === 1;
  return Object.keys(champs).length > 0 && respecte(champs, CHAMPS[entite]);
}
