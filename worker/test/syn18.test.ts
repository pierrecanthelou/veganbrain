// SYN-18 (docs/criteres.md), niveau W : un code à usage unique s'échange contre le jeton d'un téléphone.
// Les codes sont tirés au hasard à chaque test : aucun n'est écrit dans le dépôt.
import { env } from "cloudflare:workers";
import { beforeEach, describe, expect, it } from "vitest";
import { ADRESSE, appelerLeWorker, creerCarnet, empreinte, envoyer, mutation, suffixe } from "./outils";

const ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
const MINUTE = 60_000;

function nouveauCode(): string {
  return [...crypto.getRandomValues(new Uint8Array(8))].map((o) => ALPHABET[o % 32]).join("");
}

async function inviter(utilisateur: string, carnet: string, dans = 10 * MINUTE): Promise<string> {
  const code = nouveauCode();
  await env.DB.prepare("INSERT INTO liaisons (empreinte, utilisateur, carnet, expire_le) VALUES (?, ?, ?, ?)")
    .bind(await empreinte(code), utilisateur, carnet, Date.now() + dans)
    .run();
  return code;
}

function lier(corps: unknown): Promise<Response> {
  return appelerLeWorker(
    new Request(`${ADRESSE}/appareils`, { method: "POST", body: typeof corps === "string" ? corps : JSON.stringify(corps) }),
  );
}

function moi(jeton: string): Promise<Response> {
  return appelerLeWorker(new Request(`${ADRESSE}/moi`, { headers: { Authorization: `Bearer ${jeton}` } }));
}

async function nombreDAppareils(): Promise<number> {
  return (await env.DB.prepare("SELECT COUNT(*) AS n FROM appareils").first<{ n: number }>())!.n;
}

async function attendreRefus(reponse: Response): Promise<void> {
  expect(reponse.status, "SYN-18 : statut du refus").toBe(403);
  expect(await reponse.text()).toBe("");
}

