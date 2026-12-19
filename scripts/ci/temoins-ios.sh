#!/usr/bin/env bash
# Témoins des tests iOS (tâches 13 et 16), après scripts/ci/tester-app-ios.sh : chaque test doit échouer
# quand on casse ce qu'il vérifie. Un témoin modifie une ligne du code, relance le test concerné et
# exige que XCTest y signale une assertion en échec (une ligne « error: -[Classe methode] » dans le
# journal) : un échec de build ne compte pas. Le fichier est rétabli ensuite, même en cas d'erreur.
#
# OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES saute la phase Gradle du projet Xcode (iosApp/project.yml),
# qui sinon régénérerait Jetons.swift et effacerait la modification ; le framework partagé est déjà
# construit par les étapes précédentes.
#
# Résultat en JUnit (build/ios/temoins.xml), lu par scripts/ci/resume-tests.py.

set -uo pipefail

sortie="build/ios"
mkdir -p "$sortie"
rapport="$sortie/temoins.xml"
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

# temoin <nom> <fichier> <texte d'origine> <texte modifié> <cible -only-testing> <classe XCTest> [motif]
# motif, facultatif : texte exigé sur au moins une des lignes « error: » de la classe, pour que l'échec
# vienne bien du défaut posé et pas d'un problème déjà là.
temoin() {
    local nom="$1" avant="$3" apres="$4" cible="$5" classe="$6" motif="${7:-}"
    fichier="$2"
    total=$((total + 1))
    echo "::group::Témoin $nom"
    sauvegarde="$(mktemp)"
    cp "$fichier" "$sauvegarde"
    if ! python3 - "$fichier" "$avant" "$apres" <<'PY'
import sys
chemin, avant, apres = sys.argv[1:4]
texte = open(chemin, encoding="utf-8").read()
if texte.count(avant) != 1:
    sys.exit(f"« {avant} » trouvé {texte.count(avant)} fois dans {chemin}, 1 attendu")
open(chemin, "w", encoding="utf-8").write(texte.replace(avant, apres))
PY
    then
        echo "::error::Témoin $nom : modification impossible, le test n'est pas éprouvé"
        cas+=("$nom|modification impossible dans $fichier")
        restaurer
        echo "::endgroup::"
        return
    fi
    bash scripts/ci/tester-app-ios.sh "temoin-$nom" "-only-testing:$cible" OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES
    local code=$?
    restaurer
    local erreurs
    erreurs="$(grep -E "error: -\[$classe " "$sortie/temoin-$nom.log" | grep -cF -- "$motif" || true)"
    echo "Témoin $nom : code de sortie $code, assertions en échec dans $classe${motif:+ portant « $motif »} : $erreurs"
    if [ "$code" -ne 0 ] && [ "$erreurs" -gt 0 ]; then
        mordus=$((mordus + 1))
        cas+=("$nom|")
    else
        echo "::error::Témoin $nom : le test n'a pas échoué sur la modification (code $code, $erreurs assertion(s) en échec)"
        cas+=("$nom|le test n'a pas échoué sur la modification (code $code, $erreurs assertion(s) en échec)")
    fi
    echo "::endgroup::"
}

# Jetons : le fond clair passe de #EAF4EA à #EAF4EB ; JetonsTests doit le voir.
temoin "jetons-fond-clair" \
    "shared/build/generated/veganbrain/jetons/swift/Jetons.swift" \
    "fond: couleur(0xEAF4EA)," \
    "fond: couleur(0xEAF4EB)," \
    "VeganBrainTests/JetonsTests" \
    "VeganBrainTests.JetonsTests"

# LIS-08, navigation : toucher un onglet n'envoie plus l'intention ; l'onglet ne devient pas courant.
temoin "lis08-navigation" \
    "iosApp/VeganBrain/EcranPrincipal.swift" \
    "onglets.envoyer(intention: OngletsIntentionChoisir(onglet: onglet))" \
    "_ = onglet" \
    "VeganBrainUITests/OngletsUITests" \
    "VeganBrainUITests.OngletsUITests"

# LIS-08, marque : l'onglet courant ne porte plus le trait « sélectionné ».
temoin "lis08-marque" \
    "iosApp/VeganBrain/EcranPrincipal.swift" \
    ".accessibilityAddTraits(courant ? .isSelected : [])" \
    ".accessibilityAddTraits([])" \
    "VeganBrainUITests/OngletsUITests" \
    "VeganBrainUITests.OngletsUITests"

# Tâche 16, A11 : le défaut volontaire, un bouton sans nom accessible (ce que LIS-02 interdit aux
# pastilles), posé dans le contenu de l'onglet : un rond touchable, sans texte ni libellé. L'audit
# d'AccessibiliteUITests doit le signaler : l'échec exigé porte le marqueur du gestionnaire de l'audit,
# pas celui d'une autre assertion. Si l'audit échoue déjà sur l'app intacte, tests.xml rend la CI rouge.
temoin "a11y-bouton-sans-nom-ios" \
    "iosApp/VeganBrain/EcranPrincipal.swift" \
    $'            .background(palette.fond.ignoresSafeArea())' \
    $'            .background(palette.fond.ignoresSafeArea())\n            .overlay { Button {} label: { Circle().fill(palette.encre).frame(width: 48, height: 48) } }' \
    "VeganBrainUITests/AccessibiliteUITests" \
    "VeganBrainUITests.AccessibiliteUITests" \
    "AUDIT-PROBLEME"

# FPR-11 : le contenu de la fiche ne répond plus au glissement vers le bas, seule la barre y répond.
temoin "fpr11-glissement-contenu" \
    "iosApp/VeganBrain/FeuilleFiche.swift" \
    ".simultaneousGesture(glissement { tirage > 40 })" \
    "" \
    "VeganBrainUITests/CoeurUITests/testGlisserLaFicheVersLeBasVautFermer" \
    "VeganBrainUITests.CoeurUITests" \
    "FPR-11 : sans modification"

# FPR-11 : le geste ferme la fiche même quand elle ne fait que défiler.
temoin "fpr11-defilement" \
    "iosApp/VeganBrain/FeuilleFiche.swift" \
    "glissement { tirage > 40 }" \
    "glissement()" \
    "VeganBrainUITests/CoeurUITests/testRemonterDansUneFicheLongueNeLaFermePas" \
    "VeganBrainUITests.CoeurUITests" \
    "ne doit pas la fermer"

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
