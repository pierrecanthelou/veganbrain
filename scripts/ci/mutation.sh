#!/usr/bin/env bash
# Mutation du domaine (tâche 17), lancée par .github/workflows/mutation.yml ; tourne aussi en local sous
# Git Bash. Tâche Gradle : :shared:pitest (shared/build.gradle.kts), seuil de 70 % (docs/cadrage.md:410).
#
# 1. Témoin : Pitest lancé avec les seuls tests du design (app.veganbrain.design : jetons et contrastes),
#    qui n'appellent pas le domaine et n'en tuent donc aucun mutant. La tâche doit échouer sur le seuil
#    (« Mutation score of N is below threshold of 70 ») : sinon le seuil ne protège rien.
# 2. Le vrai passage, avec tous les tests. Son rapport reste dans shared/build/reports/pitest/.
#
# Un téléchargement refusé (Maven Central répond parfois 429 aux runners partagés : run 50259779670) est
# retenté, deux fois au plus. Un score sous le seuil ou un test en échec ne l'est jamais.
#
# Journaux dans build/mutation/ ; score écrit dans le résumé du job quand GITHUB_STEP_SUMMARY existe.

set -uo pipefail

sortie="build/mutation"
mkdir -p "$sortie"
echec=0

# pitest <journal> [options Gradle…] : code de sortie de Gradle dans `code`. --refresh-dependencies : sans
# elle, Gradle peut garder en cache l'absence d'un module.
pitest() {
    local journal="$1" essai
    shift
    for essai in 1 2 3; do
        if [ "$essai" -eq 1 ]; then
            ./gradlew :shared:pitest "$@" 2>&1 | tee "$journal"
        else
            ./gradlew :shared:pitest --refresh-dependencies "$@" 2>&1 | tee "$journal"
        fi
        code="${PIPESTATUS[0]}"
        if [ "$code" -eq 0 ] || [ "$essai" -eq 3 ] ||
            ! grep -qE "was not found in any of the following sources|Could not (resolve|GET|HEAD) " "$journal"; then
            return
        fi
        echo "::warning::Dépendances non téléchargées (essai $essai sur 3), nouvel essai dans $((essai * ATTENTE)) s"
        sleep "$((essai * ATTENTE))"
    done
}
ATTENTE="${ATTENTE:-60}"

echo "::group::Témoin du seuil"
pitest "$sortie/temoin.log" "-PtestsMutation=app.veganbrain.design.*"
echo "::endgroup::"
if [ "$code" -ne 0 ] && grep -qE "Mutation score of [0-9]+ is below threshold of 70" "$sortie/temoin.log"; then
    temoin="mordu (code $code, score sous le seuil)"
else
    temoin="NON MORDU (code $code, message de seuil absent)"
    echo "::error::Témoin du seuil de mutation : la tâche n'a pas échoué sur le seuil"
    echec=1
fi

pitest "$sortie/pitest.log"
score="$(grep -aE '^>> Generated [0-9]+ mutations Killed' "$sortie/pitest.log" | tail -1)"
if [ "$code" -ne 0 ]; then
    echo "::error::Mutation du domaine : échec (code $code). ${score:-score absent}"
    echec=1
fi

resume="## Mutation du domaine (Pitest)

- Score : ${score:-absent} (seuil 70 %, code de sortie $code)
- Témoin du seuil : $temoin"
echo "$resume"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    echo "$resume" >> "$GITHUB_STEP_SUMMARY"
fi
exit "$echec"
