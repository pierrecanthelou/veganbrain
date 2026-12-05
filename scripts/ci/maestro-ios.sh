#!/usr/bin/env bash
# Maestro sur simulateur iOS (tâche 14, spike Maestro volet iOS, spikes/maestro/README.md), dans le job
# macOS, après les tests de l'app (scripts/ci/tester-app-ios.sh) et avant les témoins, qui reconstruisent
# l'app avec une ligne cassée.
#
# 1. L'app est réinstallée depuis le build des tests, puis le flux technique du squelette
#    (spikes/maestro/flows/onglets.yaml, le même fichier que sous Android, APP_ID=app.veganbrain.ios)
#    tourne une fois. Son rapport (build/ios/maestro/rapport.xml) est exigé par
#    scripts/ci/resume-tests.py ios. La hiérarchie vue par Maestro est gardée (hierarchie-app.json) :
#    elle montre ce que `id:` et `selected` lisent sur iOS.
# 2. Si SPIKE_MAESTRO vaut true (PR et lancement à la main, pas la nuit) : le banc iOS
#    (spikes/maestro/banc-ios/) est construit, puis chaque flux du spike tourne REPETITIONS fois, le banc
#    réinstallé avant chaque essai pour repartir d'autorisations vierges. Un flux du spike en échec ne
#    fait pas échouer le job : c'est un résultat à lire. Le tableau va dans le résumé du job, les sorties
#    de Maestro (captures, commandes) dans l'artefact rapports-tests-ios.
#
# Code de sortie : 0, sauf si Maestro ou le banc ne s'installent pas. L'échec du flux onglets est
# relevé par resume-tests.py, qui lit son rapport.

set -uo pipefail

sortie="build/ios/maestro"
mkdir -p "$sortie/spike"
repetitions="${REPETITIONS:-3}"

# Le pilote iOS de Maestro démarre plus lentement sur un runner que les 15 s par défaut
# (MAESTRO_DRIVER_STARTUP_TIMEOUT, en ms, https://docs.maestro.dev/maestro-cli/environment-variables).
export MAESTRO_DRIVER_STARTUP_TIMEOUT=180000

read -r udid simulateur runtime < <(xcrun simctl list devices available -j | python3 scripts/ci/choisir-simulateur.py)
[ -n "${udid:-}" ] || { echo "::error::Aucun simulateur iPhone trouvé"; exit 1; }
echo "Simulateur : $simulateur ($runtime), $udid"
xcrun simctl boot "$udid" 2>/dev/null || true # déjà démarré : pas une erreur
xcrun simctl bootstatus "$udid" -b

# Le pilote de Maestro (un lanceur XCTest installé sur le simulateur) ne doit pas gêner les témoins qui
# suivent, eux aussi lancés par xcodebuild test : le simulateur est éteint en sortie, et
# tester-app-ios.sh le redémarre.
trap 'xcrun simctl shutdown "$udid" 2>/dev/null || true' EXIT

# `--device` : option globale, avant la sous-commande
# (https://docs.maestro.dev/maestro-cli/maestro-cli-commands-and-options).
maestro_ios() { maestro --device "$udid" "$@"; }

app="build/ios/derived/Build/Products/Debug-iphonesimulator/VeganBrain.app"
xcrun simctl install "$udid" "$app" || { echo "::error::App absente : $app"; exit 1; }

echo "::group::Flux onglets (exigé)"
maestro_ios test --no-ansi \
    -e APP_ID=app.veganbrain.ios \
    --format JUNIT --output "$sortie/rapport.xml" \
    --test-output-dir "$sortie/onglets" \
    spikes/maestro/flows/onglets.yaml
echo "Flux onglets : code de sortie $?"
maestro_ios hierarchy > "$sortie/hierarchie-app.json" 2> "$sortie/hierarchie-app.err" ||
    echo "::warning::maestro hierarchy a échoué (voir hierarchie-app.err)"
echo "::endgroup::"

if [ "${SPIKE_MAESTRO:-false}" != "true" ]; then
    echo "Flux du spike sautés (SPIKE_MAESTRO=${SPIKE_MAESTRO:-})"
    exit 0
fi

