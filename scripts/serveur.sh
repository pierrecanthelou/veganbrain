#!/usr/bin/env bash
# Serveur de veganbrain (tâche 28), à lancer soi-même (Git Bash sous Windows), après `wrangler login` :
#   bash scripts/serveur.sh publier          base D1, bucket R2, migrations et Worker mis en ligne ; relançable
#   bash scripts/serveur.sh lier <personne>  code à usage unique, valable 10 minutes, pour relier un téléphone (SYN-18)
#   bash scripts/serveur.sh appareils        téléphones reliés
#   bash scripts/serveur.sh revoquer <id>    retire un téléphone : son jeton ne vaut plus rien (SYN-14)
#
# <personne> : un surnom, rangé dans D1 seulement. Tous les téléphones partagent le carnet « commun ».
# Le dépôt est public : l'identifiant de la base n'y entre pas. Il est relu chez Cloudflare à chaque lancement et
# mis dans worker/.wrangler/, ignoré par Git. Le code de liaison ne s'affiche qu'ici ; D1 n'en reçoit que
# l'empreinte. Le jeton du téléphone ne passe jamais par ce poste.
# Options relevées dans wrangler 4.92.0 et https://developers.cloudflare.com/d1/wrangler-commands/ (2026-12-08).

set -euo pipefail
script="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
cd "$(dirname "$0")/../worker"

base="veganbrain"
photos="veganbrain-photos" # aussi dans worker/wrangler.jsonc
config=".wrangler/production.jsonc"

dire() { printf '%s\n' "$*" >&2; }
echouer() { dire "Erreur : $*"; exit 1; }

command -v node > /dev/null || echouer "node introuvable."
command -v wrangler > /dev/null || echouer "wrangler introuvable : npm install -g wrangler"

identifiant() {
    local liste
    liste="$(wrangler d1 list --json)" || echouer "Cloudflare ne répond pas. Connecte-toi : wrangler login"
    printf '%s' "$liste" | node -e '
        const bases = JSON.parse(require("fs").readFileSync(0, "utf8"));
        process.stdout.write(bases.find((b) => b.name === process.argv[1])?.uuid ?? "");' "$base"
}

# La configuration du dépôt, avec le vrai identifiant et des chemins relatifs à .wrangler/.
configurer() {
    local id="$1"
    [[ "$id" =~ ^[0-9a-f-]{36}$ ]] || echouer "base « $base » introuvable : lance d'abord « publier »."
    mkdir -p .wrangler
    node -e '
        const fs = require("fs");
        const [, id, sortie] = process.argv;
        const remplacer = (texte, avant, apres) => {
            if (texte.split(avant).length !== 2) throw new Error(`wrangler.jsonc : ${avant} attendu une fois`);
            return texte.replace(avant, apres);
        };
        let texte = fs.readFileSync("wrangler.jsonc", "utf8");
        texte = remplacer(texte, "00000000-0000-0000-0000-000000000000", id);
        texte = remplacer(texte, "\"src/index.ts\"", "\"../src/index.ts\"");
        texte = remplacer(texte, "\"migrations_dir\": \"migrations\"", "\"migrations_dir\": \"../migrations\"");
        fs.writeFileSync(sortie, texte);' "$id" "$config"
}

sql() { wrangler d1 execute "$base" --remote --yes --config "$config" --command "$@"; }

publier() {
    [ -z "$(git status --porcelain -- .)" ] || echouer "worker/ a des modifications non commitées."
    local id
    id="$(identifiant)"
    if [ -z "$id" ]; then
        dire "Création de la base D1 « $base »."
        # Hors de worker/ : sans fichier de configuration, wrangler ne propose pas de le modifier.
        (cd "$(mktemp -d)" && wrangler d1 create "$base" > /dev/null)
        id="$(identifiant)"
    fi
    configurer "$id"
    # `info` échoue si le bucket n'existe pas ; s'il échoue pour une autre raison, `create` échoue aussi et le dit.
    if ! (cd "$(mktemp -d)" && wrangler r2 bucket info "$photos" > /dev/null 2>&1); then
        dire "Création du bucket R2 « $photos »."
        (cd "$(mktemp -d)" && wrangler r2 bucket create "$photos" >&2) ||
            echouer "bucket R2 non créé : R2 demande une souscription, à activer une fois dans le tableau de bord Cloudflare (R2)."
    fi
    wrangler d1 migrations apply "$base" --remote --config "$config"
    # Répondre non à wrangler n'est pas une erreur pour lui : sans ce contrôle, le Worker partirait sur l'ancien schéma.
    [[ "$(wrangler d1 migrations list "$base" --remote --config "$config")" == *"No migrations to apply"* ]] ||
        echouer "des migrations restent à appliquer : le serveur n'est pas mis en ligne."
    wrangler deploy --config "$config"
    dire ""
    dire "L'adresse en https:// ci-dessus est celle du serveur : donne-la à scripts/installer-secrets.sh."
}

lier() {
    local personne="$1" code empreinte
    [[ "$personne" =~ ^[a-z0-9-]{1,32}$ ]] || echouer "surnom attendu : minuscules, chiffres et tirets, 32 au plus."
    configurer "$(identifiant)"
    # 8 signes de la base 32 de Crockford, 40 bits (worker/src/liaison.ts).
    read -r code empreinte < <(node -e '
        const { createHash, randomInt } = require("crypto");
        const alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
        const code = Array.from({ length: 8 }, () => alphabet[randomInt(32)]).join("");
        console.log(code, createHash("sha256").update(code).digest("hex"));')
    sql "INSERT OR IGNORE INTO carnets (id) VALUES ('commun');
INSERT OR IGNORE INTO membres (carnet, utilisateur) VALUES ('commun', '$personne');
DELETE FROM liaisons WHERE expire_le <= unixepoch() * 1000;
INSERT INTO liaisons (empreinte, utilisateur, carnet, expire_le) VALUES ('$empreinte', '$personne', 'commun', (unixepoch() + 600) * 1000);" > /dev/null
    dire "Dans l'app, touche « Relier ce téléphone » et tape ce code, valable 10 minutes :"
    printf '\n    %s-%s\n\n' "${code:0:4}" "${code:4}"
}

case "${1:-}" in
    publier) publier ;;
    lier) lier "${2:-}" ;;
    appareils)
        configurer "$(identifiant)"
        sql "SELECT id, utilisateur, cree_le FROM appareils ORDER BY cree_le;"
        ;;
    revoquer)
        [[ "${2:-}" =~ ^[A-Za-z0-9_-]{1,64}$ ]] || echouer "identifiant de téléphone attendu (voir « appareils »)."
        configurer "$(identifiant)"
        [[ "$(sql "DELETE FROM appareils WHERE id = '$2' RETURNING id;" --json)" == *"\"$2\""* ]] ||
            echouer "aucun téléphone « $2 » (voir « appareils »)."
        dire "Révoqué."
        ;;
    *) sed -n '2,6p' "$script" | sed 's/^# \{0,1\}//' >&2; exit 2 ;;
esac
