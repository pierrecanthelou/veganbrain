// Worker de veganbrain : toute requête passe d'abord par l'authentification ; sans jeton d'appareil valide,
// refus 401 sans corps (SYN-14), quelle que soit la route. Seule exception : POST /appareils, qui échange un code
// de liaison contre ce jeton (SYN-18).
// Routes : GET /moi (tâche 19), qui renvoie l'appareil authentifié et son utilisateur ; POST /sync/push et
// GET /sync/pull (tâche 22, docs/contrat-synchro.md) ; PUT et GET /photos/<fiche>/<hlc>[/off] (tâche 30, même contrat).
import { authentifier } from "./authentification";
import { lier } from "./liaison";
import { deposer, lire } from "./photos";
import { pousser, tirer } from "./synchro";

export interface Env {
  DB: D1Database;
  PHOTOS: R2Bucket;
}

function refus(): Response {
  return new Response(null, { status: 401, headers: { "WWW-Authenticate": "Bearer" } });
}

export default {
  async fetch(requete: Request, env: Env): Promise<Response> {
    const { pathname } = new URL(requete.url);
    if (requete.method === "POST" && pathname === "/appareils") return lier(requete, env.DB);

    const appareil = await authentifier(requete, env.DB);
    if (appareil === null) return refus();

    if (requete.method === "GET" && pathname === "/moi") return Response.json(appareil);
    if (requete.method === "POST" && pathname === "/sync/push") return pousser(requete, env.DB, env.PHOTOS, appareil);
    if (requete.method === "GET" && pathname === "/sync/pull") return tirer(requete, env.DB, appareil);
    const photo = /^\/photos\/([^/]+)\/([^/]+)(\/off)?$/.exec(pathname);
    if (photo !== null) {
      const [chemin, fiche, hlc, off] = photo;
      if (requete.method === "PUT") return deposer(requete, env.DB, env.PHOTOS, appareil, fiche, hlc, off !== undefined);
      if (requete.method === "GET") return lire(env.DB, env.PHOTOS, appareil, fiche, chemin.slice("/photos/".length));
    }
    return new Response(null, { status: 404 });
  },
} satisfies ExportedHandler<Env>;
