// Liaison d'un téléphone (SYN-18, docs/contrat-synchro.md) : `POST /appareils` échange un code à usage unique
// contre un jeton d'appareil. Seule route sans jeton. Le code est créé par scripts/serveur.sh : 8 signes
// tirés au hasard parmi 32, soit 40 bits, valables 10 minutes. La limite d'essais est comptée dans D1 : celle de
// Cloudflare est approximative (https://developers.cloudflare.com/workers/runtime-apis/bindings/rate-limit/).
import { empreinte } from "./authentification";

// Base 32 de Crockford : ni I, ni L, ni O, ni U. L'app remet la saisie sous cette forme avant l'envoi.
const FORME_CODE = /^[0-9A-HJKMNP-TV-Z]{8}$/;
const FORME_APPAREIL = /^[A-Za-z0-9_-]{1,64}$/;
// Un code faux ne désigne aucune liaison : il compte contre toutes celles en cours. Vingt essais laissent de la
// place aux fautes de frappe et ne donnent aucune chance de deviner 40 bits (choix annoncé).
const MAX_ESSAIS = 20;

function nouveauJeton(): string {
  const octets = crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...octets)).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}

export async function lier(requete: Request, db: D1Database): Promise<Response> {
  let corps: { code?: unknown; appareil?: unknown } | null;
  try {
    corps = await requete.json();
  } catch {
    return new Response(null, { status: 400 });
  }
  const { code, appareil } = corps ?? {};
  if (typeof code !== "string" || !FORME_CODE.test(code)) return new Response(null, { status: 400 });
  if (typeof appareil !== "string" || !FORME_APPAREIL.test(appareil)) return new Response(null, { status: 400 });

  // Sans code en cours, la route publique ne fait qu'une lecture.
  const maintenant = Date.now();
  const enCours = await db
    .prepare("SELECT 1 FROM liaisons WHERE expire_le > ? AND essais < ? LIMIT 1")
    .bind(maintenant, MAX_ESSAIS)
    .first();
  if (enCours === null) return new Response(null, { status: 403 });

  // Une seule transaction : l'appareil est écrit si le code vaut, puis le code est effacé si l'appareil est
  // écrit ; sinon l'essai est compté, ici aussi pour que des essais simultanés ne passent pas la limite.
  // Un téléphone déjà lié garde son identifiant et change de jeton, sauf s'il est à quelqu'un d'autre : le code,
  // valable, n'est alors ni effacé ni compté comme un essai faux (revue Codex du 2026-12-20).
  const jeton = nouveauJeton();
  const [empreinteCode, empreinteJeton] = await Promise.all([empreinte(code), empreinte(jeton)]);
  const [, efface] = await db.batch<{ carnet: string }>([
    db
      .prepare(
        `INSERT INTO appareils (id, utilisateur, empreinte, cree_le)
         SELECT ?1, utilisateur, ?2, ?3 FROM liaisons WHERE empreinte = ?4 AND expire_le > ?5 AND essais < ?6
         ON CONFLICT (id) DO UPDATE SET empreinte = excluded.empreinte, cree_le = excluded.cree_le
           WHERE appareils.utilisateur = excluded.utilisateur`,
      )
      .bind(appareil, empreinteJeton, new Date(maintenant).toISOString(), empreinteCode, maintenant, MAX_ESSAIS),
    db
      .prepare(
        `DELETE FROM liaisons WHERE empreinte = ?1 AND EXISTS (SELECT 1 FROM appareils WHERE empreinte = ?2)
         RETURNING carnet`,
      )
      .bind(empreinteCode, empreinteJeton),
    db
      .prepare(
        `UPDATE liaisons SET essais = essais + 1
         WHERE expire_le > ?1 AND NOT EXISTS (SELECT 1 FROM appareils WHERE empreinte = ?2)
           AND NOT EXISTS (SELECT 1 FROM liaisons WHERE empreinte = ?3 AND expire_le > ?1 AND essais < ?4)`,
      )
      .bind(maintenant, empreinteJeton, empreinteCode, MAX_ESSAIS),
  ]);
  if (efface.results.length === 0) return new Response(null, { status: 403 });
  return Response.json({ jeton, carnet: efface.results[0].carnet }, { headers: { "Cache-Control": "no-store" } });
}
