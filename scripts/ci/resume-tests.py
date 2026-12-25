"""Résumé des rapports JUnit de la CI, écrit dans le résumé du job GitHub Actions.

Usage : resume-tests.py [linux|ios|worker] (linux par défaut).

Un job vert ne prouve pas que les tests attendus ont tourné : ce script échoue si l'une des suites
exigées manque, ou si une suite trouvée compte un échec ou une erreur.

Suites exigées (docs/suivi.md, tâche 11) :
- OngletsPresenterTest : LIS-08 (jvmTest)
- ContrastesTest : A11-01 (jvmTest)
- RechercheTest : CHR-04, CodeBarresTest : clé de contrôle de SCN-16 (jvmTest, tâche 17)
- ThemeSystemeTest : A11-08 (connectedDebugAndroidTest)
- AccessibiliteTest : A11-03 et A11-06, contrôles ATF, taille des zones de toucher et police à 200 % (connectedDebugAndroidTest, tâche 16)
- DepotTest, SynchroTest, RepriseTest, FusionTest, CarnetPresenterTest et LiaisonTest (jvmTest), FicheTest,
  DeclencheursTest et CoffreTest (connectedDebugAndroidTest) : tranche 1, tâche 28
- flux Maestro « onglets » et « coeur » (spikes/maestro/flows/)
- témoins a11y-bouton-sans-nom, a11y-libelle-coupe, a11y-cibles-trop-petites et a11y-cibles-trop-petites-atf (scripts/ci/temoins-android.sh, tâche 16), qui doivent avoir fait échouer leur test

Profil ios (tâches 12 et 13) : les mêmes tests de commonTest sur simulateur (iosSimulatorArm64Test),
le lancement de l'app SwiftUI (scripts/ci/lancer-app-ios.sh), ses tests (scripts/ci/tester-app-ios.sh) :
- JetonsTests : couleurs Swift générées égales à docs/design/tokens.json
- OngletsUITests : LIS-08 en XCUITest
- AccessibiliteUITests : audit d'accessibilité XCUITest sur les deux onglets (tâche 16)
- CoeurUITests : parcours de la tranche 1 (tâche 28)
les flux Maestro « onglets », « coeur », « scan » et « photos » sur simulateur (scripts/ci/maestro-ios.sh, tâche 14),
et leurs témoins (scripts/ci/temoins-ios.sh), qui doivent tous avoir fait échouer leur test.

Profil worker (tâches 19, 22, 28 et 30) : les suites Vitest du Worker « syn14 » (SYN-14, niveau W), « syn06 »
(SYN-06, niveau C), « syn13 » (SYN-13, niveau W) et « push-refus » (refus 400 et 422 du push, tâche 26), « pagination » (SYN-04), « syn08 », « syn15 », « syn17 », « syn18 » (code de liaison), « syn16 » et « syn12 » (photos, SUP-03 compris)
et « fusion » (docs/cas-fusion.json, tâche 28), et leurs témoins (scripts/ci/tests-worker.sh), qui
doivent tous avoir fait échouer leur test.
"""

import glob
import os
import sys
import xml.etree.ElementTree as ET

