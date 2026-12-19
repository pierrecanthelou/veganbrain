// Fusion par champ (niveau C, docs/criteres.md) : le Worker rejoue les cas communs de docs/cas-fusion.json,
// que la version Kotlin rejoue aussi (FusionTest.kt). Les deux versions doivent donner le même résultat.
import { describe, expect, it } from "vitest";
import communs from "../../docs/cas-fusion.json";
import { creerCarnet, enroler, envoyer, etatDuServeur, mutation, suffixe } from "./outils";

describe("fusion : cas communs au Worker et au téléphone", () => {
  it.each(communs.cas.map((cas) => [cas.nom, cas] as const))("%s", async (_nom, { entite, ecritures, attendu }) => {
    const utilisateur = suffixe("utilisateur");
    const carnet = await creerCarnet("carnet", [utilisateur]);
    const fiche = crypto.randomUUID();
    // Le suffixe au hasard vient après « a » ou « b » : il ne change pas l'ordre des appareils.
    const appareils = { a: await enroler("a", utilisateur), b: await enroler("b", utilisateur) };
    for (const { instant, compteur, appareil: nom, champs } of ecritures) {
      const { jeton, appareil } = appareils[nom as "a" | "b"];
      const hlc = `${String(instant).padStart(15, "0")}-${String(compteur).padStart(5, "0")}-${appareil}`;
      const reponse = await envoyer(jeton, [mutation(carnet, appareil, { entite, fiche, hlc, champs })]);
      expect(reponse.status).toBe(200);
    }
    expect(await etatDuServeur(carnet), "fusion : fiche sur le serveur").toEqual({ [fiche]: attendu });
  });
});
