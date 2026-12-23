// Outils communs aux tests de synchro (tâche 22). Les jetons sont tirés au hasard à chaque test : aucun
// jeton, même factice, n'est écrit dans le dépôt. Identifiants suffixés au hasard : le script de CI relance
// Vitest plusieurs fois (témoins), et rien ne garantit que D1 reparte vide d'un lancement à l'autre.
import { env, exports } from "cloudflare:workers";

export const ADRESSE = "https://api.veganbrain.invalid";

export type Appel = (requete: Request) => Promise<Response>;

export const appelerLeWorker: Appel = (requete) => exports.default.fetch(requete);

export function suffixe(nom: string): string {
  return `${nom}-${crypto.randomUUID()}`;
}

function nouveauJeton(): string {
  const octets = crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...octets)).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}

// SHA-256 du jeton en UTF-8, en hexadécimal, calculée ici indépendamment du code du Worker.
export async function empreinte(jeton: string): Promise<string> {
  const condensat = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(jeton));
  return [...new Uint8Array(condensat)].map((o) => o.toString(16).padStart(2, "0")).join("");
}

export async function enroler(nom: string, utilisateur: string): Promise<{ jeton: string; appareil: string }> {
  const jeton = nouveauJeton();
  const appareil = suffixe(nom);
  await env.DB.prepare("INSERT INTO appareils (id, utilisateur, empreinte, cree_le) VALUES (?, ?, ?, ?)")
    .bind(appareil, utilisateur, await empreinte(jeton), "2026-12-13T00:00:00Z")
    .run();
  return { jeton, appareil };
}

// Crée un carnet et y inscrit ses membres. Aucune route ne le fait encore : la création de carnet vient
// avec sa tranche.
export async function creerCarnet(nom: string, membres: string[]): Promise<string> {
  const carnet = suffixe(nom);
  await env.DB.batch([
    env.DB.prepare("INSERT INTO carnets (id) VALUES (?)").bind(carnet),
    ...membres.map((utilisateur) =>
      env.DB.prepare("INSERT INTO membres (carnet, utilisateur) VALUES (?, ?)").bind(carnet, utilisateur),
    ),
  ]);
  return carnet;
}

// État du serveur pour un carnet, sous la même forme que ClientSimule.etat().
export async function etatDuServeur(carnet: string): Promise<Record<string, Record<string, unknown>>> {
  const { results } = await env.DB.prepare(
    `SELECT c.fiche, c.champ, c.valeur FROM champs c JOIN fiches f ON f.id = c.fiche
     WHERE f.carnet = ? ORDER BY c.fiche, c.champ`,
  )
    .bind(carnet)
    .all<{ fiche: string; champ: string; valeur: string }>();
  const etat: Record<string, Record<string, unknown>> = {};
  for (const { fiche, champ, valeur } of results) {
    etat[fiche] ??= {};
    etat[fiche][champ] = JSON.parse(valeur);
  }
  return etat;
}

export interface MutationTest {
  id: string;
  carnet: string;
  entite: string;
  fiche: string;
  hlc: string;
  champs: Record<string, unknown>;
}

// Mutation valide par défaut, la création d'une fiche, dont le test change ce qu'il éprouve.
export function mutation(carnet: string, appareil: string, autres: Partial<MutationTest> = {}): MutationTest {
  return {
    id: suffixe("mutation"),
    carnet,
    entite: "produit",
    fiche: crypto.randomUUID(),
    hlc: `001797148800000-00001-${appareil}`,
    champs: { note: "bon", creation: true },
    ...autres,
  };
}

export function envoyer(jeton: string, mutations: unknown[]): Promise<Response> {
  return appelerLeWorker(
    new Request(`${ADRESSE}/sync/push`, {
      method: "POST",
      headers: { Authorization: `Bearer ${jeton}`, "Content-Type": "application/json" },
      body: JSON.stringify({ mutations }),
    }),
  );
}
