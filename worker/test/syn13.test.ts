// SYN-13 (docs/criteres.md:187), niveau W : les données sont rangées par carnet ; un appareil ne reçoit que
// les données des carnets dont son utilisateur est membre. Appareil du carnet K1 → aucun changement du
// carnet K2 dans le pull. Données des maquettes, fictives (Main.dc.html:110-111).
import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import { ClientSimule } from "./client-simule";
import { appelerLeWorker, creerCarnet, enroler, etatDuServeur, suffixe } from "./outils";

const MATIN = Date.UTC(2026, 11, 13, 8);

async function deuxCarnets() {
  const utilisateur1 = suffixe("utilisateur-1");
  const utilisateur2 = suffixe("utilisateur-2");
  const k1 = await creerCarnet("carnet-k1", [utilisateur1]);
  const k2 = await creerCarnet("carnet-k2", [utilisateur2]);
  const appareil1 = await enroler("appareil-1", utilisateur1);
  const appareil2 = await enroler("appareil-2", utilisateur2);
  const client1 = new ClientSimule(appareil1.appareil, appareil1.jeton, appelerLeWorker);
  const client2 = new ClientSimule(appareil2.appareil, appareil2.jeton, appelerLeWorker);

  // Une fiche dans chaque carnet, écrite par un appareil du carnet.
  const ficheK1 = crypto.randomUUID();
  const ficheK2 = crypto.randomUUID();
  client1.modifier(k1, ficheK1, { nom: "Steak végétal au poivre", note: "super", creation: true }, MATIN);
  client2.modifier(k2, ficheK2, { nom: "Râpé végétal façon emmental", note: "bon", creation: true }, MATIN);
  await client1.pousser();
  await client2.pousser();
  // Sans ces deux fiches sur le serveur, l'absence de fuite ne prouverait rien.
  expect(Object.keys(await etatDuServeur(k1)), "fiche de K1 sur le serveur").toEqual([ficheK1]);
  expect(Object.keys(await etatDuServeur(k2)), "fiche de K2 sur le serveur").toEqual([ficheK2]);
  return { k1, k2, ficheK1, ficheK2, utilisateur1, client1, client2 };
}

describe("SYN-13 : un appareil ne reçoit que les données de ses carnets", () => {
  it("l'appareil de K1 ne reçoit aucun changement de K2, et reçoit ceux de K1", async () => {
    const { k1, k2, ficheK1, ficheK2, client1 } = await deuxCarnets();

    const recus = await client1.tirer();

    const fuite = recus.filter((c) => c.carnet === k2 || c.fiche === ficheK2);
    expect(fuite, "SYN-13 : changements du carnet K2 reçus par l'appareil de K1").toEqual([]);
    expect(
      recus.filter((c) => c.fiche === ficheK1).map((c) => c.champ).sort(),
      "SYN-13 : changements de K1 reçus par l'appareil de K1",
    ).toEqual(["creation", "nom", "note"]);
    expect(recus.every((c) => c.carnet === k1), "SYN-13 : carnet des changements reçus").toBe(true);
  });

  it("même chose page par page, d'un changement à la fois", async () => {
    const { k2, ficheK2, client1 } = await deuxCarnets();

    const recus = await client1.tirer(1);

    const fuite = recus.filter((c) => c.carnet === k2 || c.fiche === ficheK2);
    expect(fuite, "SYN-13 : changements du carnet K2 reçus par l'appareil de K1").toEqual([]);
    expect(recus.length, "SYN-13 : changements de K1 reçus par l'appareil de K1").toBe(3);
  });

  it("l'appareil de K2 ne reçoit rien de K1", async () => {
    const { k1, ficheK1, ficheK2, client2 } = await deuxCarnets();

    const recus = await client2.tirer();

    const fuite = recus.filter((c) => c.carnet === k1 || c.fiche === ficheK1);
    expect(fuite, "SYN-13 : changements du carnet K1 reçus par l'appareil de K2").toEqual([]);
    expect(recus.filter((c) => c.fiche === ficheK2).length, "SYN-13 : changements de K2 reçus par l'appareil de K2").toBe(3);
  });

  it("un membre des deux carnets reçoit les deux", async () => {
    const { k1, k2, utilisateur1 } = await deuxCarnets();
    // L'utilisateur 1 rejoint K2 ; un nouvel appareil part de zéro.
    await env.DB.prepare("INSERT INTO membres (carnet, utilisateur) VALUES (?, ?)").bind(k2, utilisateur1).run();
    const nouveau = await enroler("appareil-1-bis", utilisateur1);
    const client = new ClientSimule(nouveau.appareil, nouveau.jeton, appelerLeWorker);

    const recus = await client.tirer();

    expect(
      [...new Set(recus.map((c) => c.carnet))].sort(),
      "SYN-13 : carnets reçus par un membre des deux",
    ).toEqual([k1, k2].sort());
  });
});
