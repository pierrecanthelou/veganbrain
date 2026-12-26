#!/usr/bin/env bash
# Maestro sur simulateur iOS (tâche 14, spike Maestro volet iOS, spikes/maestro/README.md), dans le job
# macOS, après les tests de l'app (scripts/ci/tester-app-ios.sh), même s'ils ont échoué, et avant les
# témoins, qui reconstruisent l'app avec une ligne cassée.
#
# 1. L'app est réinstallée depuis build/ios/derived (le build des tests, ou celui du lancement si
#    celui des tests a échoué), puis le flux technique du squelette
#    (spikes/maestro/flows/onglets.yaml, le même fichier que sous Android, APP_ID=app.veganbrain.ios)
#    le parcours de la tranche 1 (coeur.yaml, tâche 28), celui du scan (scan.yaml, tâche 29) et celui
#    des photos (photos.yaml, tâche 30), ces deux-là sur iOS seulement pour l'instant, tournent une
#    fois. Leur rapport (build/ios/maestro/rapport.xml) est exigé par scripts/ci/resume-tests.py ios.
#    La hiérarchie vue par Maestro est gardée (hierarchie-app.json) :
#    elle montre ce que `id:` et `selected` lisent sur iOS.
# 2. Si SPIKE_MAESTRO vaut true (PR et lancement à la main, pas la nuit) : le banc iOS
#    (spikes/maestro/banc-ios/) est construit, puis chaque flux de FLUX_SPIKE (noms de
#    spikes/maestro/flows/banc-ios/, séparés par des espaces) tourne REPETITIONS fois, le banc
#    réinstallé avant chaque essai. Le premier run (PR #6) a mesuré tous les flux et la tâche 14 est
#    close sur ce run : FLUX_SPIKE est vide par défaut, il sert à relancer un flux à la main
#    (spikes/maestro/README.md, « Volet iOS »). `simctl privacy` ne remet à zéro que les services TCC, et
#    l'autorisation de notifier n'en fait pas partie : avant un flux qui suppose une autorisation
#    vierge, ou au moins non refusée, le banc lit donc son propre état (sonde `--etat-autorisations`,
#    relancée jusqu'à trois fois si elle ne répond pas). Si l'état n'est pas celui que le flux exige,
#    le simulateur est effacé (`simctl erase`), puis l'état relu ; s'il ne convient toujours pas, ou
#    si la sonde reste muette alors que le flux exige un état, l'essai n'est pas lancé et le tableau
#    le dit. Un flux du spike en échec ne fait pas échouer le job : c'est un résultat à lire. Le
#    tableau va dans le résumé du job, les sorties de Maestro (captures, commandes) dans l'artefact
#    rapports-tests-ios.
#    Avant chaque essai de notif-centre, le simulateur est redémarré : un essai en échec laisse le
#    centre de notifications ouvert par-dessus l'app.
#    Budget : BUDGET_SPIKE secondes depuis le début du script (40 min par défaut, sous les 50 min de
#    l'étape) ; au-delà, plus aucun essai ne part. Au premier run, l'étape a dépassé ses 50 min :
#    GitHub l'a marquée en échec, mais Maestro a continué en tâche de fond pendant les témoins, sur le
#    même simulateur.
#
# Code de sortie : 0, sauf si Maestro ou le banc ne s'installent pas, ou si le simulateur ne
# redémarre pas après un effacement ou avant notif-centre. L'échec des flux onglets et coeur est relevé par resume-tests.py, qui lit
# son rapport.

set -uo pipefail

sortie="build/ios/maestro"
mkdir -p "$sortie/spike"
repetitions="${REPETITIONS:-3}"
flux_spike="${FLUX_SPIKE:-}"
budget="${BUDGET_SPIKE:-2400}"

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

echo "::group::Flux onglets, coeur, scan et photos (exigés)"
maestro_ios test --no-ansi \
    -e APP_ID=app.veganbrain.ios \
    --format JUNIT --output "$sortie/rapport.xml" \
    --test-output-dir "$sortie/app" \
    spikes/maestro/flows/onglets.yaml spikes/maestro/flows/coeur.yaml spikes/maestro/flows/scan.yaml \
    spikes/maestro/flows/photos.yaml
echo "Flux onglets, coeur, scan et photos : code de sortie $?"
maestro_ios hierarchy > "$sortie/hierarchie-app.json" 2> "$sortie/hierarchie-app.err" ||
    echo "::warning::maestro hierarchy a échoué (voir hierarchie-app.err)"
echo "::endgroup::"

