#!/usr/bin/env bash
# Lancement de l'app iOS vide sur simulateur (tâche 12), après `xcodegen generate`.
#
# 1. Choix du simulateur : le premier iPhone disponible du runtime iOS le plus récent, lu dans
#    `xcrun simctl list -j` plutôt qu'un nom codé en dur.
# 2. Build Debug pour ce simulateur, installation, lancement.
# 3. Preuve du lancement : le processus rendu par `simctl launch` vit encore 10 s plus tard
#    (les apps du simulateur sont des processus de l'hôte), et une capture d'écran est gardée.
#    Le résultat est écrit en JUnit (build/ios/lancement.xml) pour scripts/ci/resume-tests.py.

set -euo pipefail

sortie="build/ios"
mkdir -p "$sortie"
identifiant="app.veganbrain.ios"

read -r udid nom runtime < <(xcrun simctl list devices available -j | python3 -c '
import json, re, sys
appareils = json.load(sys.stdin)["devices"]
def version(cle):
    m = re.search(r"iOS-(\d+)-(\d+)", cle)
    return (int(m.group(1)), int(m.group(2))) if m else None
runtimes = sorted((v, k) for k in appareils if (v := version(k)))
for v, cle in reversed(runtimes):
    iphones = [a for a in appareils[cle] if a["name"].startswith("iPhone")]
    if iphones:
        a = iphones[0]
        print(a["udid"], a["name"].replace(" ", "_"), "iOS-%d.%d" % v)
        break
else:
    sys.exit("Aucun simulateur iPhone disponible")
')
[ -n "${udid:-}" ] || { echo "::error::Aucun simulateur iPhone trouvé"; exit 1; }
echo "Simulateur : $nom ($runtime), $udid"

xcrun simctl boot "$udid" 2>/dev/null || true # déjà démarré : pas une erreur
xcrun simctl bootstatus "$udid" -b

xcodebuild \
    -project iosApp/VeganBrain.xcodeproj \
    -scheme VeganBrain \
    -configuration Debug \
    -destination "id=$udid" \
    -derivedDataPath "$sortie/derived" \
    build

app="$sortie/derived/Build/Products/Debug-iphonesimulator/VeganBrain.app"
xcrun simctl install "$udid" "$app"
lance="$(xcrun simctl launch "$udid" "$identifiant")"
echo "$lance"
pid="${lance##*: }"

sleep 10
if ! ps -p "$pid" -o comm= | grep -q VeganBrain; then
    echo "::error::L'app ne tourne plus 10 s après son lancement (PID $pid)"
    exit 1
fi
xcrun simctl io "$udid" screenshot "$sortie/lancement.png"

cat > "$sortie/lancement.xml" <<XML
<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="lancement" tests="1" failures="0" errors="0" skipped="0">
  <testcase classname="lancement" name="app SwiftUI lancée sur ${nom//_/ } (${runtime}), PID ${pid} vivant après 10 s"/>
</testsuite>
XML
echo "App lancée, PID $pid vivant après 10 s"
