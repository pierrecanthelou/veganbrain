#!/usr/bin/env bash
# Tests sur émulateur de la CI Linux (tâche 11), lancés par android-emulator-runner une fois l'émulateur prêt.
# Tourne aussi en local sous Git Bash, avec un émulateur ouvert et `maestro` dans le PATH.
#
# 1. Témoins (scripts/ci/temoins-android.sh, tâche 16) : un défaut posé dans l'app doit faire échouer
#    son test. Avant les tests eux-mêmes, dont ils remplaceraient sinon les rapports.
# 2. Tests instrumentés : A11-08 (ThemeSystemeTest, niveau N) ; FicheTest, parcours de la tranche 1 ; A11-03 et A11-06 (AccessibiliteTest,
#    niveau A : contrôles ATF, taille des zones de toucher, puis police à 200 %).
# 3. App de debug installée, puis flux Maestro : barre d'onglets et parcours de la tranche 1 (niveau E). connectedDebugAndroidTest désinstalle l'app
#    à la fin, d'où l'installation qui suit.
#
# Un témoin qui ne mord pas n'arrête pas les tests : le script finit en échec après eux, et
# scripts/ci/resume-tests.py le relève aussi dans build/emulateur/temoins.xml.

set -euo pipefail

# Diagnostic, quelle que soit l'issue : plantages natifs vus par Android (tampon crash du logcat),
# et logcat complet gardé dans les rapports.
mkdir -p build/emulateur
diagnostic() {
    echo "::group::logcat, tampon crash"
    adb logcat -d -b crash | tail -200 || true
    echo "::endgroup::"
    adb logcat -d -b all > build/emulateur/logcat.txt 2>&1 || true
}
trap diagnostic EXIT

temoins=0
bash scripts/ci/temoins-android.sh || temoins=$?

./gradlew :androidApp:connectedDebugAndroidTest
./gradlew :androidApp:installDebug

mkdir -p build/maestro
# APP_ID : le même flux sert à l'app iOS (scripts/ci/maestro-ios.sh), dont l'identifiant diffère.
maestro test --no-ansi \
    -e APP_ID=app.veganbrain \
    --format JUNIT --output build/maestro/rapport.xml \
    --test-output-dir build/maestro/sortie \
    spikes/maestro/flows/onglets.yaml spikes/maestro/flows/coeur.yaml

[ "$temoins" -eq 0 ] || { echo "::error::Témoins Android : au moins un test n'a pas mordu"; exit 1; }