if [ "${SPIKE_MAESTRO:-false}" != "true" ]; then
    echo "Flux du spike sautés (SPIKE_MAESTRO=${SPIKE_MAESTRO:-})"
    exit 0
fi
if [ -z "${flux_spike// /}" ]; then
    echo "Flux du spike sautés : FLUX_SPIKE vide (tâche 14 close), banc non construit"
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
    echo "« État avant » : autorisations lues par le banc juste avant l'essai (sonde \`--etat-autorisations\`)."
    echo
    echo "| Flux | Essai | État avant | Code | Première commande en échec |"
    echo "|---|---|---|---|---|"
} | tee "$resume" >> "${GITHUB_STEP_SUMMARY:-/dev/null}"

ligne() { echo "$1" | tee -a "$resume" >> "${GITHUB_STEP_SUMMARY:-/dev/null}"; }

# Banc désinstallé puis réinstallé, autorisations TCC remises à zéro (la caméra en est ; l'autorisation
# de notifier non, d'où la sonde). Code non nul si le banc ne s'installe pas.
reinstaller_banc() {
    xcrun simctl uninstall "$udid" app.veganbrain.banc 2>/dev/null || true
    xcrun simctl install "$udid" "$banc" || return 1
    xcrun simctl privacy "$udid" reset all app.veganbrain.banc ||
        echo "::warning::simctl privacy reset all a échoué : la sonde dira si l'état est vierge"
}

# Sonde : le banc, lancé avec --etat-autorisations, écrit « etat notifications=… camera=… » sur sa
# sortie standard puis se ferme. `--stdout=<chemin>` range cette sortie dans un fichier (aide de
# `simctl launch` ; option non combinable avec --console). Écrit « notifications=… camera=… », ou rien
# si la ligne n'arrive pas en 20 s.
etat_banc() {
    local fichier="$PWD/$sortie/spike/etat-banc.txt" t
    rm -f "$fichier"
    xcrun simctl launch --terminate-running-process --stdout="$fichier" "$udid" app.veganbrain.banc \
        --etat-autorisations > /dev/null 2>&1 || return 0
    for t in $(seq 1 20); do
        grep -q '^etat ' "$fichier" 2>/dev/null && break
        sleep 1
    done
    xcrun simctl terminate "$udid" app.veganbrain.banc > /dev/null 2>&1 || true
    grep -m1 '^etat ' "$fichier" 2>/dev/null | sed -e 's/^etat //'
}

# Sonde relancée tant qu'elle ne répond pas, trois fois au plus. Écrit l'état lu, ou rien.
etat_banc_insistant() {
    local essai_sonde etat=""
    for essai_sonde in 1 2 3; do
        etat="$(etat_banc)"
        [ -n "$etat" ] && break
        echo "::warning::sonde des autorisations muette (tentative $essai_sonde sur 3)" >&2
    done
    echo "$etat"
}

# etat_admis <autorisation=valeur1,valeur2> <état lu par la sonde> : vrai si l'autorisation a l'une
# des valeurs admises.
etat_admis() {
    local autorisation="${1%%=*}" valeur
    for valeur in $(echo "${1#*=}" | tr ',' ' '); do
        case " $2 " in *" $autorisation=$valeur "*) return 0 ;; esac
    done
    return 1
}

# Simulateur éteint puis redémarré, sans effacement : ferme ce qu'un essai a laissé ouvert (centre de
# notifications). Les apps et les autorisations restent.
redemarrer_simulateur() {
    xcrun simctl shutdown "$udid" 2>/dev/null || true
    xcrun simctl boot "$udid" && xcrun simctl bootstatus "$udid" -b > /dev/null
}

# Cause du premier échec, pour le tableau. Maestro 2.12.1 l'écrit en fin de flux :
# « [Failed] <flux> (<durée>) (<cause>) » ; une sortie plus ancienne : « <commande>... FAILED ».
# Les crochets sont échappés : nus, `[Failed]` serait une classe de caractères. Les « | » sont
# échappés en « \| » pour ne pas couper la ligne du tableau Markdown.
premier_echec() {
    local l
    l="$(grep -m1 -E '^\[Failed\]|FAILED$' "$1" 2>/dev/null)"
    case "$l" in
        "[Failed] "*) l="$(printf '%s\n' "$l" | sed -E 's/^\[Failed\] [^ ]+ \([^)]*\) \((.*)\)$/\1/')" ;;
    esac
    printf '%s\n' "$l" | sed -e 's/|/\\|/g' | cut -c1-160
}

