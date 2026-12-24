#!/usr/bin/env bash
# Range les secrets du projet hors du dépôt. À lancer soi-même (Git Bash sous Windows) :
#   bash scripts/installer-secrets.sh
# Chaque étape se passe d'un « non » : relance le script quand tu as la valeur.
#
# Valeurs gérées (chaque tâche qui en introduit une l'ajoute ici, docs/suivi.md), dans ~/.gradle/gradle.properties :
#   veganbrain.offContact      adresse de contact du User-Agent Open Food Facts (OFF-02) ;
#   veganbrain.serveur         adresse du serveur (tâche 28) ; pas un secret, mais elle porte le nom du compte
#                              Cloudflare, et le dépôt est public ;
#   veganbrain.cleEnvoi        chemin de la clé d'envoi Android (~/.veganbrain/envoi.p12), créée ici ;
#   veganbrain.cleEnvoiSecret  son mot de passe, tiré au hasard, jamais affiché.
#
# Et chez GitHub, dans les secrets de l'environnement « testflight » (docs/distribution.md, §5), lus par
# .github/workflows/testflight.yml et par lui seul :
#   ASC_CLE       contenu du fichier .p8 de la clé d'API d'App Store Connect, lu là où tu l'as téléchargé ;
#   ASC_CLE_ID    identifiant de cette clé ;
#   ASC_EMETTEUR  identifiant d'émetteur (« Issuer ID ») ;
#   APPLE_EQUIPE  identifiant d'équipe Apple (« Team ID ») ;
#   SERVEUR       adresse du serveur, reprise de veganbrain.serveur ci-dessus ;
#   OFF_CONTACT   adresse de contact Open Food Facts, reprise de veganbrain.offContact ci-dessus (tâche 29) : sans
#                 elle, l'app de TestFlight partirait avec l'adresse fictive. Étape à part, pour ne pas redonner la clé.
# Les valeurs passent à `gh secret set` par son entrée standard, jamais en argument ; gh les chiffre avant l'envoi.
#
# Garanties :
#   - saisie masquée (sauf l'adresse du serveur), jamais écrite dans un journal ni passée en argument de commande ;
#   - refus d'écrire dans un fichier suivi par Git (un fichier ignoré ou hors dépôt est accepté) ;
#   - relançable : seule la ligne de la clé est remplacée, les autres lignes restent intactes.
#
# Le dossier cible suit GRADLE_USER_HOME s'il est défini (c'est aussi ce que lit Gradle),
# sinon ~/.gradle.

set -euo pipefail
set +x
umask 077

dossier_gradle="${GRADLE_USER_HOME:-$HOME/.gradle}"
cible="$dossier_gradle/gradle.properties"

dire() { printf '%s\n' "$*" >&2; }
echouer() { dire "Erreur : $*"; exit 1; }

# Refuse un fichier suivi ou suivable par Git. Hors d'un dépôt, git renvoie 128 : accepté.
verifier_hors_suivi() {
    local fichier="$1" dossier
    dossier="$(dirname "$fichier")"
    [ -d "$dossier" ] || return 0
    command -v git > /dev/null 2>&1 || echouer "git introuvable : impossible de vérifier que $fichier est hors suivi."
    if git -C "$dossier" rev-parse --is-inside-work-tree > /dev/null 2>&1; then
        if git -C "$dossier" ls-files --error-unmatch -- "$fichier" > /dev/null 2>&1; then
            echouer "$fichier est suivi par Git : refus d'y écrire un secret."
        fi
        if ! git -C "$dossier" check-ignore -q -- "$fichier"; then
            echouer "$fichier est dans un dépôt Git sans être ignoré : refus d'y écrire un secret."
        fi
    fi
}

# Lit une valeur masquée deux fois et la place dans la variable nommée par $1.
lire_secret() {
    local __nom="$1" libelle="$2" motif="$3" premiere seconde
    while true; do
        IFS= read -rs -p "$libelle : " premiere || echouer "saisie interrompue."
        dire ""
        IFS= read -rs -p "Confirmer : " seconde || echouer "saisie interrompue."
        dire ""
        premiere="${premiere%$'\r'}"
        seconde="${seconde%$'\r'}"
        if [ "$premiere" != "$seconde" ]; then
            dire "Les deux saisies diffèrent, on recommence."
        elif [[ ! "$premiere" =~ $motif ]]; then
            dire "Forme refusée, on recommence."
        else
            printf -v "$__nom" '%s' "$premiere"
            return 0
        fi
        [ -t 0 ] || echouer "saisie invalide et entrée non interactive."
    done
}

