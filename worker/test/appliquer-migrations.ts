// Applique les migrations D1 avant les tests (fixture d1 de cloudflare/workers-sdk). Les fichiers de
// préparation tournent hors de l'isolation par fichier de test et peuvent tourner plusieurs fois :
// applyD1Migrations n'applique que les migrations pas encore passées.
import { applyD1Migrations } from "cloudflare:test";
import { env } from "cloudflare:workers";

await applyD1Migrations(env.DB, env.TEST_MIGRATIONS);
