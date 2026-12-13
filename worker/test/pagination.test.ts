// Paramètres du pull (docs/contrat-synchro.md, « GET /sync/pull ») : `limit` vaut 100 par défaut et au plus ;
// une valeur plus grande est ramenée à 100, quelle que soit sa longueur ; 400 si `limit` n'est pas un entier
// positif ou vaut 0. Revue Codex T1-R1 : un `limit` de plus de 15 chiffres était refusé en 400.
import { describe, expect, it } from "vitest";
import { ADRESSE, appelerLeWorker, enroler, suffixe } from "./outils";

async function tirer(limit: string): Promise<number> {
  const { jeton } = await enroler("appareil-pagination", suffixe("utilisateur"));
  const requete = new Request(`${ADRESSE}/sync/pull?since=0&limit=${limit}`, {
    headers: { Authorization: `Bearer ${jeton}` },
  });
  return (await appelerLeWorker(requete)).status;
}

describe("pagination du pull : paramètre limit", () => {
  it.each(["1", "100", "101", "1000", "999999999999999", "1000000000000000", "9".repeat(40), "000250"])(
    "limit=%s est accepté (ramené à 100 au plus)",
    async (limit) => {
      expect(await tirer(limit), `limit=${limit}`).toBe(200);
    },
  );

  it.each(["0", "000", "-1", "1.5", "abc", "1e3", ""])("limit=%s est refusé en 400", async (limit) => {
    expect(await tirer(limit), `limit=${limit}`).toBe(400);
  });
});