# Remplace (ou ajoute) la ligne « cle=valeur » de $cible sans toucher aux autres lignes.
ranger_propriete() {
    local cle="$1" valeur="$2" temporaire motif_cle
    mkdir -p "$dossier_gradle"
    verifier_hors_suivi "$cible"
    temporaire="$(mktemp "$dossier_gradle/.gradle.properties.XXXXXX")"
    trap 'rm -f "$temporaire"' EXIT
    # Forme « cle=valeur », « cle:valeur » ou « cle valeur » (toutes valides en .properties).
    motif_cle="^[[:space:]]*${cle//./\\.}([[:space:]]|[=:])"
    if [ -f "$cible" ]; then
        # -U : garde les fins de ligne CRLF des autres lignes telles quelles (grep de Git Bash).
        grep -U -v -E "$motif_cle" "$cible" > "$temporaire" || [ $? -eq 1 ] ||
            echouer "$cible illisible : rien n'est changé."
        # Ajoute un saut de ligne final s'il manquait, pour ne pas coller la nouvelle ligne.
        if [ -s "$temporaire" ] && [ -n "$(tail -c 1 "$temporaire")" ]; then
            printf '\n' >> "$temporaire"
        fi
    fi
    printf '%s=%s\n' "$cle" "$valeur" >> "$temporaire"
    mv -f "$temporaire" "$cible"
    trap - EXIT
}

deja_present() {
    local cle="$1"
    [ -f "$cible" ] && grep -q -E "^[[:space:]]*${cle//./\\.}([[:space:]]|[=:])" "$cible"
}

# Vrai si l'on répond oui ; une entrée fermée vaut non.
demander() {
    local reponse
    IFS= read -r -p "$1 [o/N] " reponse || reponse=""
    case "${reponse%$'\r'}" in
        o|O|oui|Oui) return 0 ;;
        *) return 1 ;;
    esac
}

# Vrai s'il faut demander la valeur de la clé $1.
a_ranger() {
    mkdir -p "$dossier_gradle"
    verifier_hors_suivi "$cible"
    if deja_present "$1"; then
        demander "Une valeur existe déjà. La remplacer ?" || { dire "Inchangée."; return 1; }
    else
        demander "La donner maintenant ?" || { dire "Passée."; return 1; }
    fi
}

installer_contact_off() {
    local cle="veganbrain.offContact" adresse
    dire ""
    dire "Adresse de contact Open Food Facts (OFF-02), rangée dans $cible."
    a_ranger "$cle" || return 0
    lire_secret adresse "Adresse" '^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]+$'
    ranger_propriete "$cle" "$adresse"
    unset adresse
    dire "Rangée."
}