# Simulateur effacé (toutes les autorisations, toutes les apps), redémarré, banc réinstallé.
effacer_simulateur() {
    xcrun simctl shutdown "$udid" 2>/dev/null || true
    xcrun simctl erase "$udid" &&
        xcrun simctl boot "$udid" &&
        xcrun simctl bootstatus "$udid" -b > /dev/null &&
        reinstaller_banc
}

# essai <nom> <app : banc|app> <état de départ exigé : autorisation=valeurs admises, ou -> <flux>
#       [options de maestro test…]
essai() {
    local nom="$1" cible="$2" exige="$3" flux="$4"
    shift 4
    local i
    for i in $(seq 1 "$repetitions"); do
        local dossier="$sortie/spike/$nom-$i" etat="-"
        mkdir -p "$dossier"
        if [ "$SECONDS" -ge "$budget" ]; then
            ligne "| $nom | $i | | non lancé | budget de $budget s épuisé |"
            echo "::warning::$nom, essai $i : budget de $budget s épuisé, essai non lancé"
            continue
        fi
        if [ "$nom" = "banc-ios/notif-centre" ] && ! redemarrer_simulateur; then
            ligne "| $nom | $i | redémarrage du simulateur en échec | | |"
            echo "::error::Redémarrage du simulateur en échec avant $nom, essai $i"
            exit 1
        fi
        if [ "$cible" = "banc" ]; then
            # Banc non installé : les essais suivants ne mesureraient rien, l'étape échoue (en-tête).
            if ! reinstaller_banc; then
                ligne "| $nom | $i | installation du banc en échec | | |"
                echo "::error::Installation du banc en échec avant $nom, essai $i"
                exit 1
            fi
            etat="$(etat_banc_insistant)"
            if [ "$exige" != "-" ] && [ -n "$etat" ] && ! etat_admis "$exige" "$etat"; then
                echo "::warning::$nom, essai $i : $etat après réinstallation, simulateur effacé"
                if ! effacer_simulateur; then
                    ligne "| $nom | $i | $etat, effacement du simulateur en échec | | |"
                    echo "::error::Effacement du simulateur ou réinstallation du banc en échec avant $nom, essai $i"
                    exit 1
                fi
                etat="$(etat_banc_insistant)"
                [ -z "$etat" ] || etat="$etat (simulateur effacé)"
            fi
            if [ -z "$etat" ] && [ "$exige" != "-" ]; then
                # Sonde muette sur un flux qui suppose un état de départ : le lancer mesurerait peut-être
                # une autorisation déjà accordée ou refusée. L'essai n'est pas lancé.
                ligne "| $nom | $i | non lu | non lancé | $exige attendu, sonde muette |"
                echo "::warning::$nom, essai $i : état des autorisations non lu, $exige non confirmé, essai non lancé"
                continue
            elif [ -z "$etat" ]; then
                # Flux sans exigence d'état : l'essai tourne, l'état reste inconnu dans le tableau.
                etat="non lu"
            elif [ "$exige" != "-" ] && ! etat_admis "$exige" "$etat"; then
                ligne "| $nom | $i | $etat | non lancé | $exige attendu |"
                echo "::warning::$nom, essai $i : $exige attendu même après effacement, essai non lancé"
                continue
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
        local echec
        echec="$(premier_echec "$dossier/sortie.txt")"
        ligne "| $nom | $i | $etat | $code | ${echec:-} |"
        echo "Spike $nom, essai $i : code de sortie $code"
    done
}

# Les flux de l'app (onglets, paysage, mode-avion-on) ne sont plus rejoués ici : 3 essais sur 3 au
# premier run. Le flux onglets reste exigé plus haut, à chaque run.
# État de départ que chaque flux du banc suppose, vérifié par la sonde. Les flux qui mesurent la
# première demande exigent une autorisation vierge (notDetermined). Ceux qui accordent les
# notifications admettent aussi « authorized », mais pas « denied » : iOS ne rouvre pas la boîte d'une
# autorisation refusée.
for flux in $flux_spike; do
    case "$flux" in
        notif-defaut | notif-demande | notif-refus | notif-deny-lancement) exige=notifications=notDetermined ;;
        notif-touchee | notif-centre) exige=notifications=notDetermined,authorized ;;
        camera-defaut | camera-refus) exige=camera=notDetermined ;;
        *) exige=- ;;
    esac
    essai "banc-ios/$flux" banc "$exige" "spikes/maestro/flows/banc-ios/$flux.yaml"
done
xcrun simctl uninstall "$udid" app.veganbrain.banc 2>/dev/null || true
exit 0
