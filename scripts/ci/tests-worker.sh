#!/usr/bin/env bash
# Tests C et W du Worker (tâches 19, 22, 26, 28 et 30, docs/suivi.md ; SYN-06, SYN-08, SYN-12 à SYN-16, SYN-17, SYN-18, fusion, refus du push), lancés
# par le job « Worker » de .github/workflows/ci-linux.yml : `npm ci` sur le lockfile versionné, puis les témoins, puis les vrais tests.
#
# Témoins, sur le modèle de scripts/ci/temoins-android.sh : chacun pose un défaut dans le code du Worker, relance
# Vitest et exige qu'au moins un cas de la suite visée échoue avec le motif attendu. Un échec de lancement
# (aucun cas en échec dans le rapport) ne compte pas. Le fichier est rétabli ensuite, même en cas d'erreur.
# Sur le poste de développement, Smart App Control a empêché workerd de démarrer (docs/suivi.md, tâche 19) ; il y
# démarre depuis le 2026-12-20, et un témoin s'y essaie donc aussi.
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

# Compte les cas en échec de la suite dont le message contient le motif. Seul l'attribut `message` est lu : le
# texte de l'élément porte aussi l'extrait de code autour de l'erreur, qui peut contenir le motif sans que
# l'assertion visée ait échoué.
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
                if motif in e.get("message", ""):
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

# SYN-06 : le serveur remplace la fiche entière (LWW par fiche) au lieu du seul champ modifié ; l'autre
# modification est perdue. L'espace devant `.bind` distingue la création de la fiche de l'effacement de ses champs.
temoin "syn06-fiche-entiere" \
    "worker/src/synchro.ts" \
    "syn06" \
    "SYN-06 : fiche" \
    " .bind(m.fiche, m.carnet, m.entite)," \
    " .bind(m.fiche, m.carnet, m.entite), db.prepare(\"DELETE FROM champs WHERE fiche = ?\").bind(m.fiche),"

# SYN-06 : LWW par fiche, l'HLC d'un champ est comparée à la plus grande de la fiche ; la modification de A,
# plus ancienne, arrivée après celle de B sur un autre champ, est perdue.
temoin "syn06-lww-par-fiche" \
    "worker/src/synchro.ts" \
    "syn06" \
    "SYN-06 : fiche" \
    "WHERE excluded.hlc > champs.hlc" \
    "WHERE excluded.hlc > (SELECT MAX(hlc) FROM champs AS autre WHERE autre.fiche = excluded.fiche)"

# SYN-13 : le pull ne filtre plus par carnet ; l'appareil de K1 reçoit les changements de K2.
temoin "syn13-sans-filtre" \
    "worker/src/synchro.ts" \
    "syn13" \
    "SYN-13 : changements du carnet" \
    "AND f.carnet IN (SELECT carnet FROM membres WHERE utilisateur = ?)" \
    "AND (f.carnet IN (SELECT carnet FROM membres WHERE utilisateur = ?) OR 1)"

# Refus du push : un élément du lot sans identifiant texte repart en 422 `refusee: null` au lieu d'un 400 ;
# le client ne saurait pas quelle mutation mettre de côté (revue Codex T1-R1 du 2026-12-14).
temoin "push-refus-sans-id-en-422" \
    "worker/src/synchro.ts" \
    "push-refus" \
    "to be 400" \
    "if (refusee === null) return new Response(null, { status: 400 });" \
    ""

# SYN-08 : un champ écrit après la pierre tombale revient ; la fiche supprimée réapparaît en partie.
temoin "syn08-modification-apres-suppression" \
    "worker/src/synchro.ts" \
    "syn08" \
    "SYN-08 : fiche" \
    "AND NOT EXISTS (SELECT 1 FROM champs WHERE fiche = ?6 AND champ = 'supprimee')" \
    ""

# Le même défaut, vu par les cas communs au Worker et au téléphone (docs/cas-fusion.json).
temoin "fusion-modification-apres-suppression" \
    "worker/src/synchro.ts" \
    "fusion" \
    "fusion : fiche" \
    "AND NOT EXISTS (SELECT 1 FROM champs WHERE fiche = ?6 AND champ = 'supprimee')" \
    ""

# SYN-15 : l'appartenance au carnet n'est plus contrôlée.
temoin "syn15-sans-controle" \
    "worker/src/synchro.ts" \
    "syn15" \
    "SYN-15 : statut" \
    "if (!siens.has(m.carnet) || fiche.carnet !== m.carnet) {" \
    "if (siens.size < 0) {"

# SYN-17 : les valeurs des champs ne sont plus validées.
temoin "syn17-sans-validation" \
    "worker/src/synchro.ts" \
    "syn17" \
    "SYN-17 : statut" \
    "if (!estObjet(champs) || !champsValides(entite, champs)) return null;" \
    "if (!estObjet(champs) || Object.keys(champs).length === 0) return null;"

# SYN-17 : une fiche se crée sans sa `creation` ; aucun téléphone ne l'afficherait (revue Codex T1-R1 du 2026-12-19).
temoin "syn17-fiche-sans-creation" \
    "worker/src/synchro.ts" \
    "syn17" \
    "SYN-17 : statut sans création" \
    "if (!connue && m.champs.creation !== true) return Response.json({ refusee: m.id }, { status: 422 });" \
    ""

