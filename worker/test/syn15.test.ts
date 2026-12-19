// SYN-15 (docs/criteres.md), niveau W : un lot qui contient une mutation visant un carnet dont l'utilisateur
// n'est pas membre est refusé (403) et rien n'en est écrit. Données des maquettes, fictives.
import { describe, expect, it } from "vitest";
import { creerCarnet, enroler, envoyer, etatDuServeur, mutation, suffixe } from "./outils";

async function deuxCarnets() {
  const u1 = suffixe("utilisateur-1");
  const u2 = suffixe("utilisateur-2");
  const k1 = await creerCarnet("carnet-k1", [u1]);
  const k2 = await creerCarnet("carnet-k2", [u2]);
  return { k1, k2, a1: await enroler("appareil-1", u1), a2: await enroler("appareil-2", u2) };
}

describe("SYN-15 : lot qui vise un carnet dont on n'est pas membre", () => {
  it.each(["produit", "recette"])("seconde mutation (%s) sur K2 : 403 qui la nomme, rien d'écrit", async (entite) => {
    const { k1, k2, a1 } = await deuxCarnets();
    const intruse = mutation(k2, a1.appareil, { entite, champs: { nom: "Nuggets de blé", creation: true } });

    const reponse = await envoyer(a1.jeton, [mutation(k1, a1.appareil), intruse]);

    expect(reponse.status, "SYN-15 : statut").toBe(403);
    expect(await reponse.json()).toEqual({ refusee: intruse.id });
    expect(await etatDuServeur(k1), "SYN-15 : rien d'écrit dans K1").toEqual({});
    expect(await etatDuServeur(k2), "SYN-15 : rien d'écrit dans K2").toEqual({});
  });

  it("fiche de K2 visée sous le nom de K1 : 403, la fiche de K2 ne change pas", async () => {
    const { k1, k2, a1, a2 } = await deuxCarnets();
    const origine = mutation(k2, a2.appareil, { champs: { nom: "Nuggets de blé", creation: true } });
    expect((await envoyer(a2.jeton, [origine])).status).toBe(200);

    const reponse = await envoyer(a1.jeton, [
      mutation(k1, a1.appareil, { fiche: origine.fiche, champs: { supprimee: true } }),
    ]);

    expect(reponse.status, "SYN-15 : statut").toBe(403);
    expect(await etatDuServeur(k2), "SYN-15 : fiche de K2 intacte").toEqual({ [origine.fiche]: origine.champs });
  });
});
