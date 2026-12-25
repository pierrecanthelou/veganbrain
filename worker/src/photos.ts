// Photos des produits (docs/contrat-synchro.md, SYN-12, SYN-16, SUP-03) : `PUT` et `GET /photos/<cle>`.
// L'image est dans R2 sous la clé `<fiche>/<hlc>`, ou `<fiche>/<hlc>/off` si elle vient d'Open Food Facts ; la fiche la
// désigne par son champ `photo`, que seul le serveur pose.
//
// Le corps est lu en entier avant `put()`, qui exige une longueur connue
// (https://developers.cloudflare.com/r2/api/workers/workers-api-reference/, 2026-12-08) : 2 Mo au plus, sur les 128 Mo
// d'un isolate, et la signature se contrôle avant toute écriture. La lecture s'arrête dès que le corps dépasse la longueur
// annoncée.
import type { Appareil } from "./authentification";
import { FORME_HLC, FORME_UUID } from "./formes";

export const TAILLE_MAX = 2_000_000;
// Clés effacées en une fois : maximum de `delete()` (même page).
const LOT_A_EFFACER = 1000;

interface Photo {
  cle: string;
  off?: true;
}

const absente = () => new Response(null, { status: 404 });

// Longueur annoncée par l'en-tête : null s'il manque, n'est pas un entier ou dépasse la taille maximale.
function longueurAdmise(entete: string | null): number | null {
  return entete !== null && /^\d{1,7}$/.test(entete) && Number(entete) <= TAILLE_MAX ? Number(entete) : null;
}

// Null si le corps dépasse `max` octets : le reste n'est pas lu.
async function lireAuPlus(corps: ReadableStream<Uint8Array> | null, max: number): Promise<Uint8Array | null> {
  const morceaux: Uint8Array[] = [];
  let lus = 0;
  for await (const morceau of corps ?? []) {
    lus += morceau.byteLength;
    if (lus > max) return null;
    morceaux.push(morceau);
  }
  return new Uint8Array(await new Blob(morceaux).arrayBuffer());
}

function estJpeg(octets: Uint8Array): boolean {
  return octets[0] === 0xff && octets[1] === 0xd8 && octets[2] === 0xff;
}

export async function deposer(
  requete: Request, db: D1Database, r2: R2Bucket, appareil: Appareil, fiche: string, hlc: string, off: boolean,
): Promise<Response> {
  const refuser = (status: 403 | 422) => Response.json({ refusee: fiche }, { status });
  if (!FORME_UUID.test(fiche) || !FORME_HLC.test(hlc) || hlc.slice(22) !== appareil.appareil) return refuser(422);

  const visee = await db
    .prepare(
      `SELECT entite,
         EXISTS (SELECT 1 FROM membres WHERE carnet = fiches.carnet AND utilisateur = ?2) AS sienne,
         EXISTS (SELECT 1 FROM champs WHERE fiche = ?1 AND champ = 'supprimee') AS supprimee
       FROM fiches WHERE id = ?1`,
    )
    .bind(fiche, appareil.utilisateur)
    .first<{ entite: string; sienne: number; supprimee: number }>();
  if (visee === null) return refuser(422);
  if (visee.sienne === 0) return refuser(403);
  if (visee.supprimee === 1 || visee.entite !== "produit") return refuser(422);

  const longueur = longueurAdmise(requete.headers.get("Content-Length"));
  if (longueur === null) return refuser(422);
  const image = await lireAuPlus(requete.body, longueur);
  if (image === null || !estJpeg(image)) return refuser(422);

  // L'objet d'abord, la fiche ensuite : une fiche ne désigne jamais un objet absent. Si la requête s'arrête entre les
  // deux, le téléphone renvoie la photo sous la même clé.
  // L'origine est dans la clé : l'arbitrage entre deux clés est donc fixé une fois pour toutes, et une clé battue, que
  // `effacerLesObjets` peut être en train d'effacer, ne redevient jamais celle de la fiche.
  const cle = `${fiche}/${hlc}${off ? "/off" : ""}`;
  // `If-None-Match: *` : une clé déjà prise garde son image (même page, « Conditional operations »).
  await r2.put(cle, image, { httpMetadata: { contentType: "image/jpeg" }, onlyIf: new Headers({ "If-None-Match": "*" }) });
  const photo = await designer(db, fiche, hlc, { cle, ...(off && { off: true }) });
  await effacerLesObjets(db, r2);
  // Fiche supprimée pendant l'envoi : l'objet vient d'être effacé.
  if (photo === null) return refuser(422);
  return Response.json({ photo, heure: Date.now() });
}

