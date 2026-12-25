// Synchro (docs/contrat-synchro.md) : `POST /sync/push` et `GET /sync/pull`, pour les produits et les recettes.
// Photos : photos.ts. Liens et compteurs d'OFF viennent avec leurs tranches (docs/suivi.md).
//
// D1 : `batch()` exécute les instructions dans l'ordre, en une seule transaction SQLite ; si l'une échoue,
// aucune n'a d'effet (https://developers.cloudflare.com/d1/worker-api/d1-database/, modifiée le 2026-12-08).
import type { Appareil } from "./authentification";
import { FORME_HLC, FORME_UUID } from "./formes";
import { effacerLesObjets } from "./photos";
import { champsValides, type Entite, estEntite } from "./validation";

export interface Mutation {
  id: string;
  carnet: string;
  entite: Entite;
  fiche: string;
  hlc: string;
  champs: Record<string, unknown>;
}

export interface Changement {
  seq: number;
  carnet: string;
  entite: string;
  fiche: string;
  champ: string;
  valeur: unknown;
  hlc: string;
}

const FORME_ID = /^[A-Za-z0-9_-]{1,64}$/;

// Bornes d'un lot (choix annoncés, docs/contrat-synchro.md), garde-fou contre un envoi aberrant : au plus
// 100 mutations et 500 champs, soit au plus 601 instructions dans le batch d'écriture, plus deux par suppression
// (une mutation qui supprime ne porte qu'un champ : 801 au plus).
export const MAX_MUTATIONS = 100;
export const MAX_CHAMPS = 500;
// Taille d'une page du pull : 100 par défaut et au plus (choix annoncé, SYN-04).
export const PAGE = 100;

function estObjet(x: unknown): x is Record<string, unknown> {
  return typeof x === "object" && x !== null && !Array.isArray(x);
}

// L'HLC doit finir par l'identifiant de l'appareil authentifié : un appareil ne peut pas se faire passer
// pour un autre au départage (SYN-05).
function lireMutation(x: unknown, appareil: string): Mutation | null {
  if (!estObjet(x)) return null;
  const { id, carnet, entite, fiche, hlc, champs } = x;
  if (typeof id !== "string" || !FORME_ID.test(id)) return null;
  if (typeof carnet !== "string" || !FORME_ID.test(carnet)) return null;
  if (!estEntite(entite)) return null;
  if (typeof fiche !== "string" || !FORME_UUID.test(fiche)) return null;
  if (typeof hlc !== "string" || !FORME_HLC.test(hlc) || hlc.slice(22) !== appareil) return null;
  if (!estObjet(champs) || !champsValides(entite, champs)) return null;
  return { id, carnet, entite, fiche, hlc, champs };
}

function identifiantDe(x: unknown): string | null {
  return estObjet(x) && typeof x.id === "string" ? x.id : null;
}

async function carnetsDe(db: D1Database, utilisateur: string): Promise<Set<string>> {
  const { results } = await db
    .prepare("SELECT carnet FROM membres WHERE utilisateur = ?")
    .bind(utilisateur)
    .all<{ carnet: string }>();
  return new Set(results.map((ligne) => ligne.carnet));
}

interface Fiche {
  id: string;
  carnet: string;
  entite: string;
}

// Une fiche ne change jamais de carnet ni d'entité. Une instruction par fiche distincte : au plus MAX_MUTATIONS.
async function lireFiches(db: D1Database, ids: string[]): Promise<Map<string, Fiche>> {
  const lignes = await db.batch(
    ids.map((id) => db.prepare("SELECT id, carnet, entite FROM fiches WHERE id = ?").bind(id)),
  );
  const fiches = new Map<string, Fiche>();
  for (const { results } of lignes as D1Result<Fiche>[]) {
    for (const ligne of results) fiches.set(ligne.id, ligne);
  }
  return fiches;
}

