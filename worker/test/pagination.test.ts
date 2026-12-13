// Paramètres du pull (docs/contrat-synchro.md, « GET /sync/pull ») : `limit` vaut 100 par défaut et au plus ;
// une valeur plus grande est ramenée à 100, quelle que soit sa longueur ; 400 si `limit` n'est pas un entier
// positif ou vaut 0. Revue Codex T1-R1 : un `limit` de plus de 15 chiffres était refusé en 400. Revue Codex
// T2-R1 : le statut seul ne prouvait pas le plafond, d'où un carnet de 120 changements et la taille de page.
import { describe, expect, it } from "vitest";
import { ClientSimule } from "./client-simule";
import { ADRESSE, appelerLeWorker, creerCarnet, enroler, suffixe } from "./outils";

// Plus que la page de 100 : une page plafonnée en laisse 20 pour la suivante.
const CHANGEMENTS = 120;

interface Page {
  changements: unknown[];
  curseur: number;
  reste: boolean;
}

// Noms de champ en lettres seules (docs/contrat-synchro.md) : champ_aa, champ_ab, …
function nomDeChamp(i: number): string {
  return `champ_${String.fromCharCode(97 + Math.floor(i / 26))}${String.fromCharCode(97 + (i % 26))}`;
}

// Un appareil membre d'un carnet qui porte CHANGEMENTS changements, poussés en un lot par le client simulé.
async function appareilAvecChangements(): Promise<string> {
  const utilisateur = suffixe("utilisateur");
  const carnet = await creerCarnet("carnet-pagination", [utilisateur]);
  const { jeton, appareil } = await enroler("appareil-pagination", utilisateur);
  const client = new ClientSimule(appareil, jeton, appelerLeWorker);
  const champs = Object.fromEntries(Array.from({ length: CHANGEMENTS }, (_, i) => [nomDeChamp(i), i]));
  client.modifier(carnet, crypto.randomUUID(), champs, Date.UTC(2026, 11, 13, 8));
  await client.pousser();
  return jeton;
}

async function tirer(jeton: string, parametres: string): Promise<Response> {
  const requete = new Request(`${ADRESSE}/sync/pull?${parametres}`, {
    headers: { Authorization: `Bearer ${jeton}` },
  });
  return appelerLeWorker(requete);
}

describe("pagination du pull : paramètre limit", () => {
  it.each([
    ["1", 1],
    ["50", 50],
    ["100", 100],
    ["101", 100],
    ["1000", 100],
    ["999999999999999", 100],
    ["1000000000000000", 100],
    ["9".repeat(40), 100],
    ["000250", 100],
    ["000007", 7],
  ])("limit=%s donne une page de %i changements, et il en reste", async (limit, taille) => {
    const jeton = await appareilAvecChangements();

    const reponse = await tirer(jeton, `since=0&limit=${limit}`);

    expect(reponse.status, `limit=${limit} : statut`).toBe(200);
    const page = (await reponse.json()) as Page;
    expect(page.changements.length, `limit=${limit} : taille de la page`).toBe(taille);
    expect(page.reste, `limit=${limit} : reste`).toBe(true);
  });

  it("sans limit, la page fait 100 ; la suivante porte les 20 derniers et il n'en reste plus", async () => {
    const jeton = await appareilAvecChangements();

    const premiere = (await (await tirer(jeton, "since=0")).json()) as Page;
    expect(premiere.changements.length, "première page").toBe(100);
    expect(premiere.reste, "première page : reste").toBe(true);

    const suivante = (await (await tirer(jeton, `since=${premiere.curseur}&limit=1000`)).json()) as Page;
    expect(suivante.changements.length, "page suivante").toBe(CHANGEMENTS - 100);
    expect(suivante.reste, "page suivante : reste").toBe(false);
  });

  it.each(["0", "000", "-1", "1.5", "abc", "1e3", ""])("limit=%s est refusé en 400", async (limit) => {
    const { jeton } = await enroler("appareil-pagination", suffixe("utilisateur"));
    expect((await tirer(jeton, `since=0&limit=${limit}`)).status, `limit=${limit}`).toBe(400);
  });
});
