#!/usr/bin/env bash
# App Bundle signé pour le test interne Google Play (tâche 28), à lancer soi-même (Git Bash sous Windows) :
#   bash scripts/construire-android.sh
# puis à déposer dans la Play Console (docs/distribution.md, §4).
#
# Construit le dernier commit de main, et rien d'autre. Google Play refuse un numéro de version déjà envoyé, et au-delà
# de 2100000000 (https://developer.android.com/studio/publish/versioning). Le même commit peut être renvoyé, par exemple
# avec une autre adresse de serveur ou une autre clé : le numéro vient donc de l'heure du lancement, pas du commit. Les
# numéros déjà pris sur ce PC sont gardés dans ~/.veganbrain/versions-android, au cas où l'horloge recule.
# La mutation passe avant chaque version (docs/cadrage.md:411).

set -euo pipefail
cd "$(dirname "$0")/.."

echouer() { printf 'Erreur : %s\n' "$*" >&2; exit 1; }

[ -z "$(git status --porcelain)" ] || echouer "des fichiers ne sont pas commités."
git fetch --quiet origin main
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || echouer "ce n'est pas le dernier commit de main."

# Secondes depuis le 1er janvier 2026, 0 h UTC, ou le dernier numéro pris plus un s'il est plus grand. Le numéro est
# réservé avant le build : mkdir échoue si un autre lancement vient de le prendre, et un build raté ne le rend pas.
pris="$HOME/.veganbrain/versions-android"
mkdir -p "$pris"
dernier="$(ls "$pris" | sort -n | tail -n 1)"
version="$(($(date +%s) - 1767225600))"
[ "$version" -gt "${dernier:-0}" ] || version="$((${dernier:-0} + 1))"
[ "$version" -le 2100000000 ] || echouer "numéro $version au-delà du maximum de Google : vérifie la date du PC."
mkdir "$pris/$version" || echouer "un autre lancement vient de prendre le numéro $version : relance."
./gradlew :shared:jvmTest :shared:pitest :androidApp:bundleRelease "-Pveganbrain.version=$version"

paquet="androidApp/build/outputs/bundle/release/androidApp-release.aab"
[ -f "$paquet" ] || echouer "$paquet n'a pas été produit."
printf '\nVersion %s, commit %s, à déposer dans la Play Console :\n%s\n' "$version" "$(git rev-parse --short HEAD)" "$paquet"
