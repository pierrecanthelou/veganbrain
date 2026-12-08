// SYN-14 (docs/criteres.md:188), niveau W : une requête sans jeton d'appareil valide est refusée.
// `Authorization` absent ou jeton révoqué → refus, aucune donnée renvoyée.
// Jeton par appareil : docs/cadrage.md:129 (option d). Les jetons sont tirés au hasard à chaque test :
// aucun jeton, même factice, n'est écrit dans le dépôt.
import { env, exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";

const ADRESSE = "https://api.veganbrain.invalid";

function nouveauJeton(): string {
  const octets = crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...octets)).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}

// Calculée ici, indépendamment du code du Worker : SHA-256 du jeton en UTF-8, en hexadécimal.
async function empreinteAttendue(jeton: string): Promise<string> {
  const condensat = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(jeton));
  return [...new Uint8Array(condensat)].map((o) => o.toString(16).padStart(2, "0")).join("");
}

// Identifiant d'appareil suffixé au hasard : le script de CI relance Vitest plusieurs fois (témoins), et
// rien ne garantit que D1 reparte vide d'un lancement à l'autre.
async function enroler(nom: string, utilisateur: string): Promise<{ jeton: string; appareil: string }> {
  const jeton = nouveauJeton();
  const appareil = `${nom}-${crypto.randomUUID()}`;
  await env.DB.prepare("INSERT INTO appareils (id, utilisateur, empreinte, cree_le) VALUES (?, ?, ?, ?)")
    .bind(appareil, utilisateur, await empreinteAttendue(jeton), "2026-12-07T00:00:00Z")
    .run();
  return { jeton, appareil };
}

function appeler(chemin: string, autorisation?: string): Promise<Response> {
  const entetes = new Headers();
  if (autorisation !== undefined) entetes.set("Authorization", autorisation);
  return exports.default.fetch(new Request(ADRESSE + chemin, { headers: entetes }));
}

async function attendreRefus(reponse: Response): Promise<void> {
  expect(reponse.status).toBe(401);
  expect(reponse.headers.get("WWW-Authenticate")).toBe("Bearer");
  expect(await reponse.text()).toBe("");
}

describe("SYN-14 : requête sans jeton d'appareil valide refusée", () => {
  it("refuse une requête sans en-tête Authorization, sans rien renvoyer", async () => {
    await enroler("appareil-1", "utilisateur-a");
    await attendreRefus(await appeler("/moi"));
  });

  it("refuse un autre schéma que Bearer, même avec un jeton enrôlé", async () => {
    const { jeton } = await enroler("appareil-2", "utilisateur-a");
    await attendreRefus(await appeler("/moi", `Basic ${jeton}`));
  });

  it("refuse un en-tête Bearer vide ou mal formé", async () => {
    await attendreRefus(await appeler("/moi", "Bearer"));
    await attendreRefus(await appeler("/moi", "Bearer "));
    await attendreRefus(await appeler("/moi", "Bearer a b"));
  });

  it("refuse un jeton inconnu", async () => {
    await enroler("appareil-3", "utilisateur-a");
    await attendreRefus(await appeler("/moi", `Bearer ${nouveauJeton()}`));
  });

  it("refuse l'empreinte présentée à la place du jeton", async () => {
    const { jeton } = await enroler("appareil-4", "utilisateur-a");
    await attendreRefus(await appeler("/moi", `Bearer ${await empreinteAttendue(jeton)}`));
  });

  it("refuse un jeton révoqué (ligne de l'appareil supprimée)", async () => {
    const { jeton, appareil } = await enroler("appareil-5", "utilisateur-b");
    expect((await appeler("/moi", `Bearer ${jeton}`)).status).toBe(200);

    await env.DB.prepare("DELETE FROM appareils WHERE id = ?").bind(appareil).run();

    await attendreRefus(await appeler("/moi", `Bearer ${jeton}`));
  });

  it("refuse aussi sur une route inconnue, avant tout routage", async () => {
    await attendreRefus(await appeler("/sync/pull"));
    await attendreRefus(await appeler("/inexistante"));
  });

  it("accepte un jeton enrôlé et renvoie l'appareil et son utilisateur", async () => {
    const { jeton, appareil } = await enroler("appareil-6", "utilisateur-b");
    const reponse = await appeler("/moi", `Bearer ${jeton}`);
    expect(reponse.status).toBe(200);
    expect(await reponse.json()).toEqual({ appareil, utilisateur: "utilisateur-b" });
  });

  it("répond 404 sur une route inconnue une fois authentifié", async () => {
    const { jeton } = await enroler("appareil-7", "utilisateur-a");
    expect((await appeler("/inexistante", `Bearer ${jeton}`)).status).toBe(404);
  });
});