PROFILS = {
    "linux": {
        "titre": "Tests de la CI Linux",
        "rapports": [
            ("jvmTest", "shared/build/test-results/jvmTest/*.xml"),
            ("émulateur", "androidApp/build/outputs/androidTest-results/connected/**/*.xml"),
            ("Maestro", "build/maestro/rapport.xml"),
            ("témoins", "build/emulateur/temoins.xml"),
        ],
        "exigees": {
            "OngletsPresenterTest": "LIS-08",
            "ContrastesTest": "A11-01",
            "RechercheTest": "CHR-04",
            "CodeBarresTest": "SCN-16, clé de contrôle",
            "DepotTest": "base du téléphone, file d'envoi (SYN-02)",
            "SynchroTest": "push puis pull, erreurs (SYN-11, ERR-03)",
            "RepriseTest": "délais de reprise (ERR-04)",
            "FusionTest": "cas de fusion communs (docs/cas-fusion.json)",
            "CarnetPresenterTest": "listes, fiches et boîtes",
            "LiaisonTest": "liaison et déclencheurs (SYN-18, SYN-11)",
            "ThemeSystemeTest": "A11-08",
            "AccessibiliteTest": "A11-03, A11-06",
            "FicheTest": "parcours de la tranche 1",
            "DeclencheursTest": "SYN-11 sur Android",
            "CoffreTest": "jeton chiffré (SYN-18)",
            "onglets": "flux Maestro",
            "coeur": "flux Maestro, parcours de la tranche 1",
            "a11y-bouton-sans-nom": "témoin d'AccessibiliteTest (nom accessible)",
            "a11y-libelle-coupe": "témoin d'AccessibiliteTest (libellé à 200 %)",
            "a11y-cibles-trop-petites": "témoin d'AccessibiliteTest (zones de toucher, A11-03)",
            "a11y-cibles-trop-petites-atf": "témoin d'AccessibiliteTest (TouchTargetSizeCheck d'ATF, A11-03)",
        },
    },
    "ios": {
        "titre": "Tests de la CI macOS",
        "rapports": [
            ("iosSimulatorArm64Test", "shared/build/test-results/iosSimulatorArm64Test/*.xml"),
            ("simulateur", "build/ios/lancement.xml"),
            ("xcodebuild test", "build/ios/tests.xml"),
            ("Maestro", "build/ios/maestro/rapport.xml"),
            ("témoins", "build/ios/temoins.xml"),
        ],
        "exigees": {
            "OngletsPresenterTest": "LIS-08",
            "ContrastesTest": "A11-01",
            "RechercheTest": "CHR-04",
            "CodeBarresTest": "SCN-16, clé de contrôle",
            "DepotTest": "base du téléphone, file d'envoi (SYN-02)",
            "SynchroTest": "push puis pull, erreurs (SYN-11, ERR-03)",
            "RepriseTest": "délais de reprise (ERR-04)",
            "FusionTest": "cas de fusion communs (docs/cas-fusion.json)",
            "CarnetPresenterTest": "listes, fiches et boîtes",
            "LiaisonTest": "liaison et déclencheurs (SYN-18, SYN-11)",
            "lancement": "app SwiftUI lancée",
            "numero-de-build": "numéro de build transmis à l'app, 1 refusé en Release (ERR-03)",
            "JetonsTests": "jetons Swift = tokens.json",
            "OngletsUITests": "LIS-08, XCUITest",
            "CoeurUITests": "parcours de la tranche 1, XCUITest",
            "AccessibiliteUITests": "audit d'accessibilité, XCUITest",
            "onglets": "flux Maestro",
            "coeur": "flux Maestro, parcours de la tranche 1",
            "scan": "flux Maestro, parcours du scan (tranche 2)",
            "photos": "flux Maestro, photos de la fiche (tranche 3)",
            "PhotosTest": "photos du téléphone, file d'envoi (SYN-12)",
            "PhotoPresenterTest": "photos dans la fiche et la liste (FPR-09, FPR-10)",
            "LecteurImageIosTest": "réduction des photos par ImageIO (SYN-12)",
            "jetons-fond-clair": "témoin de JetonsTests",
            "lis08-navigation": "témoin d'OngletsUITests",
            "lis08-marque": "témoin d'OngletsUITests",
            "a11y-bouton-sans-nom-ios": "témoin d'AccessibiliteUITests",
            "fpr11-glissement-contenu": "témoin de CoeurUITests (FPR-11, glisser le contenu)",
            "fpr11-defilement": "témoin de CoeurUITests (FPR-11, défiler ne ferme pas)",
        },
    },
    "worker": {
        "titre": "Tests du Worker",
        "rapports": [
            ("Vitest (workerd)", "worker/build/test-results/junit.xml"),
            ("témoins", "build/worker/temoins.xml"),
        ],
        "exigees": {
            "syn14": "SYN-14",
            "syn14-sans-controle": "témoin de syn14 (refus sans jeton)",
            "syn14-schema-ignore": "témoin de syn14 (schéma Bearer)",
            "syn14-jeton-en-clair": "témoin de syn14 (empreinte SHA-256)",
            "syn06": "SYN-06, convergence (niveau C)",
            "syn13": "SYN-13",
            "syn06-fiche-entiere": "témoin de syn06 (fiche remplacée en entier)",
            "syn06-lww-par-fiche": "témoin de syn06 (LWW par fiche)",
            "syn13-sans-filtre": "témoin de syn13 (filtre par carnet)",
            "push-refus": "refus du push, tout 422 désigne sa mutation",
            "push-refus-sans-id-en-422": "témoin de push-refus (élément sans id en 422)",
            "pagination": "pages du pull (SYN-04)",
            "syn08": "SYN-08, suppressions (niveau C)",
            "syn08-modification-apres-suppression": "témoin de syn08 (champ écrit après la pierre tombale)",
            "fusion": "cas de fusion communs (docs/cas-fusion.json)",
            "fusion-modification-apres-suppression": "témoin de fusion (champ écrit après la pierre tombale)",
            "syn15": "SYN-15",
            "syn15-sans-controle": "témoin de syn15 (carnet non contrôlé)",
            "syn17": "SYN-17",
            "syn17-sans-validation": "témoin de syn17 (valeurs non validées)",
            "syn17-fiche-sans-creation": "témoin de syn17 (fiche créée sans sa création)",
            "syn17-autre-entite": "témoin de syn17 (entité de la fiche non contrôlée)",
            "syn18": "SYN-18, code de liaison",
            "syn18-code-reutilisable": "témoin de syn18 (code non effacé)",
            "syn18-sans-expiration": "témoin de syn18 (code périmé accepté)",
            "syn18-sans-limite-d-essais": "témoin de syn18 (codes faux non comptés)",
            "syn18-bon-code-compte-faux": "témoin de syn18 (bon code compté faux)",
            "syn16": "SYN-16, photos refusées",
            "syn16-sans-longueur": "témoin de syn16 (longueur non exigée)",
            "syn16-taille-annoncee-crue": "témoin de syn16 (taille reçue non contrôlée)",
            "syn16-sans-signature": "témoin de syn16 (signature JPEG non contrôlée)",
            "syn16-autre-carnet": "témoin de syn16 (envoi vers un autre carnet)",
            "syn16-lecture-autre-carnet": "témoin de syn16 (lecture d'un autre carnet)",
            "syn12": "SYN-12 et SUP-03, part du serveur",
            "syn12-ancien-objet-garde": "témoin de syn12 (ancienne photo gardée)",
            "syn12-off-gagne": "témoin de syn12 (image d'OFF devant une photo prise)",
            "syn12-cle-reecrite": "témoin de syn12 (image remplacée sous la même clé)",
            "syn12-origine-hors-cle": "témoin de syn12 (origine absente de la clé)",
            "sup03-photo-gardee": "témoin de syn12 (photo gardée après la suppression)",
        },
    },
}


