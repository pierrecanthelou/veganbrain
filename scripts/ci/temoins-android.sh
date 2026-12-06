#!/usr/bin/env bash
# Témoins des tests Android sur émulateur (tâche 16), lancés par scripts/ci/tests-emulateur.sh avant les
# tests instrumentés eux-mêmes : chaque témoin pose un défaut dans le code de l'app, relance la classe de
# test visée et exige qu'elle échoue sur ce défaut. Un échec de build ne compte pas : il faut un cas en
# échec dans le rapport JUnit, avec le motif attendu. Le fichier est rétabli ensuite, même en cas d'erreur.
#
# Modèle : scripts/ci/temoins-ios.sh. Ils passent avant les vrais tests parce que chaque lancement de
# connectedDebugAndroidTest remplace les rapports de androidApp/build/outputs/androidTest-results/connected/,
# que lit scripts/ci/resume-tests.py ; ceux des témoins sont déplacés dans build/emulateur/temoins/.
#
# Résultat en JUnit (build/emulateur/temoins.xml), lu par scripts/ci/resume-tests.py.
# Tourne aussi en local sous Git Bash, avec un émulateur ouvert.

set -uo pipefail

sortie="build/emulateur"
mkdir -p "$sortie/temoins"
rapport="$sortie/temoins.xml"
resultats="androidApp/build/outputs/androidTest-results/connected"
cas=()
mordus=0
total=0

restaurer() {
    if [ -n "${sauvegarde:-}" ] && [ -f "$sauvegarde" ]; then
        cp "$sauvegarde" "$fichier"
        rm -f "$sauvegarde"
    fi
    sauvegarde=""
}
trap restaurer EXIT

# Remplace dans un fichier chaque paire (texte d'origine, texte modifié) ; chaque texte d'origine doit y
# figurer une seule fois.
modifier() {
    python3 - "$@" <<'PY'
import sys
chemin, paires = sys.argv[1], sys.argv[2:]
texte = open(chemin, encoding="utf-8").read()
for avant, apres in zip(paires[::2], paires[1::2]):
    if texte.count(avant) != 1:
        sys.exit(f"« {avant} » trouvé {texte.count(avant)} fois dans {chemin}, 1 attendu")
    texte = texte.replace(avant, apres)
open(chemin, "w", encoding="utf-8").write(texte)
PY
}

# Compte les cas en échec de la classe dont le message contient le motif.
echecs() {
    python3 - "$1" "$2" "$3" <<'PY'
import glob, sys, xml.etree.ElementTree as ET
dossier, classe, motif = sys.argv[1:4]
n = 0
for chemin in glob.glob(f"{dossier}/**/*.xml", recursive=True):
    for cas in ET.parse(chemin).getroot().iter("testcase"):
        if cas.get("classname", "").endswith("." + classe):
            for e in list(cas.findall("failure")) + list(cas.findall("error")):
                if motif in (e.get("message", "") + (e.text or "")):
                    n += 1
print(n)
PY
}

# temoin <nom> <fichier> <classe de test> <motif attendu> <avant> <après> [<avant> <après>…]
temoin() {
    local nom="$1" classe="$3" motif="$4"
    fichier="$2"
    shift 4
    total=$((total + 1))
    echo "::group::Témoin $nom"
    sauvegarde="$(mktemp)"
    cp "$fichier" "$sauvegarde"
    if ! modifier "$fichier" "$@"; then
        echo "::error::Témoin $nom : modification impossible, le test n'est pas éprouvé"
        cas+=("$nom|modification impossible dans $fichier")
        restaurer
        echo "::endgroup::"
        return
    fi
    rm -rf "$resultats"
    ./gradlew :androidApp:connectedDebugAndroidTest \
        "-Pandroid.testInstrumentationRunnerArguments.class=app.veganbrain.android.$classe" \
        2>&1 | tee "$sortie/temoins/$nom.log"
    local code="${PIPESTATUS[0]}"
    restaurer
    local n
    n="$(echecs "$resultats" "$classe" "$motif")"
    rm -rf "$sortie/temoins/$nom"
    [ -d "$resultats" ] && mv "$resultats" "$sortie/temoins/$nom"
    echo "Témoin $nom : code de sortie $code, cas de $classe en échec sur « $motif » : $n"
    if [ "$code" -ne 0 ] && [ "$n" -gt 0 ]; then
        mordus=$((mordus + 1))
        cas+=("$nom|")
    else
        echo "::error::Témoin $nom : le test n'a pas échoué sur le défaut (code $code, $n cas en échec sur « $motif »)"
        cas+=("$nom|le test n'a pas échoué sur le défaut (code $code, $n cas en échec)")
    fi
    echo "::endgroup::"
}

