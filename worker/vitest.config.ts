// Tests C et W du Worker (docs/criteres.md, niveaux C et W) : Vitest dans workerd par @cloudflare/vitest-plugin 1.10.4,
// D1 simulé en local par Miniflare. Migrations lues par readD1Migrations et appliquées par le fichier de
// préparation, comme la fixture d1 de cloudflare/workers-sdk (fixtures/vitest-plugin-examples/d1) et
// https://developers.cloudflare.com/workers/testing/vitest-integration/configuration/ (2026-11-30).
import path from "node:path";
import { cloudflareTest, readD1Migrations } from "@cloudflare/vitest-plugin";
import { defineConfig } from "vitest/config";

export default defineConfig(async () => {
  const migrations = await readD1Migrations(path.join(import.meta.dirname, "migrations"));
  return {
    plugins: [
      cloudflareTest({
        wrangler: { configPath: "./wrangler.jsonc" },
        // Binding réservé aux tests, lu par test/appliquer-migrations.ts.
        miniflare: { bindings: { TEST_MIGRATIONS: migrations } },
      }),
    ],
    test: {
      setupFiles: ["./test/appliquer-migrations.ts"],
      // Suites nommées d'après leur fichier sans « .test.ts » (« syn06 », « syn13 », « syn14 », « push-refus »), exigées par
      // scripts/ci/resume-tests.py.
      reporters: [
        "default",
        ["junit", { suiteNameTemplate: ({ basename }: { basename: string }) => basename.replace(/\.test\.ts$/, "") }],
      ],
      outputFile: { junit: "./build/test-results/junit.xml" },
    },
  };
});
