// Worker de veganbrain, squelette (tâche 19, docs/suivi.md) : toute requête passe d'abord par
// l'authentification ; sans jeton d'appareil valide, refus 401 sans corps (SYN-14), quelle que soit la route.
// Une seule route pour l'instant, GET /moi, qui renvoie l'appareil authentifié et son utilisateur.
import { authentifier } from "./authentification";

export interface Env {
  DB: D1Database;
}

function refus(): Response {
  return new Response(null, { status: 401, headers: { "WWW-Authenticate": "Bearer" } });
}

export default {
  async fetch(requete: Request, env: Env): Promise<Response> {
    const appareil = await authentifier(requete, env.DB);
    if (appareil === null) return refus();

    const { pathname } = new URL(requete.url);
    if (requete.method === "GET" && pathname === "/moi") return Response.json(appareil);
    return new Response(null, { status: 404 });
  },
} satisfies ExportedHandler<Env>;
