#!/usr/bin/env bash
# Installation de XcodeGen pour le job macOS (tâche 12), version fixée, empreinte vérifiée.
# L'empreinte est le « digest » de l'asset xcodegen.zip, lu par l'API GitHub (releases/tags/2.49.0)
# et recalculé sur le fichier téléchargé le 2026-11-28. Licence MIT.
# Le dossier bin est ajouté au PATH des étapes suivantes (GITHUB_PATH).

set -euo pipefail

version="2.49.0"
empreinte="ae5598b33a19ad1e23e775d6648f97375c3529c970905f489358a21055b65e53"

outils="${RUNNER_TEMP:-$(mktemp -d)}/xcodegen-${version}"
mkdir -p "$outils"
curl -fsSL -o "$outils/xcodegen.zip" "https://github.com/yonaskolb/XcodeGen/releases/download/${version}/xcodegen.zip"
echo "${empreinte}  $outils/xcodegen.zip" | shasum -a 256 -c -
unzip -q -o "$outils/xcodegen.zip" -d "$outils"

binaire="$outils/xcodegen/bin/xcodegen"
lipo -info "$binaire" # le runner macos-26 est arm64
"$binaire" --version

if [ -n "${GITHUB_PATH:-}" ]; then
    echo "$outils/xcodegen/bin" >> "$GITHUB_PATH"
fi