def suites(chemin):
    racine = ET.parse(chemin).getroot()
    return [racine] if racine.tag == "testsuite" else list(racine.iter("testsuite"))


def nom_court(suite):
    return suite.get("name", "?").rsplit(".", 1)[-1]


def main():
    profil = PROFILS[sys.argv[1] if len(sys.argv) > 1 else "linux"]
    lignes = ["| Niveau | Suite | Tests | Échecs | Erreurs | Ignorés |", "|---|---|---|---|---|---|"]
    vues = set()
    en_echec = []
    for niveau, motif in profil["rapports"]:
        for chemin in sorted(glob.glob(motif, recursive=True)):
            for suite in suites(chemin):
                nom = nom_court(suite)
                if nom == "Test Suite":  # Maestro : la suite est anonyme, chaque flux est un testcase.
                    nom = ", ".join(c.get("name", "?") for c in suite.iter("testcase"))
                compte = {k: int(suite.get(k, "0")) for k in ("tests", "failures", "errors", "skipped")}
                lignes.append(
                    f"| {niveau} | {nom} | {compte['tests']} | {compte['failures']} | {compte['errors']} | {compte['skipped']} |"
                )
                vues.add(nom)
                if compte["failures"] or compte["errors"]:
                    en_echec.append(nom)
                for cas in suite.iter("testcase"):
                    vues.add(cas.get("name", ""))
                    vues.add(cas.get("classname", "").rsplit(".", 1)[-1])

    manquantes = [f"{nom} ({critere})" for nom, critere in profil["exigees"].items() if nom not in vues]
    lignes.append("")
    lignes.append("Suites exigées absentes : " + (", ".join(manquantes) if manquantes else "aucune"))
    lignes.append("Suites en échec : " + (", ".join(en_echec) if en_echec else "aucune"))

    texte = "\n".join(lignes)
    print(texte)
    resume = os.environ.get("GITHUB_STEP_SUMMARY")
    if resume:
        with open(resume, "a", encoding="utf-8") as f:
            f.write("## " + profil["titre"] + "\n\n" + texte + "\n")
    return 1 if manquantes or en_echec else 0


if __name__ == "__main__":
    sys.exit(main())
