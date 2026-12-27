#!/usr/bin/env bash
# Tests de l'app iOS sur simulateur (tâche 13), après scripts/ci/lancer-app-ios.sh :
# - VeganBrainTests/JetonsTests : chaque couleur Swift générée vaut sa valeur de docs/design/tokens.json ;
# - VeganBrainUITests/OngletsUITests : LIS-08, la barre d'onglets mène aux deux onglets et marque le
#   courant (XCUITest) ;
# - VeganBrainUITests/AccessibiliteUITests : audit d'accessibilité XCUITest des deux onglets (tâche 16).
# Même simulateur et mêmes dossiers de build que le lancement. Le journal de xcodebuild est gardé
# (build/ios/tests.log) et converti en JUnit (build/ios/tests.xml) pour scripts/ci/resume-tests.py.
#
# Usage : tester-app-ios.sh [nom] [réglages et options passés à xcodebuild…]
#   nom : préfixe des fichiers de sortie (tests par défaut). Les témoins (scripts/ci/temoins-ios.sh)
#   le changent et passent -only-testing.
# Code de sortie : celui de xcodebuild.

set -uo pipefail

sortie="build/ios"
mkdir -p "$sortie"
nom="${1:-tests}"
shift || true

read -r udid simulateur runtime < <(xcrun simctl list devices available -j | python3 scripts/ci/choisir-simulateur.py)
[ -n "${udid:-}" ] || { echo "::error::Aucun simulateur iPhone trouvé"; exit 1; }
echo "Simulateur : $simulateur ($runtime), $udid"
xcrun simctl boot "$udid" 2>/dev/null || true # déjà démarré : pas une erreur
xcrun simctl bootstatus "$udid" -b

rm -rf "$sortie/$nom.xcresult"
xcodebuild \
    -project iosApp/VeganBrain.xcodeproj \
    -scheme VeganBrain \
    -configuration Debug \
    -destination "id=$udid" \
    -destination-timeout 180 \
    -derivedDataPath "$sortie/derived" \
    -parallel-testing-enabled NO \
    -resultBundlePath "$sortie/$nom.xcresult" \
    "$@" \
    test 2>&1 | tee "$sortie/$nom.log"
code="${PIPESTATUS[0]}"

python3 scripts/ci/junit-xcodebuild.py "$sortie/$nom.log" "$sortie/$nom.xml" || code=1
echo "xcodebuild test ($nom) : code de sortie $code"
exit "$code"