export async function pousser(requete: Request, db: D1Database, r2: R2Bucket, appareil: Appareil): Promise<Response> {
  let corps: unknown;
  try {
    corps = await requete.json();
  } catch {
    return new Response(null, { status: 400 });
  }
  if (!estObjet(corps) || !Array.isArray(corps.mutations)) return new Response(null, { status: 400 });

  if (corps.mutations.length > MAX_MUTATIONS) return new Response(null, { status: 413 });

  const mutations: Mutation[] = [];
  for (const brute of corps.mutations) {
    const mutation = lireMutation(brute, appareil.appareil);
    if (mutation === null) {
      // Tout 422 désigne sa mutation, que le client met de côté (ERR-03, SYN-17). Sans identifiant texte,
      // rien à désigner : la requête est illisible (400).
      const refusee = identifiantDe(brute);
      if (refusee === null) return new Response(null, { status: 400 });
      return Response.json({ refusee }, { status: 422 });
    }
    mutations.push(mutation);
  }
  const nombreDeChamps = mutations.reduce((n, m) => n + Object.keys(m.champs).length, 0);
  if (nombreDeChamps > MAX_CHAMPS) return new Response(null, { status: 413 });
  if (mutations.length === 0) return Response.json({ acceptees: [], heure: Date.now() });

  // Un lot qui vise un carnet dont l'utilisateur n'est pas membre est refusé en entier, rien n'est écrit
  // (SYN-15). De même si une fiche inconnue arrive sans sa `creation` : sans date d'ajout (LIS-06), aucun
  // téléphone ne l'afficherait (SYN-17). De même si l'entité n'est pas celle de la fiche : les champs admis en
  // dépendent, et ceux d'une recette resteraient invisibles sur un produit (SYN-17).
  const siens = await carnetsDe(db, appareil.utilisateur);
  const existantes = await lireFiches(db, [...new Set(mutations.map((m) => m.fiche))]);
  for (const m of mutations) {
    // Une fiche créée par ce lot prend le carnet et l'entité de sa première mutation.
    const connue = existantes.has(m.fiche);
    const fiche = existantes.get(m.fiche) ?? { id: m.fiche, carnet: m.carnet, entite: m.entite };
    existantes.set(m.fiche, fiche);
    if (!siens.has(m.carnet) || fiche.carnet !== m.carnet) {
      return Response.json({ refusee: m.id }, { status: 403 });
    }
    if (!connue && m.champs.creation !== true) return Response.json({ refusee: m.id }, { status: 422 });
    if (fiche.entite !== m.entite) return Response.json({ refusee: m.id }, { status: 422 });
  }

  // Séquences : le compteur avance d'un coup du nombre de champs du lot ; le i-ème champ reçoit
  // (compteur après l'avance) - nombreDeChamps + i. Elles se suivent dans l'ordre du lot (SYN-03).
  const instructions: D1PreparedStatement[] = [
    db.prepare("UPDATE compteur SET valeur = valeur + ? WHERE id = 1").bind(nombreDeChamps),
  ];
  let rang = 0;
  for (const m of mutations) {
    instructions.push(
      db.prepare("INSERT INTO fiches (id, carnet, entite) VALUES (?, ?, ?) ON CONFLICT (id) DO NOTHING")
        .bind(m.fiche, m.carnet, m.entite),
    );
    for (const [champ, valeur] of Object.entries(m.champs)) {
      rang += 1;
      // La suppression gagne (SYN-08) : elle efface les champs de la fiche, et le NOT EXISTS ci-dessous
      // n'en laisse revenir aucun. Même garde de carnet et d'entité que l'écriture.
      // La clé de sa photo est d'abord mise de côté : son objet R2 est effacé plus bas (SUP-03).
      if (champ === "supprimee") {
        instructions.push(
          db.prepare(
            `INSERT OR IGNORE INTO photos_a_effacer (cle)
             SELECT json_extract(valeur, '$.cle') FROM champs WHERE fiche = ?1 AND champ = 'photo'
             AND EXISTS (SELECT 1 FROM fiches WHERE id = ?1 AND carnet = ?2 AND entite = ?3)`,
          ).bind(m.fiche, m.carnet, m.entite),
          db.prepare(
            `DELETE FROM champs WHERE fiche = ?1 AND champ <> 'supprimee'
             AND EXISTS (SELECT 1 FROM fiches WHERE id = ?1 AND carnet = ?2 AND entite = ?3)`,
          ).bind(m.fiche, m.carnet, m.entite),
        );
      }
      // LWW par champ : seul ce champ est touché, les autres champs de la fiche restent (SYN-06). Le WHERE
      // EXISTS garde la fiche dans son carnet et son entité même si une autre requête l'a créée entre-temps
      // ailleurs. La date de création et la pierre tombale se posent une fois et ne changent plus (LIS-06, SYN-08).
      instructions.push(
        db.prepare(
          `INSERT INTO champs (fiche, champ, valeur, hlc, seq)
           SELECT ?1, ?2, ?3, ?4, (SELECT valeur FROM compteur WHERE id = 1) - ?5
           WHERE EXISTS (SELECT 1 FROM fiches WHERE id = ?6 AND carnet = ?7 AND entite = ?8)
             AND NOT EXISTS (SELECT 1 FROM champs WHERE fiche = ?6 AND champ = 'supprimee')
           ON CONFLICT (fiche, champ) DO UPDATE
             SET valeur = excluded.valeur, hlc = excluded.hlc, seq = excluded.seq
             WHERE excluded.hlc > champs.hlc AND champs.champ <> 'creation'`,
        ).bind(m.fiche, champ, JSON.stringify(valeur), m.hlc, nombreDeChamps - rang, m.fiche, m.carnet, m.entite),
      );
    }
  }
  await db.batch(instructions);
  await effacerLesObjets(db, r2);
  // `heure` : le téléphone en déduit l'écart de son horloge (SYN-05).
  return Response.json({ acceptees: mutations.map((m) => m.id), heure: Date.now() });
}

