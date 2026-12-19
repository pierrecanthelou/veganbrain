// Refus du push (docs/contrat-synchro.md, « POST /sync/push ») : tout 422 désigne la mutation refusée par son
// identifiant, que le client met de côté (ERR-03, SYN-17). Un élément du lot sans identifiant texte ne peut
// pas être désigné : la requête est illisible, 400 sans corps. Revue Codex T1-R1 du 2026-12-14 : le 422
// pouvait porter `refusee: null`. Dans tous les cas, rien n'est écrit.
import { describe, expect, it } from "vitest";
import { ADRESSE, appelerLeWorker, creerCarnet, enroler, etatDuServeur, suffixe } from "./outils";

async function appareilEtCarnet() {
  const utilisateur = suffixe("utilisateur");
  const carnet = await creerCarnet("carnet-refus", [utilisateur]);
  const { jeton, appareil } = await enroler("appareil-refus", utilisateur);
  return { carnet, jeton, appareil };
}

function mutationValide(carnet: string, appareil: string): Record<string, unknown> {
  return {
    id: suffixe("mutation"),
    carnet,
    entite: "produit",
    fiche: crypto.randomUUID(),
    hlc: `001797148800000-00001-${appareil}`,
    champs: { note: "bon", creation: true },
  };
}

async function pousser(jeton: string, mutations: unknown[]): Promise<Response> {
  return appelerLeWorker(
    new Request(`${ADRESSE}/sync/push`, {
      method: "POST",
      headers: { Authorization: `Bearer ${jeton}`, "Content-Type": "application/json" },
      body: JSON.stringify({ mutations }),
    }),
  );
}

describe("refus du push : un 422 désigne toujours sa mutation", () => {
  it.each<[string, (m: Record<string, unknown>) => unknown]>([
    ["un texte", () => "mutation"],
    ["null", () => null],
    ["un nombre", () => 42],
    ["un tableau", (m) => [m]],
    ["un objet sans id", ({ id: _id, ...reste }) => reste],
    ["un id nombre", (m) => ({ ...m, id: 7 })],
    ["un id null", (m) => ({ ...m, id: null })],
  ])("élément du lot qui est %s : 400 sans corps, rien n'est écrit", async (_cas, fabriquer) => {
    const { carnet, jeton, appareil } = await appareilEtCarnet();
    const bonne = mutationValide(carnet, appareil);

    const reponse = await pousser(jeton, [bonne, fabriquer(mutationValide(carnet, appareil))]);

    expect(reponse.status, "statut").toBe(400);
    expect(await reponse.text(), "corps").toBe("");
    expect(await etatDuServeur(carnet), "rien n'est écrit").toEqual({});
  });

  it.each<[string, (m: Record<string, unknown>) => Record<string, unknown>]>([
    ["une entité inconnue", (m) => ({ ...m, entite: "magasin" })],
    ["une fiche hors UUID", (m) => ({ ...m, fiche: "fiche-1" })],
    ["des champs vides", (m) => ({ ...m, champs: {} })],
    ["un id mal formé", (m) => ({ ...m, id: "mutation à refuser" })],
    ["un id vide", (m) => ({ ...m, id: "" })],
  ])("mutation avec %s : 422 qui la nomme par son id reçu, rien n'est écrit", async (_cas, fabriquer) => {
    const { carnet, jeton, appareil } = await appareilEtCarnet();
    const fautive = fabriquer(mutationValide(carnet, appareil));

    const reponse = await pousser(jeton, [mutationValide(carnet, appareil), fautive]);

    expect(reponse.status, "statut").toBe(422);
    expect(await reponse.json(), "corps").toEqual({ refusee: fautive.id });
    expect(await etatDuServeur(carnet), "rien n'est écrit").toEqual({});
  });

  // Le premier élément invalide du lot décide du code (docs/contrat-synchro.md, choix annoncés).
  it("élément sans id avant une mutation fautive : 400 ; dans l'autre ordre : 422 qui nomme la fautive", async () => {
    const { carnet, jeton, appareil } = await appareilEtCarnet();
    const fautive = { ...mutationValide(carnet, appareil), entite: "magasin" };

    const sansIdDabord = await pousser(jeton, [null, fautive]);
    expect(sansIdDabord.status, "élément sans id en premier : statut").toBe(400);

    const fautiveDabord = await pousser(jeton, [fautive, null]);
    expect(fautiveDabord.status, "mutation fautive en premier : statut").toBe(422);
    expect(await fautiveDabord.json(), "mutation fautive en premier : corps").toEqual({ refusee: fautive.id });
    expect(await etatDuServeur(carnet), "rien n'est écrit").toEqual({});
  });
});
