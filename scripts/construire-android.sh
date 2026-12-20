#!/usr/bin/env bash
# App Bundle signé pour le test interne Google Play (tâche 28), à lancer soi-même (Git Bash sous Windows) :
#   bash scripts/construire-android.sh
# puis à déposer dans la Play Console (docs/distribution.md, §4).
#
# Construit le dernier commit de main, et rien d'autre. Le numéro de version est le nombre de commits : il augmente
# à chaque fusion, comme Google Play l'exige (https://developer.android.com/studio/publish/versioning).
# La mutation passe avant chaque version (docs/cadrage.md:411).

set -euo pipefail
cd "$(dirname "$0")/.."

echouer() { printf 'Erreur : %s\n' "$*" >&2; exit 1; }

[ -z "$(git status --porcelain)" ] || echouer "des fichiers ne sont pas commités."
git fetch --quiet origin main
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || echouer "ce n'est pas le dernier commit de main."
[ "$(git rev-parse --is-shallow-repository)" = "false" ] || echouer "historique incomplet : le numéro serait faux."

version="$(git rev-list --count HEAD)"
./gradlew :shared:jvmTest :shared:pitest :androidApp:bundleRelease "-Pveganbrain.version=$version"

paquet="androidApp/build/outputs/bundle/release/androidApp-release.aab"
[ -f "$paquet" ] || echouer "$paquet n'a pas été produit."
printf '\nVersion %s, à déposer dans la Play Console :\n%s\n' "$version" "$paquet"