function entierPositif(texte: string | null, defaut: number): number | null {
  if (texte === null) return defaut;
  if (!/^\d{1,15}$/.test(texte)) return null;
  return Number(texte);
}

// Taille de page : un entier décimal de 1 à 100, ou plus grand, quelle que soit sa longueur, ramené à 100
// (docs/contrat-synchro.md, « GET /sync/pull »). Le plafond s'applique sur le texte, avant toute conversion :
// un nombre de plus de 15 chiffres n'est pas refusé. null pour 0 ou ce qui n'est pas un entier décimal.
function taillePage(texte: string | null): number | null {
  if (texte === null) return PAGE;
  if (!/^\d+$/.test(texte)) return null;
  const chiffres = texte.replace(/^0+/, "");
  if (chiffres === "") return null;
  if (chiffres.length > String(PAGE).length) return PAGE;
  return Math.min(Number(chiffres), PAGE);
}

export async function tirer(requete: Request, db: D1Database, appareil: Appareil): Promise<Response> {
  const parametres = new URL(requete.url).searchParams;
  const depuis = entierPositif(parametres.get("since"), 0);
  const limite = taillePage(parametres.get("limit"));
  if (depuis === null || limite === null) return new Response(null, { status: 400 });

  // Un appareil ne reçoit que les changements des carnets dont son utilisateur est membre (SYN-13).
  // Une ligne de plus que la page dit s'il en reste.
  const { results } = await db
    .prepare(
      `SELECT c.seq, f.carnet, f.entite, c.fiche, c.champ, c.valeur, c.hlc
       FROM champs c JOIN fiches f ON f.id = c.fiche
       WHERE c.seq > ? AND f.carnet IN (SELECT carnet FROM membres WHERE utilisateur = ?)
       ORDER BY c.seq
       LIMIT ?`,
    )
    .bind(depuis, appareil.utilisateur, limite + 1)
    .all<Omit<Changement, "valeur"> & { valeur: string }>();

  const page = results.slice(0, limite);
  const changements: Changement[] = page.map((ligne) => ({ ...ligne, valeur: JSON.parse(ligne.valeur) }));
  const curseur = page.length > 0 ? page[page.length - 1].seq : depuis;
  return Response.json({ changements, curseur, reste: results.length > limite, heure: Date.now() });
}