# SYN-17 : l'entité de la mutation n'est plus comparée à celle de la fiche (revue Codex T2-R1 du 2026-12-19).
temoin "syn17-autre-entite" \
    "worker/src/synchro.ts" \
    "syn17" \
    "SYN-17 : statut d'une autre entité" \
    "if (fiche.entite !== m.entite) return Response.json({ refusee: m.id }, { status: 422 });" \
    ""

# SYN-18 : le code de liaison n'est plus effacé une fois échangé ; un second téléphone se lie avec.
temoin "syn18-code-reutilisable" \
    "worker/src/liaison.ts" \
    "syn18" \
    "SYN-18 : statut du refus" \
    "DELETE FROM liaisons WHERE empreinte = ?1 AND" \
    "SELECT carnet FROM liaisons WHERE empreinte = ?1 AND" \
    "
         RETURNING carnet" \
    ""

# SYN-18 : un code périmé s'échange encore.
temoin "syn18-sans-expiration" \
    "worker/src/liaison.ts" \
    "syn18" \
    "SYN-18 : statut du refus" \
    "WHERE expire_le > ? AND essais < ? LIMIT 1" \
    "WHERE ? > 0 AND essais < ? LIMIT 1" \
    "AND expire_le > ?5 AND essais < ?6" \
    "AND ?5 > 0 AND essais < ?6"

# SYN-18 : les codes faux ne sont plus comptés.
temoin "syn18-sans-limite-d-essais" \
    "worker/src/liaison.ts" \
    "syn18" \
    "SYN-18 : statut du refus" \
    "SET essais = essais + 1" \
    "SET essais = essais"

# SYN-18 : un bon code refusé parce que le téléphone est à une autre personne compte comme un code faux.
temoin "syn18-bon-code-compte-faux" \
    "worker/src/liaison.ts" \
    "syn18" \
    "SYN-18 : bon code encore valable" \
    "FROM liaisons WHERE empreinte = ?3 AND expire_le > ?1" \
    "FROM liaisons WHERE empreinte = ?3 AND 0 AND expire_le > ?1"

# SYN-16 : la longueur annoncée n'est plus exigée.
temoin "syn16-sans-longueur" \
    "worker/src/photos.ts" \
    "syn16" \
    "SYN-16 : statut" \
    'if (longueur === null) return refuser(422);
  const image = await lireAuPlus(requete.body, longueur);' \
    'const image = await lireAuPlus(requete.body, longueur ?? TAILLE_MAX);'

# SYN-16 : la taille reçue n'est plus contrôlée ; un en-tête menteur fait passer une image trop grosse.
temoin "syn16-taille-annoncee-crue" \
    "worker/src/photos.ts" \
    "syn16" \
    "SYN-16 : statut" \
    "if (lus > max) return null;" \
    ""

# SYN-16 : la signature JPEG n'est plus contrôlée ; un PNG entre dans R2.
temoin "syn16-sans-signature" \
    "worker/src/photos.ts" \
    "syn16" \
    "SYN-16 : statut" \
    " || !estJpeg(image)" \
    ""

# SYN-16 : le carnet de la fiche n'est plus contrôlé à l'envoi.
temoin "syn16-autre-carnet" \
    "worker/src/photos.ts" \
    "syn16" \
    "SYN-16 : statut d'un autre carnet" \
    "if (visee.sienne === 0) return refuser(403);" \
    ""

# SYN-16 : ni à la lecture.
temoin "syn16-lecture-autre-carnet" \
    "worker/src/photos.ts" \
    "syn16" \
    "SYN-16 : lecture d'un autre carnet" \
    "if (sienne === null) return absente();" \
    ""

# SYN-12 : l'ancienne photo reste dans R2 après son remplacement.
temoin "syn12-ancien-objet-garde" \
    "worker/src/photos.ts" \
    "syn12" \
    "SYN-12 : objets R2" \
    "SELECT ?2 UNION \${enPlace}" \
    "SELECT ?2 WHERE ?1 = ?1"

# SYN-12 : l'image d'OFF remplace une photo prise si son HLC est plus grande.
temoin "syn12-off-gagne" \
    "worker/src/photos.ts" \
    "syn12" \
    "SYN-12 : photo de la fiche" \
    "           ELSE 0 END" \
    "           ELSE excluded.hlc > champs.hlc END"

# SYN-12 : un envoi sous une clé déjà prise remplace son image.
temoin "syn12-cle-reecrite" \
    "worker/src/photos.ts" \
    "syn12" \
    "SYN-12 : image de la clé" \
    ', onlyIf: new Headers({ "If-None-Match": "*" })' \
    ""

# L'origine absente de la clé : une image d'OFF battue, en cours d'effacement, pourrait redevenir la photo de la fiche.
temoin "syn12-origine-hors-cle" \
    "worker/src/photos.ts" \
    "syn12" \
    "SYN-12 : photo de la fiche" \
    '${off ? "/off" : ""}' \
    ""

# SUP-03 : la clé de la photo se perd avec les champs de la fiche ; l'objet reste dans R2.
temoin "sup03-photo-gardee" \
    "worker/src/synchro.ts" \
    "syn12" \
    "SUP-03 : objets R2" \
    "SELECT json_extract(valeur, '\$.cle') FROM champs WHERE fiche = ?1 AND champ = 'photo'" \
    "SELECT json_extract(valeur, '\$.cle') FROM champs WHERE fiche = ?1 AND champ = 'photo' AND 0"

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
