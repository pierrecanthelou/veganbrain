#!/usr/bin/env bash
# Lancement de l'app iOS vide sur simulateur (tâche 12), après `xcodegen generate`.
#
# 1. Choix du simulateur : le premier iPhone disponible du runtime iOS le plus récent, lu dans
#    `xcrun simctl list -j` plutôt qu'un nom codé en dur (scripts/ci/choisir-simulateur.py).
# 2. Build Debug pour ce simulateur, installation, lancement.
# 3. Preuve du lancement : le processus rendu par `simctl launch` vit encore 10 s plus tard
#    (les apps du simulateur sont des processus de l'hôte), et une capture d'écran est gardée.
# 4. Numéro de build, dont dépend la reprise après une erreur de l'app (ERR-03) : celui passé à
#    xcodebuild arrive dans l'app, et un build Release qui garde le numéro 1 est refusé.
#    Le résultat est écrit en JUnit (build/ios/lancement.xml) pour scripts/ci/resume-tests.py.

set -euo pipefail

sortie="build/ios"
mkdir -p "$sortie"
identifiant="app.veganbrain.ios"

read -r udid nom runtime < <(xcrun simctl list devices available -j | python3 scripts/ci/choisir-simulateur.py)
[ -n "${udid:-}" ] || { echo "::error::Aucun simulateur iPhone trouvé"; exit 1; }
echo "Simulateur : $nom ($runtime), $udid"

xcrun simctl boot "$udid" 2>/dev/null || true # déjà démarré : pas une erreur
xcrun simctl bootstatus "$udid" -b

# construire <configuration> [réglages passés à xcodebuild…]
# -destination-timeout : 30 s par défaut (xcodebuild(1)). Sur une machine lente, le simulateur démarré restait
# introuvable (« Unable to find a device matching the provided destination specifier », run 51770089007).
construire() {
    local configuration="$1"
    shift
    xcodebuild \
        -project iosApp/VeganBrain.xcodeproj \
        -scheme VeganBrain \
        -configuration "$configuration" \
        -destination "id=$udid" \
        -destination-timeout 180 \
        -derivedDataPath "$sortie/derived" \
        "$@" \
        build
}

construire Debug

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

# Construite après le lancement et jamais installée : l'app du simulateur garde le numéro 1 des tests.
numero=4242
construire Debug "CURRENT_PROJECT_VERSION=$numero"
lu="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleVersion' "$app/Info.plist")"
if [ "$lu" != "$numero" ]; then
    echo "::error::Numéro de build $numero passé à xcodebuild, CFBundleVersion vaut « $lu »"
    exit 1
fi
# Icône, chiffrement et orientations, relus dans l'app construite : App Store Connect a refusé un envoi sans eux
# (run 51578658855 : CFBundleIconName absent, icônes iPhone 120 px et iPad 152 px absentes, orientations iPad absentes).
for cle in 'CFBundleIcons:CFBundlePrimaryIcon:CFBundleIconName' 'CFBundleIcons~ipad:CFBundlePrimaryIcon:CFBundleIconName'; do
    icone="$(/usr/libexec/PlistBuddy -c "Print :$cle" "$app/Info.plist" 2>&1 || true)"
    if [ "$icone" != "AppIcon" ]; then
        echo "::error::L'app construite n'a pas l'icône AppIcon ($cle : « $icone »)"
        exit 1
    fi
done
orientations="$(/usr/libexec/PlistBuddy -c 'Print :UISupportedInterfaceOrientations~ipad' "$app/Info.plist" 2>&1 || true)"
for o in Portrait PortraitUpsideDown LandscapeLeft LandscapeRight; do
    if ! printf '%s\n' "$orientations" | grep -qx "[[:space:]]*UIInterfaceOrientation$o"; then
        echo "::error::Orientation UIInterfaceOrientation$o absente pour l'iPad : « $orientations »"
        exit 1
    fi
done
chiffrement="$(/usr/libexec/PlistBuddy -c 'Print :ITSAppUsesNonExemptEncryption' "$app/Info.plist" 2>&1 || true)"
if [ "$chiffrement" != "false" ]; then
    echo "::error::ITSAppUsesNonExemptEncryption vaut « $chiffrement » au lieu de false"
    exit 1
fi
if construire Release > "$sortie/release-sans-numero.log" 2>&1; then
    echo "::error::Un build Release sans numéro de build a été accepté"
    exit 1
fi
if ! grep -q "numéro de build resté à 1" "$sortie/release-sans-numero.log"; then
    tail -n 40 "$sortie/release-sans-numero.log"
    echo "::error::Le build Release a échoué pour une autre raison que son numéro"
    exit 1
fi

cat > "$sortie/lancement.xml" <<XML
<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="lancement" tests="2" failures="0" errors="0" skipped="0">
  <testcase classname="lancement" name="app SwiftUI lancée sur ${nom//_/ } (${runtime}), PID ${pid} vivant après 10 s"/>
  <testcase classname="lancement" name="numero-de-build"/>
</testsuite>
XML
echo "App lancée, PID $pid vivant après 10 s"