echo "::group::Banc iOS : génération et build"
xcodegen generate --spec spikes/maestro/banc-ios/project.yml
xcodebuild \
    -project spikes/maestro/banc-ios/BancMaestro.xcodeproj \
    -target BancMaestro \
    -configuration Debug \
    -sdk iphonesimulator \
    -arch arm64 \
    SYMROOT="$PWD/build/ios/banc" \
    build > "$sortie/banc-build.log" 2>&1
code_build=$?
tail -30 "$sortie/banc-build.log"
echo "::endgroup::"
banc="build/ios/banc/Debug-iphonesimulator/BancMaestro.app"
if [ "$code_build" -ne 0 ] || [ ! -d "$banc" ]; then
    echo "::error::Build du banc iOS en échec (code $code_build), voir build/ios/maestro/banc-build.log"
    exit 1
fi

# Tableau du résumé écrit au fil des essais : si l'étape dépasse son délai, ce qui a tourné reste lu.
resume="$sortie/spike/resume.md"
{
    echo "## Spike Maestro iOS (tâche 14)"
    echo
    echo "Simulateur : ${simulateur//_/ } ($runtime). Un échec ici ne fait pas échouer le job : c'est un résultat du spike."
    echo
    echo "| Flux | Essai | Code | Première commande en échec |"
    echo "|---|---|---|---|"
} | tee "$resume" >> "${GITHUB_STEP_SUMMARY:-/dev/null}"

# essai <nom> <app : banc|app> <flux> [options de maestro test…]
essai() {
    local nom="$1" cible="$2" flux="$3"
    shift 3
    local i
    for i in $(seq 1 "$repetitions"); do
        local dossier="$sortie/spike/$nom-$i"
        mkdir -p "$dossier"
        if [ "$cible" = "banc" ]; then
            # Autorisations remises à zéro (TCC, dont la caméra) et banc réinstallé. Que la
            # désinstallation efface aussi l'autorisation de notifier n'est pas vérifié : les flux
            # « défaut » passent donc en premier.
            xcrun simctl uninstall "$udid" app.veganbrain.banc 2>/dev/null || true
            xcrun simctl privacy "$udid" reset all app.veganbrain.banc 2>/dev/null || true
            # Banc non installé : les essais suivants ne mesureraient rien, l'étape échoue (en-tête).
            if ! xcrun simctl install "$udid" "$banc"; then
                echo "| $nom | $i | installation du banc en échec | |" | tee -a "$resume" >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
                echo "::error::Installation du banc en échec avant $nom, essai $i"
                exit 1
            fi
        fi
        echo "::group::Spike $nom, essai $i"
        maestro_ios test --no-ansi "$@" \
            --format JUNIT --output "$dossier/rapport.xml" \
            --test-output-dir "$dossier" \
            "$flux" 2>&1 | tee "$dossier/sortie.txt"
        local code="${PIPESTATUS[0]}"
        echo "::endgroup::"
        # Captures écrites dans le dossier courant par certaines versions : rangées avec l'essai.
        mv -f ./*.png "$dossier"/ 2>/dev/null || true
        # Première commande en échec, telle que Maestro l'écrit (« … FAILED »), pour le tableau.
        local echec
        echec="$(grep -m1 -E 'FAILED' "$dossier/sortie.txt" | sed -e 's/|/\\|/g' | cut -c1-160)"
        echo "| $nom | $i | $code | ${echec:-} |" | tee -a "$resume" >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
        echo "Spike $nom, essai $i : code de sortie $code"
    done
}

essai onglets app spikes/maestro/flows/onglets.yaml -e APP_ID=app.veganbrain.ios
essai paysage app spikes/maestro/flows/paysage.yaml -e APP_ID=app.veganbrain.ios
essai mode-avion-on app spikes/maestro/flows/mode-avion-on.yaml -e APP_ID=app.veganbrain.ios
# Ordre explicite : les flux qui mesurent le défaut de launchApp avant ceux qui accordent.
for flux in camera-defaut notif-defaut camera-accordee camera-refus notif-demande notif-refus \
    notif-deny-lancement notif-touchee notif-centre reseau-mode-avion; do
    essai "banc-ios/$flux" banc "spikes/maestro/flows/banc-ios/$flux.yaml"
done
xcrun simctl uninstall "$udid" app.veganbrain.banc 2>/dev/null || true
maestro_ios test --no-ansi -e APP_ID=app.veganbrain.ios spikes/maestro/flows/mode-avion-off.yaml >/dev/null 2>&1 || true
exit 0