describe("SYN-18 : code de liaison à usage unique", () => {
  let utilisateur: string;
  let carnet: string;

  // Le compteur d'essais vaut pour tous les codes en cours : chaque test repart sans code.
  beforeEach(async () => {
    await env.DB.prepare("DELETE FROM liaisons").run();
    utilisateur = suffixe("utilisateur");
    carnet = await creerCarnet("carnet", [utilisateur]);
  });

  it("échange un code contre un jeton qui permet d'envoyer une fiche dans le carnet", async () => {
    const code = await inviter(utilisateur, carnet);
    const appareil = crypto.randomUUID();
    const reponse = await lier({ code, appareil });
    expect(reponse.status).toBe(200);
    expect(reponse.headers.get("Cache-Control")).toBe("no-store");
    const recu = (await reponse.json()) as { jeton: string; carnet: string };
    expect(Object.keys(recu).sort()).toEqual(["carnet", "jeton"]);
    expect(recu.carnet).toBe(carnet);
    expect(recu.jeton).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(await (await moi(recu.jeton)).json()).toEqual({ appareil, utilisateur });
    expect((await envoyer(recu.jeton, [mutation(carnet, appareil)])).status).toBe(200);
  });

  it("ne garde ni le code ni le jeton en clair", async () => {
    const code = await inviter(utilisateur, carnet);
    const appareil = crypto.randomUUID();
    const { jeton } = (await (await lier({ code, appareil })).json()) as { jeton: string };
    const ligne = await env.DB.prepare("SELECT * FROM appareils WHERE id = ?").bind(appareil).first();
    expect(ligne).toMatchObject({ utilisateur, empreinte: await empreinte(jeton) });
    expect(JSON.stringify(ligne)).not.toContain(jeton);
  });

  it("refuse un code déjà utilisé", async () => {
    const code = await inviter(utilisateur, carnet);
    expect((await lier({ code, appareil: crypto.randomUUID() })).status).toBe(200);
    const avant = await nombreDAppareils();
    await attendreRefus(await lier({ code, appareil: crypto.randomUUID() }));
    expect(await nombreDAppareils()).toBe(avant);
  });

  it("n'accepte qu'un de deux échanges simultanés du même code", async () => {
    const code = await inviter(utilisateur, carnet);
    const statuts = await Promise.all(
      [0, 1].map(async () => (await lier({ code, appareil: crypto.randomUUID() })).status),
    );
    expect(statuts.sort()).toEqual([200, 403]);
  });

  it("refuse un code périmé", async () => {
    const code = await inviter(utilisateur, carnet, -1);
    const avant = await nombreDAppareils();
    await attendreRefus(await lier({ code, appareil: crypto.randomUUID() }));
    expect(await nombreDAppareils()).toBe(avant);
  });

  it("refuse le bon code après 20 codes faux", async () => {
    const code = await inviter(utilisateur, carnet);
    for (let i = 0; i < 20; i++) await attendreRefus(await lier({ code: nouveauCode(), appareil: crypto.randomUUID() }));
    await attendreRefus(await lier({ code, appareil: crypto.randomUUID() }));
  });

  it("accepte encore le bon code après 19 codes faux", async () => {
    const code = await inviter(utilisateur, carnet);
    for (let i = 0; i < 19; i++) await lier({ code: nouveauCode(), appareil: crypto.randomUUID() });
    expect((await lier({ code, appareil: crypto.randomUUID() })).status).toBe(200);
  });

  it("lie de nouveau le même téléphone : l'ancien jeton ne vaut plus rien", async () => {
    const appareil = crypto.randomUUID();
    const premier = (await (await lier({ code: await inviter(utilisateur, carnet), appareil })).json()) as { jeton: string };
    const second = (await (await lier({ code: await inviter(utilisateur, carnet), appareil })).json()) as { jeton: string };
    expect((await moi(premier.jeton)).status).toBe(401);
    expect((await moi(second.jeton)).status).toBe(200);
  });

  it("ne donne pas l'appareil d'une personne à une autre, et garde alors le code", async () => {
    const appareil = crypto.randomUUID();
    const { jeton } = (await (await lier({ code: await inviter(utilisateur, carnet), appareil })).json()) as { jeton: string };
    const autre = suffixe("utilisateur");
    const code = await inviter(autre, await creerCarnet("carnet", [autre]));
    await attendreRefus(await lier({ code, appareil }));
    expect(await (await moi(jeton)).json()).toEqual({ appareil, utilisateur });
    expect((await lier({ code, appareil: crypto.randomUUID() })).status).toBe(200);
  });

  // Revue Codex du 2026-12-20 : seul un code faux compte un essai (docs/contrat-synchro.md, « essais faux »).
  it("ne compte pas d'essai pour un bon code refusé parce que le téléphone est à une autre personne", async () => {
    const appareil = crypto.randomUUID();
    await lier({ code: await inviter(utilisateur, carnet), appareil });
    const autre = suffixe("utilisateur");
    const code = await inviter(autre, await creerCarnet("carnet", [autre]));
    for (let i = 0; i < 20; i++) await attendreRefus(await lier({ code, appareil }));
    expect((await lier({ code, appareil: crypto.randomUUID() })).status, "SYN-18 : bon code encore valable").toBe(200);
  });

  it.each([
    ["corps illisible", "{"],
    ["corps vide", {}],
    ["code trop court", { code: "ABC", appareil: "a" }],
    ["code hors de l'alphabet", { code: "ILOUILOU", appareil: "a" }],
    ["appareil mal formé", { code: "00000000", appareil: "a b" }],
    ["appareil absent", { code: "00000000" }],
  ])("répond 400 à une demande mal formée : %s", async (_, corps) => {
    expect((await lier(corps)).status).toBe(400);
  });

  it("ne répond qu'à POST : le reste demande un jeton (SYN-14)", async () => {
    expect((await appelerLeWorker(new Request(`${ADRESSE}/appareils`))).status).toBe(401);
  });
});
