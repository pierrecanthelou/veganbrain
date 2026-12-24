#!/usr/bin/env bash
# Envoi de l'app iOS vers TestFlight (tâche 28, docs/distribution.md, §5). Lancé par .github/workflows/testflight.yml,
# sur macOS, après `xcodegen generate`.
#
# Les valeurs viennent des secrets de l'environnement GitHub « testflight », rangés par scripts/installer-secrets.sh :
#   ASC_CLE       contenu du fichier .p8 de la clé d'API d'App Store Connect ;
#   ASC_CLE_ID    identifiant de cette clé ;
#   ASC_EMETTEUR  identifiant d'émetteur (« Issuer ID ») des clés de l'équipe ;
#   APPLE_EQUIPE  identifiant d'équipe Apple (« Team ID ») ;
#   SERVEUR       adresse du serveur, https://…, sans « / » final ;
#   OFF_CONTACT   adresse de contact du User-Agent Open Food Facts (OFF-02, tâche 29).
# NUMERO_BUILD est le numéro de build, fourni par le workflow.
#
# 1. L'adresse du serveur et celle du contact d'OFF vont dans gradle.properties, comme sur le PC : Xcode lance lui-même Gradle (iosApp/project.yml),
#    on ne peut donc pas lui passer -Pveganbrain.serveur.
# 2. Archive Release sans signature : signer à l'archivage ferait créer à Xcode un certificat de développement
#    à chaque passage, sur un runner qui l'oublie aussitôt.
# 3. Export signé par le certificat de distribution gardé par Apple (signature automatique, -allowProvisioningUpdates,
#    clé d'API), et envoi direct à App Store Connect (destination « upload »). Non vérifié : que cette signature
#    marche en ligne de commande (docs/distribution.md, §5).

set -euo pipefail
set +x
umask 077

echouer() { echo "::error::$*"; exit 1; }

for nom in ASC_CLE ASC_CLE_ID ASC_EMETTEUR APPLE_EQUIPE SERVEUR OFF_CONTACT NUMERO_BUILD; do
    [ -n "${!nom:-}" ] || echouer "$nom manque : lance scripts/installer-secrets.sh (docs/distribution.md, §5)."
done
[[ "$SERVEUR" =~ ^https://[a-z0-9.-]+$ ]] || echouer "SERVEUR n'a pas la forme https://nom.domaine, sans « / » final."
# Même forme que celle qu'exige shared/build.gradle.kts ; le message ne cite pas la valeur.
[[ "$OFF_CONTACT" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]+$ ]] || echouer "OFF_CONTACT n'a pas la forme d'une adresse e-mail."
# Un à trois entiers séparés par des points (CFBundleVersion, documentation Apple), et jamais 1, refusé en Release.
[[ "$NUMERO_BUILD" =~ ^[0-9]+(\.[0-9]+){0,2}$ ]] || echouer "numéro de build « $NUMERO_BUILD » mal formé."
[ "$NUMERO_BUILD" != "1" ] || echouer "le numéro de build 1 est réservé aux builds de test."

travail="${RUNNER_TEMP:-$(mktemp -d)}/testflight"
rm -rf "$travail"
mkdir -p "$travail"
cle="$travail/AuthKey_${ASC_CLE_ID}.p8"
trap 'rm -f "$cle"' EXIT
printf '%s\n' "$ASC_CLE" > "$cle"
grep -q -- '-----BEGIN PRIVATE KEY-----' "$cle" || echouer "ASC_CLE n'est pas le contenu d'un fichier .p8."

# 1. Adresses du serveur et du contact d'OFF pour Gradle.
dossier_gradle="${GRADLE_USER_HOME:-$HOME/.gradle}"
mkdir -p "$dossier_gradle"
printf 'veganbrain.serveur=%s\n' "$SERVEUR" >> "$dossier_gradle/gradle.properties"
printf 'veganbrain.offContact=%s\n' "$OFF_CONTACT" >> "$dossier_gradle/gradle.properties"

# 2. Archive non signée.
archive="$travail/VeganBrain.xcarchive"
xcodebuild \
    -project iosApp/VeganBrain.xcodeproj \
    -scheme VeganBrain \
    -configuration Release \
    -destination 'generic/platform=iOS' \
    -archivePath "$archive" \
    DEVELOPMENT_TEAM="$APPLE_EQUIPE" \
    CURRENT_PROJECT_VERSION="$NUMERO_BUILD" \
    CODE_SIGNING_ALLOWED=NO \
    archive

lu="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleVersion' "$archive/Products/Applications/VeganBrain.app/Info.plist")"
[ "$lu" = "$NUMERO_BUILD" ] || echouer "numéro de build $NUMERO_BUILD demandé, CFBundleVersion vaut « $lu »."
icone="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIcons:CFBundlePrimaryIcon:CFBundleIconName' "$archive/Products/Applications/VeganBrain.app/Info.plist" 2>&1 || true)"
[ "$icone" = "AppIcon" ] || echouer "l'archive n'a pas l'icône AppIcon (CFBundleIconName : « $icone »)."
echo "Archive prête, build $lu."

# 3. Export signé et envoi. manageAppVersionAndBuildNumber à false : Xcode garde notre numéro.
options="$travail/ExportOptions.plist"
cat > "$options" <<FIN
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>method</key>
    <string>app-store-connect</string>
    <key>destination</key>
    <string>upload</string>
    <key>signingStyle</key>
    <string>automatic</string>
    <key>teamID</key>
    <string>${APPLE_EQUIPE}</string>
    <key>manageAppVersionAndBuildNumber</key>
    <false/>
    <key>uploadSymbols</key>
    <true/>
</dict>
</plist>
FIN

xcodebuild \
    -exportArchive \
    -archivePath "$archive" \
    -exportPath "$travail/export" \
    -exportOptionsPlist "$options" \
    -allowProvisioningUpdates \
    -authenticationKeyPath "$cle" \
    -authenticationKeyID "$ASC_CLE_ID" \
    -authenticationKeyIssuerID "$ASC_EMETTEUR"

echo "Build $NUMERO_BUILD envoyé à App Store Connect. Apple le traite avant qu'il apparaisse dans TestFlight."