# Tâche 16 : le défaut volontaire, un bouton sans nom accessible (ce que LIS-02 interdit aux pastilles),
# posé dans l'écran principal. Les contrôles ATF d'AccessibiliteTest doivent le signaler
# (SpeakableTextPresentCheck, « may not have a label readable by screen readers »).
temoin "a11y-bouton-sans-nom" \
    "androidApp/src/main/kotlin/app/veganbrain/android/MainActivity.kt" \
    "AccessibiliteTest" \
    "SpeakableTextPresentCheck" \
    "Box(Modifier.fillMaxSize().padding(marges))" \
    "Box(Modifier.fillMaxSize().padding(marges)) { Box(Modifier.size(48.dp).clickable {}) }" \
    "import androidx.compose.foundation.layout.Box" \
    "import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp"

# A11-06 : le libellé des onglets est rétréci à 60 dp ; à 200 %, « Produits » passe sur deux lignes, et
# verifierLibelleEntier doit le voir (le cas à 100 % reste vert).
temoin "a11y-libelle-coupe" \
    "androidApp/src/main/kotlin/app/veganbrain/android/MainActivity.kt" \
    "AccessibiliteTest" \
    "un mot est coup" \
    "label = { Text(libelle) }," \
    "label = { Text(libelle, modifier = Modifier.width(60.dp)) }," \
    "import androidx.compose.foundation.layout.Box" \
    "import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp"

# A11-03 : deux cibles voisines de 24 dp, nommées pour que le nom accessible ne soit pas en cause. Compose
# agrandit chacune jusqu'à 48 dp, mais leurs zones de toucher se recouvrent. Deux témoins sur ce défaut :
# le contrôle propre à la taille (ciblesTactilesDesOngletsFont48dpSansSeRecouvrir, motif sans accent comme
# le précédent) et le TouchTargetSizeCheck des contrôles ATF, qui le signale aussi (essai du 2026-12-06).
cibles_avant="Box(Modifier.fillMaxSize().padding(marges))"
cibles_apres="Box(Modifier.fillMaxSize().padding(marges)) {
            Row(Modifier.padding(24.dp)) {
                Box(Modifier.size(24.dp).clickable {}.semantics { contentDescription = \"Cible A\" })
                Box(Modifier.size(24.dp).clickable {}.semantics { contentDescription = \"Cible B\" })
            }
        }"
cibles_imports="import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp"
temoin "a11y-cibles-trop-petites" \
    "androidApp/src/main/kotlin/app/veganbrain/android/MainActivity.kt" \
    "AccessibiliteTest" \
    "zones de toucher" \
    "$cibles_avant" "$cibles_apres" \
    "import androidx.compose.foundation.layout.Box" "$cibles_imports"
temoin "a11y-cibles-trop-petites-atf" \
    "androidApp/src/main/kotlin/app/veganbrain/android/MainActivity.kt" \
    "AccessibiliteTest" \
    "TouchTargetSizeCheck" \
    "$cibles_avant" "$cibles_apres" \
    "import androidx.compose.foundation.layout.Box" "$cibles_imports"

{
    echo '<?xml version="1.0" encoding="UTF-8"?>'
    echo "<testsuite name=\"temoins\" tests=\"$total\" failures=\"$((total - mordus))\" errors=\"0\" skipped=\"0\">"
    for entree in "${cas[@]}"; do
        nom="${entree%%|*}"
        motif="${entree#*|}"
        if [ -z "$motif" ]; then
            echo "  <testcase classname=\"temoins\" name=\"$nom\"/>"
        else
            echo "  <testcase classname=\"temoins\" name=\"$nom\"><failure message=\"$motif\"/></testcase>"
        fi
    done
    echo "</testsuite>"
} > "$rapport"

echo "Témoins : $mordus sur $total ont fait échouer leur test"
[ "$mordus" -eq "$total" ]
