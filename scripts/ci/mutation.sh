#!/usr/bin/env bash
# Mutation du domaine (tâche 17), lancée par .github/workflows/mutation.yml ; tourne aussi en local sous
# Git Bash. Tâche Gradle : :shared:pitest (shared/build.gradle.kts), seuil de 70 % (docs/cadrage.md:410).
#
# 1. Témoin : Pitest lancé avec les seuls tests du design (app.veganbrain.design : jetons et contrastes),
#    qui n'appellent pas le domaine et n'en tuent donc aucun mutant. La tâche doit échouer sur le seuil
#    (« Mutation score of N is below threshold of 70 ») : sinon le seuil ne protège rien.
# 2. Le vrai passage, avec tous les tests. Son rapport reste dans shared/build/reports/pitest/.
#
# Journaux dans build/mutation/ ; score écrit dans le résumé du job quand GITHUB_STEP_SUMMARY existe.

set -uo pipefail

sortie="build/mutation"
mkdir -p "$sortie"
echec=0

echo "::group::Témoin du seuil"
./gradlew :shared:pitest "-PtestsMutation=app.veganbrain.design.*" 2>&1 | tee "$sortie/temoin.log"
code="${PIPESTATUS[0]}"
echo "::endgroup::"
if [ "$code" -ne 0 ] && grep -qE "Mutation score of [0-9]+ is below threshold of 70" "$sortie/temoin.log"; then
    temoin="mordu (code $code, score sous le seuil)"
else
    temoin="NON MORDU (code $code, message de seuil absent)"
    echo "::error::Témoin du seuil de mutation : la tâche n'a pas échoué sur le seuil"
    echec=1
fi

./gradlew :shared:pitest 2>&1 | tee "$sortie/pitest.log"
code="${PIPESTATUS[0]}"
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
