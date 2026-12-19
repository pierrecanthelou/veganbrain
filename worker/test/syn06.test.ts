// SYN-06 (docs/criteres.md:180), niveau C : champs différents modifiés des deux côtés, les deux
// modifications sont gardées. A met la note Bon, B met le lieu d'achat « Marché du samedi » → fiche avec Bon
// et « Marché du samedi ». Deux clients simulés et le serveur ; à la fin, les deux bases locales et le
// serveur sont identiques. Données des maquettes, fictives (Main.dc.html:110).
import { describe, expect, it } from "vitest";
import { ClientSimule } from "./client-simule";
import { appelerLeWorker, creerCarnet, enroler, etatDuServeur, suffixe } from "./outils";

const HEURE = 3_600_000;
const MATIN = Date.UTC(2026, 11, 13, 8);

async function deuxClientsEtUneFiche() {
  const utilisateurA = suffixe("utilisateur-a");
  const utilisateurB = suffixe("utilisateur-b");
  const carnet = await creerCarnet("carnet", [utilisateurA, utilisateurB]);
  const a = await enroler("appareil-a", utilisateurA);
  const b = await enroler("appareil-b", utilisateurB);
  const clientA = new ClientSimule(a.appareil, a.jeton, appelerLeWorker);
  const clientB = new ClientSimule(b.appareil, b.jeton, appelerLeWorker);

  // A crée le produit, avec une note et un lieu d'achat ; les deux téléphones se synchronisent. Les deux
  // champs modifiés ensuite existent donc déjà sur le serveur : chaque écriture passe par le départage.
  const fiche = crypto.randomUUID();
  clientA.modifier(
    carnet,
    fiche,
    { nom: "Steak végétal au poivre", marque: "Les Prés Verts", note: "super", lieu_achat: "Supermarché", creation: true },
    MATIN,
  );
  await clientA.synchroniser();
  await clientB.synchroniser();
  return { carnet, fiche, clientA, clientB };
}

const ATTENDU = {
  nom: "Steak végétal au poivre",
  marque: "Les Prés Verts",
  note: "bon",
  lieu_achat: "Marché du samedi",
  creation: true,
};

async function attendreConvergence(carnet: string, fiche: string, clientA: ClientSimule, clientB: ClientSimule) {
  const attendu = { [fiche]: ATTENDU };
  expect(clientA.etat(carnet), "SYN-06 : fiche chez A").toEqual(attendu);
  expect(clientB.etat(carnet), "SYN-06 : fiche chez B").toEqual(attendu);
  expect(await etatDuServeur(carnet), "SYN-06 : fiche sur le serveur").toEqual(attendu);
}

describe("SYN-06 : champs différents modifiés des deux côtés, les deux gardés", () => {
  it("A note Bon, B met le lieu d'achat, A envoie le premier", async () => {
    const { carnet, fiche, clientA, clientB } = await deuxClientsEtUneFiche();

    // Hors réseau, chacun de son côté.
    clientA.modifier(carnet, fiche, { note: "bon" }, MATIN + 2 * HEURE);
    clientB.modifier(carnet, fiche, { lieu_achat: "Marché du samedi" }, MATIN + 3 * HEURE);

    await clientA.synchroniser();
    await clientB.synchroniser();
    await clientA.synchroniser();

    await attendreConvergence(carnet, fiche, clientA, clientB);
  });

  it("même résultat quand B envoie le premier une modification plus ancienne", async () => {
    const { carnet, fiche, clientA, clientB } = await deuxClientsEtUneFiche();

    clientA.modifier(carnet, fiche, { note: "bon" }, MATIN + 3 * HEURE);
    clientB.modifier(carnet, fiche, { lieu_achat: "Marché du samedi" }, MATIN + 2 * HEURE);

    await clientB.synchroniser();
    await clientA.synchroniser();
    await clientB.synchroniser();

    await attendreConvergence(carnet, fiche, clientA, clientB);
  });

  // Le cas qui distingue le LWW par champ d'un LWW par fiche : la modification de A, plus ancienne,
  // arrive au serveur après celle de B, plus récente, sur un autre champ ; elle doit être gardée.
  it("même résultat quand A envoie en dernier une modification plus ancienne", async () => {
    const { carnet, fiche, clientA, clientB } = await deuxClientsEtUneFiche();

    clientA.modifier(carnet, fiche, { note: "bon" }, MATIN + 2 * HEURE);
    clientB.modifier(carnet, fiche, { lieu_achat: "Marché du samedi" }, MATIN + 3 * HEURE);

    await clientB.synchroniser();
    await clientA.synchroniser();
    await clientB.synchroniser();

    await attendreConvergence(carnet, fiche, clientA, clientB);
  });

  it("même résultat quand le pull passe par pages d'un seul changement", async () => {
    const { carnet, fiche, clientA, clientB } = await deuxClientsEtUneFiche();

    clientA.modifier(carnet, fiche, { note: "bon" }, MATIN + 2 * HEURE);
    clientB.modifier(carnet, fiche, { lieu_achat: "Marché du samedi" }, MATIN + 3 * HEURE);

    await clientA.pousser();
    await clientB.pousser();
    await clientA.tirer(1);
    await clientB.tirer(1);

    await attendreConvergence(carnet, fiche, clientA, clientB);
  });
});