// Pose la photo sur la fiche et renvoie celle qui y est ensuite : la nouvelle, ou celle qui la bat. Une photo prise ou
// choisie bat l'image d'OFF (FPR-09, SCN-14) ; à origine égale, la plus grande HLC gagne (SYN-05). La perdante entre
// dans `photos_a_effacer` dans la même transaction.
async function designer(db: D1Database, fiche: string, hlc: string, photo: Photo): Promise<Photo | null> {
  const enPlace = "SELECT json_extract(valeur, '$.cle') FROM champs WHERE fiche = ?1 AND champ = 'photo'";
  const resultats = await db.batch<{ valeur: string }>([
    db.prepare("UPDATE compteur SET valeur = valeur + 1 WHERE id = 1"),
    // Les deux candidates ; celle qui reste en place est retirée plus bas.
    db.prepare(`INSERT OR IGNORE INTO photos_a_effacer (cle) SELECT ?2 UNION ${enPlace}`).bind(fiche, photo.cle),
    db.prepare(
      `INSERT INTO champs (fiche, champ, valeur, hlc, seq)
       SELECT ?1, 'photo', ?2, ?3, (SELECT valeur FROM compteur WHERE id = 1)
       WHERE NOT EXISTS (SELECT 1 FROM champs WHERE fiche = ?1 AND champ = 'supprimee')
       ON CONFLICT (fiche, champ) DO UPDATE
         SET valeur = excluded.valeur, hlc = excluded.hlc, seq = excluded.seq
         WHERE CASE (json_extract(champs.valeur, '$.off') IS NOT NULL) - (json_extract(excluded.valeur, '$.off') IS NOT NULL)
           WHEN 1 THEN 1
           WHEN 0 THEN excluded.hlc > champs.hlc
           ELSE 0 END`,
    ).bind(fiche, JSON.stringify(photo), hlc),
    db.prepare(`DELETE FROM photos_a_effacer WHERE cle = (${enPlace})`).bind(fiche),
    db.prepare("SELECT valeur FROM champs WHERE fiche = ?1 AND champ = 'photo'").bind(fiche),
  ]);
  const ligne = resultats[resultats.length - 1].results[0];
  return ligne === undefined ? null : (JSON.parse(ligne.valeur) as Photo);
}

// Efface les objets en attente. La base est déjà juste : un échec de R2 ne fait pas échouer la requête, et les clés
// restent pour le prochain push ou le prochain envoi de photo.
export async function effacerLesObjets(db: D1Database, r2: R2Bucket): Promise<void> {
  try {
    const { results } = await db.prepare("SELECT cle FROM photos_a_effacer LIMIT ?").bind(LOT_A_EFFACER).all<{ cle: string }>();
    if (results.length === 0) return;
    const cles = results.map((ligne) => ligne.cle);
    await r2.delete(cles);
    await db.prepare("DELETE FROM photos_a_effacer WHERE cle IN (SELECT value FROM json_each(?))").bind(JSON.stringify(cles)).run();
  } catch (erreur) {
    console.error("Photos à effacer, nouvel essai au prochain envoi :", erreur);
  }
}

export async function lire(db: D1Database, r2: R2Bucket, appareil: Appareil, cle: string): Promise<Response> {
  const fiche = cle.slice(0, cle.indexOf("/"));
  // Une photo d'un autre carnet se confond avec une photo absente : rien ne dit qu'elle existe (SYN-13).
  const sienne = await db
    .prepare("SELECT 1 FROM fiches JOIN membres ON membres.carnet = fiches.carnet WHERE fiches.id = ? AND membres.utilisateur = ?")
    .bind(fiche, appareil.utilisateur)
    .first();
  if (sienne === null) return absente();
  const objet = await r2.get(cle);
  if (objet === null) return absente();
  return new Response(objet.body, {
    // Une clé garde toujours la même image.
    headers: { "Content-Type": "image/jpeg", "Cache-Control": "private, max-age=31536000, immutable", "X-Content-Type-Options": "nosniff" },
  });
}