installer_serveur() {
    local cle="veganbrain.serveur" adresse
    dire ""
    dire "Adresse du serveur, affichée par « bash scripts/serveur.sh publier », rangée dans $cible."
    a_ranger "$cle" || return 0
    while true; do
        IFS= read -r -p "Adresse (https://…, sans « / » final) : " adresse || echouer "saisie interrompue."
        adresse="${adresse%$'\r'}"
        [[ "$adresse" =~ ^https://[a-z0-9.-]+$ ]] && break
        dire "Forme refusée, on recommence."
        [ -t 0 ] || echouer "saisie invalide et entrée non interactive."
    done
    ranger_propriete "$cle" "$adresse"
    dire "Rangée."
}

# Chemin lisible par Java et Gradle sous Windows (C:/…), inchangé ailleurs.
chemin_natif() { if command -v cygpath > /dev/null; then cygpath -m "$1"; else printf '%s' "$1"; fi; }

installer_cle_envoi() {
    local cle="veganbrain.cleEnvoi" fichier="$HOME/.veganbrain/envoi.p12"
    dire ""
    dire "Clé d'envoi Android (Google Play), créée dans $fichier ; son mot de passe va dans $cible."
    mkdir -p "$dossier_gradle" "$(dirname "$fichier")"
    verifier_hors_suivi "$cible"
    verifier_hors_suivi "$fichier"
    if [ -e "$fichier" ]; then
        if ! deja_present "$cle" || ! deja_present "${cle}Secret"; then
            echouer "la clé existe, mais $cible a perdu son chemin ou son mot de passe : docs/distribution.md, §4."
        fi
        dire "La clé existe déjà : inchangée."
        return 0
    fi
    demander "La créer maintenant ?" || { dire "Passée."; return 0; }
    command -v keytool > /dev/null || echouer "keytool introuvable : il est dans le dossier bin du JDK, à mettre dans le PATH."
    command -v openssl > /dev/null || echouer "openssl introuvable : il vient avec Git Bash."
    SECRET_ENVOI="$(openssl rand -hex 24)"
    export SECRET_ENVOI
    # Rangés avant la création : une clé sans mot de passe connu ne servirait à rien.
    ranger_propriete "$cle" "$(chemin_natif "$fichier")"
    ranger_propriete "${cle}Secret" "$SECRET_ENVOI"
    keytool -genkeypair -keystore "$(chemin_natif "$fichier")" -storetype PKCS12 -alias envoi \
        -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=VeganBrain" -storepass:env SECRET_ENVOI
    unset SECRET_ENVOI
    dire "Créée."
}

racine="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
environnement="testflight"

# Range la valeur lue sur l'entrée standard dans le secret $1 de l'environnement GitHub.
ranger_chez_github() {
    (cd "$racine" && gh secret set "$1" --env "$environnement" > /dev/null) ||
        echouer "gh n'a pas pu ranger $1 : rien d'autre n'est envoyé."
}

# Valeur de la propriété $1 de $cible, vide si elle manque.
lire_propriete() {
    [ -f "$cible" ] || return 0
    grep -E "^[[:space:]]*${1//./\\.}[[:space:]]*[=:]" "$cible" | tail -n 1 | sed -E 's/^[^=:]*[=:][[:space:]]*//' | tr -d '\r'
}

# gh installé, connecté, et l'environnement GitHub présent.
verifier_github() {
    command -v gh > /dev/null || echouer "gh introuvable : installe GitHub CLI, puis « gh auth login »."
    (cd "$racine" && gh auth status > /dev/null 2>&1) || echouer "gh n'est pas connecté : lance « gh auth login »."
    (cd "$racine" && gh api "repos/{owner}/{repo}/environments/$environnement" > /dev/null 2>&1) ||
        echouer "l'environnement « $environnement » n'existe pas chez GitHub : docs/distribution.md, §5."
}

installer_testflight() {
    local chemin contenu identifiant emetteur equipe serveur
    dire ""
    dire "Envoi vers TestFlight : clé d'API d'App Store Connect et adresse du serveur, rangées chez GitHub,"
    dire "dans l'environnement « $environnement » (docs/distribution.md, §5)."
    demander "Les ranger maintenant ?" || { dire "Passées."; return 0; }
    verifier_github

    serveur="$(lire_propriete veganbrain.serveur)"
    [[ "$serveur" =~ ^https://[a-z0-9.-]+$ ]] ||
        echouer "range d'abord l'adresse du serveur (étape précédente de ce script)."

    while true; do
        IFS= read -r -p "Chemin du fichier .p8 téléchargé (AuthKey_….p8) : " chemin || echouer "saisie interrompue."
        chemin="${chemin%$'\r'}"
        if command -v cygpath > /dev/null; then chemin="$(cygpath -u "$chemin")"; fi
        if [ ! -f "$chemin" ]; then
            dire "Fichier introuvable, on recommence."
        elif git -C "$(dirname "$chemin")" rev-parse --is-inside-work-tree > /dev/null 2>&1; then
            echouer "$chemin est dans un dépôt Git : range-le ailleurs (docs/distribution.md, §5)."
        elif ! grep -q -- '-----BEGIN PRIVATE KEY-----' "$chemin"; then
            dire "Ce fichier n'est pas une clé .p8, on recommence."
        else
            break
        fi
        [ -t 0 ] || echouer "saisie invalide et entrée non interactive."
    done

    lire_secret identifiant "Identifiant de la clé (Key ID)" '^[A-Z0-9]{10}$'
    lire_secret emetteur "Identifiant d'émetteur (Issuer ID)" '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'
    lire_secret equipe "Identifiant d'équipe Apple (Team ID)" '^[A-Z0-9]{10}$'

    # Tout est lu avant le premier envoi : une saisie refusée ne laisse pas un environnement à moitié rempli.
    contenu="$(tr -d '\r' < "$chemin")"
    printf '%s\n' "$contenu" | ranger_chez_github ASC_CLE
    printf '%s' "$identifiant" | ranger_chez_github ASC_CLE_ID
    printf '%s' "$emetteur" | ranger_chez_github ASC_EMETTEUR
    printf '%s' "$equipe" | ranger_chez_github APPLE_EQUIPE
    printf '%s' "$serveur" | ranger_chez_github SERVEUR
    unset contenu identifiant emetteur equipe
    dire "Rangés. Le fichier .p8 reste où il est : garde-le en lieu sûr, hors du dépôt."
}

# Le job de GitHub n'a pas ~/.gradle/gradle.properties : l'adresse de contact d'OFF y passe par un secret (tâche 29).
installer_contact_testflight() {
    local contact
    dire ""
    dire "Adresse de contact Open Food Facts du build TestFlight, reprise de veganbrain.offContact et rangée chez"
    dire "GitHub, dans l'environnement « $environnement »."
    demander "La ranger maintenant ?" || { dire "Passée."; return 0; }
    verifier_github
    contact="$(lire_propriete veganbrain.offContact)"
    [[ "$contact" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]+$ ]] ||
        echouer "range d'abord l'adresse de contact Open Food Facts (première étape de ce script)."
    printf '%s' "$contact" | ranger_chez_github OFF_CONTACT
    unset contact
    dire "Rangée."
}

installer_contact_off
installer_serveur
installer_cle_envoi
installer_testflight
installer_contact_testflight
dire ""
dire "Terminé. Vérification sans afficher de valeur : git status doit rester propre."
