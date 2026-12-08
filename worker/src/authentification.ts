// Authentification par jeton d'appareil (docs/cadrage.md:129, option d ; SYN-14, docs/criteres.md:188).
//
// L'app envoie `Authorization: Bearer <jeton>`. D1 ne garde que l'empreinte du jeton : SHA-256 de ses
// octets UTF-8, en hexadécimal minuscule, calculée par Web Crypto, `crypto.subtle.digest("SHA-256", …)`
// (https://developers.cloudflare.com/workers/runtime-apis/web-crypto/, modifiée le 2026-11-21 : SHA-256
// pris en charge par digest()). Le jeton est un tirage aléatoire de 256 bits : un condensat sans sel suffit,
// il n'y a rien à deviner par dictionnaire. La recherche se fait sur l'empreinte (index UNIQUE), le jeton
// lui-même n'est jamais comparé ni stocké.
//
// Un appareil révoqué n'a plus de ligne (docs/cadrage.md:129, « Révoquer un appareil = supprimer une ligne ») :
// son jeton est alors refusé comme un jeton inconnu.

export interface Appareil {
  appareil: string;
  utilisateur: string;
}

// Base64url sans remplissage (43 caractères pour 32 octets), ou hexadécimal : on accepte l'alphabet
// base64url, de 32 à 256 caractères. Tout le reste est refusé avant de toucher à D1.
const FORME_JETON = /^[A-Za-z0-9_-]{32,256}$/;

export function lireJeton(autorisation: string | null): string | null {
  if (autorisation === null) return null;
  const morceaux = autorisation.split(" ");
  if (morceaux.length !== 2 || morceaux[0] !== "Bearer") return null;
  const jeton = morceaux[1];
  return FORME_JETON.test(jeton) ? jeton : null;
}

export async function empreinte(jeton: string): Promise<string> {
  const condensat = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(jeton));
  return [...new Uint8Array(condensat)].map((octet) => octet.toString(16).padStart(2, "0")).join("");
}

export async function authentifier(requete: Request, db: D1Database): Promise<Appareil | null> {
  const jeton = lireJeton(requete.headers.get("Authorization"));
  if (jeton === null) return null;
  const ligne = await db
    .prepare("SELECT id, utilisateur FROM appareils WHERE empreinte = ?")
    .bind(await empreinte(jeton))
    .first<{ id: string; utilisateur: string }>();
  return ligne === null ? null : { appareil: ligne.id, utilisateur: ligne.utilisateur };
}
