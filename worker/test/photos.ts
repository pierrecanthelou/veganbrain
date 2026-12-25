// Outils des tests de photos (SYN-12, SYN-16, SUP-03). Les images sont fabriquées ici : seule la signature d'un JPEG
// compte pour le Worker.
import { env } from "cloudflare:workers";
import { ADRESSE, appelerLeWorker, creerCarnet, enroler, envoyer, mutation, suffixe } from "./outils";

export function jpeg(taille = 1_000, marque = 0): Uint8Array<ArrayBuffer> {
  const octets = new Uint8Array(taille).fill(marque);
  octets.set([0xff, 0xd8, 0xff]);
  return octets;
}

export const hlc = (compteur: number, appareil: string) => `001797148800000-${String(compteur).padStart(5, "0")}-${appareil}`;

export interface Poste {
  utilisateur: string;
  carnet: string;
  jeton: string;
  appareil: string;
}

export async function poste(): Promise<Poste> {
  const utilisateur = suffixe("utilisateur");
  const carnet = await creerCarnet("carnet", [utilisateur]);
  return { utilisateur, carnet, ...(await enroler("appareil", utilisateur)) };
}

export async function creerProduit({ carnet, jeton, appareil }: Poste, entite = "produit"): Promise<string> {
  const creation = mutation(carnet, appareil, { entite, champs: { creation: true } });
  const reponse = await envoyer(jeton, [creation]);
  if (reponse.status !== 200) throw new Error(`création refusée : ${reponse.status}`);
  return creation.fiche;
}

// Un corps en flux part sans `Content-Length`. L'en-tête est posé à la main pour un tableau d'octets : l'appel direct
// du Worker ne passe pas par HTTP, qui l'ajouterait.
export function envoyerPhoto(
  jeton: string,
  fiche: string,
  heure: string,
  corps: Uint8Array<ArrayBuffer> | ReadableStream,
  { off = false, longueur }: { off?: boolean; longueur?: string } = {},
): Promise<Response> {
  const entetes = new Headers({ Authorization: `Bearer ${jeton}`, "Content-Type": "image/jpeg" });
  if (corps instanceof Uint8Array) longueur ??= String(corps.byteLength);
  if (longueur !== undefined) entetes.set("Content-Length", longueur);
  return appelerLeWorker(
    new Request(`${ADRESSE}/photos/${fiche}/${heure}${off ? "/off" : ""}`, { method: "PUT", headers: entetes, body: corps }),
  );
}

export function lirePhoto(jeton: string, cle: string): Promise<Response> {
  return appelerLeWorker(new Request(`${ADRESSE}/photos/${cle}`, { headers: { Authorization: `Bearer ${jeton}` } }));
}

export async function clesR2(fiche: string): Promise<string[]> {
  return (await env.PHOTOS.list({ prefix: `${fiche}/` })).objects.map((objet) => objet.key);
}
