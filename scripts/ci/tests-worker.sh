#!/usr/bin/env bash
# Tests W du Worker (tâche 19, docs/suivi.md ; SYN-14, docs/criteres.md:188), lancés par le job « Worker » de
# .github/workflows/ci-linux.yml : `npm ci` sur le lockfile versionné, puis les témoins, puis les vrais tests.
#
# Témoins, sur le modèle de scripts/ci/temoins-android.sh : chacun pose un défaut dans le code du Worker, relance
# Vitest et exige qu'au moins un cas de la suite « syn14 » échoue avec le motif attendu. Un échec de lancement
# (aucun cas en échec dans le rapport) ne compte pas. Le fichier est rétabli ensuite, même en cas d'erreur.
# Ils remplacent l'essai d'échec local : sur le poste de développement, Smart App Control empêche workerd de
# démarrer (docs/suivi.md, tâche 19).
#
# Rapports : worker/build/test-results/junit.xml (vrais tests) et build/worker/temoins.xml (témoins), lus par
# `scripts/ci/resume-tests.py worker`.

set -uo pipefail

sortie="build/worker"
mkdir -p "$sortie/temoins"
rapport="$sortie/temoins.xml"
junit="worker/build/test-results/junit.xml"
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

# Compte les cas en échec de la suite dont le message contient le motif.
echecs() {
    python3 - "$1" "$2" "$3" <<'PY'
import os, sys, xml.etree.ElementTree as ET
chemin, suite_voulue, motif = sys.argv[1:4]
n = 0
if os.path.exists(chemin):
    for suite in ET.parse(chemin).getroot().iter("testsuite"):
        if suite.get("name") != suite_voulue:
            continue
        for cas in suite.iter("testcase"):
            for e in list(cas.findall("failure")) + list(cas.findall("error")):
                if motif in (e.get("message", "") + (e.text or "")):
                    n += 1
print(n)
PY
}

vitest() {
    (cd worker && npx vitest run)
}

# temoin <nom> <fichier> <suite> <motif attendu> <avant> <après> [<avant> <après>…]
temoin() {
    local nom="$1" suite="$3" motif="$4"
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
    rm -f "$junit"
    vitest 2>&1 | tee "$sortie/temoins/$nom.log"
    local code="${PIPESTATUS[0]}"
    restaurer
    local n
    n="$(echecs "$junit" "$suite" "$motif")"
    [ -f "$junit" ] && mv "$junit" "$sortie/temoins/$nom.xml"
    echo "Témoin $nom : code de sortie $code, cas de $suite en échec sur « $motif » : $n"
    if [ "$code" -ne 0 ] && [ "$n" -gt 0 ]; then
        mordus=$((mordus + 1))
        cas+=("$nom|")
    else
        echo "::error::Témoin $nom : le test n'a pas échoué sur le défaut (code $code, $n cas en échec sur « $motif »)"
        cas+=("$nom|le test n'a pas échoué sur le défaut (code $code, $n cas en échec)")
    fi
    echo "::endgroup::"
}

echo "::group::npm ci (worker/package-lock.json)"
(cd worker && npm ci --ignore-scripts) || { echo "::error::npm ci a échoué"; exit 1; }
echo "::endgroup::"

# SYN-14 : sans le contrôle, une requête sans jeton reçoit des données au lieu d'un refus.
temoin "syn14-sans-controle" \
    "worker/src/index.ts" \
    "syn14" \
    "to be 401" \
    "if (appareil === null) return refus();" \
    "if (appareil === null) return Response.json({ appareil: \"?\", utilisateur: \"?\" });"

# SYN-14 : un autre schéma que Bearer est accepté.
temoin "syn14-schema-ignore" \
    "worker/src/authentification.ts" \
    "syn14" \
    "to be 401" \
    'morceaux[0] !== "Bearer"' \
    'morceaux[0] === ""'

# Empreinte : D1 est interrogée avec le jeton en clair au lieu de son empreinte ; le jeton enrôlé n'est
# plus reconnu.
temoin "syn14-jeton-en-clair" \
    "worker/src/authentification.ts" \
    "syn14" \
    "to be 200" \
    ".bind(await empreinte(jeton))" \
    ".bind(jeton)"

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

echo "::group::Tests du Worker"
rm -f "$junit"
vitest
code=$?
echo "::endgroup::"

[ "$code" -eq 0 ] && [ "$mordus" -eq "$total" ]
