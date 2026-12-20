# Distribution : définir les deux apps chez Apple et Google

Écrit le 2026-12-20, à ta demande, pour la tâche 28 (docs/suivi.md). Pages officielles lues le même jour, liées à chaque étape. Les noms de menus viennent de ces pages, en anglais : je n'ai pas accès à tes comptes, et l'affichage français peut différer.

But : installer VeganBrain sur iPhone par TestFlight et sur Android par le test interne Google Play. Rien n'est publié dans les boutiques.

**Ce fichier est public.** N'y écris ni adresse e-mail, ni identifiant d'équipe, ni identifiant de clé.

## Prérequis : les deux comptes développeur

Tu les as déjà (ta demande du 2026-12-20) : rien à créer ici. Tarifs et conditions : docs/cadrage.md, « Comptes développeur ». Avant de commencer, vérifie que chacun est actif :
- Apple : l'adhésion à l'Apple Developer Program est payée et confirmée. Sans confirmation 24 heures après l'achat, Apple demande de le contacter (https://developer.apple.com/help/account/membership/program-enrollment/).
- Google : les frais sont payés et ton identité vérifiée, si la Play Console te le demande (https://support.google.com/googleplay/android-developer/answer/6112435). Un nouveau compte personnel doit aussi prouver l'accès à un téléphone Android, avec l'app mobile Play Console, avant de mettre une app à disposition sur Google Play (https://support.google.com/googleplay/android-developer/answer/14316361). Non vérifié : que le test interne l'exige. Fais-le si la console l'affiche.

## Qui fait quoi

| Étape | Qui | Quand |
|---|---|---|
| Enregistrer l'identifiant iOS et créer la fiche de l'app chez Apple | Toi (§1) | Maintenant |
| Demander l'accès à l'API d'App Store Connect | Toi (§1) | Maintenant : Apple examine la demande |
| Créer l'app et la liste de testeurs chez Google | Toi (§2) | Maintenant |
| Scripts du serveur, des secrets et du build Android | L'agent (§3) | Écrits le 2026-12-20 |
| Choisir l'icône, valider la réponse sur le chiffrement | Toi | Questions posées dans la page de pilotage |
| Mettre le serveur en ligne, construire et déposer l'app Android, relier le téléphone | Toi (§4) | Une fois ce lot fusionné |
| Créer la clé d'API, écrire et lancer l'envoi vers TestFlight | Toi, avec Claude, dans une session où tu es présent (§5) | Ensuite |

Tu n'as ni certificat, ni profil, ni Mac à prévoir, si l'essai de signature par Apple réussit (§5).

## Valeurs à saisir

Les deux identifiants sont ceux de ta réponse du 2026-12-19, « Garder les deux actuels (Recommandé) ». Ils sont déjà dans le code. **Recopie-les exactement.**

| Champ | Apple | Google |
|---|---|---|
| Identifiant | `app.veganbrain.ios` (Bundle ID, iosApp/project.yml:64) | `app.veganbrain` (Package name, androidApp/build.gradle.kts:24) |
| Nom | VeganBrain | VeganBrain |
| Langue | French | French |
| SKU | `veganbrain-ios` (proposé ; référence interne, jamais affichée) | sans objet |

Ce qui ne se corrige pas après coup :
- Apple : le Bundle ID ne change plus après l'envoi d'un build, le SKU dès la création de la fiche (https://developer.apple.com/help/app-store-connect/reference/app-information/app-information/).
- Google : « Package names for app files are unique and permanent […] Package names can't be deleted or re-used. » (https://support.google.com/googleplay/android-developer/answer/9859152)

Si l'un des identifiants ou le nom est refusé parce qu'il est déjà pris, arrête-toi là et écris-le dans la page de pilotage : un autre identifiant se change d'abord dans le code.

## 1. Apple, maintenant

**A. Enregistrer l'identifiant** (https://developer.apple.com/help/account/identifiers/register-an-app-id/)
1. Ouvre https://developer.apple.com/account, puis « Certificates, Identifiers & Profiles ».
2. « Identifiers », bouton « + », « App IDs », « Continue ».
3. Garde le type « App », « Continue ».
4. Description : `VeganBrain`. Choisis « Explicit App ID » et saisis `app.veganbrain.ios`.
5. Ne coche aucune capacité : la tranche 1 n'en utilise pas, et elles s'ajoutent plus tard.
6. « Continue », relis, « Register ».

**B. Créer la fiche de l'app** (https://developer.apple.com/help/app-store-connect/create-an-app-record/add-a-new-app/)
1. Ouvre https://appstoreconnect.apple.com. Si un contrat attend ta signature dans « Business », accepte-le : sans lui, la création est bloquée. Le contrat des apps payantes ne sert pas ici.
2. « Apps », bouton « + », « New App ».
3. Coche iOS, saisis le nom, la langue, le Bundle ID et le SKU du tableau.
4. User Access : « Full Access », puis « Create ».

La fiche affiche « Prepare for Submission ». C'est normal : ne remplis ni captures, ni description, ni prix, et ne soumets rien.

**C. Demander l'accès à l'API** (https://developer.apple.com/help/app-store-connect/get-started/app-store-connect-api/)
1. « Users and Access », « Integrations », « Request Access ».
2. Accepte les conditions, « Submit ». Apple examine chaque demande et n'annonce pas de délai.

**Ne crée pas encore la clé.** Autant qu'elle n'existe qu'au moment où le script peut la ranger.

## 2. Google, maintenant

**A. Créer l'app** (https://support.google.com/googleplay/android-developer/answer/9859152)
1. Ouvre https://play.google.com/console, « Create app ».
2. Saisis le nom, le Package name et la langue du tableau.
3. Choisis « App » et « Free ».
4. Donne une adresse de contact. Elle est destinée aux utilisateurs de Google Play : évite ton adresse personnelle si tu en as une autre.
5. Accepte les déclarations et les conditions de Play App Signing, « Create app ».

Laisse de côté la liste de tâches du tableau de bord : « You can start an internal test before completing app setup. » (https://support.google.com/googleplay/android-developer/answer/9845334)

**B. Préparer les testeurs** (même page)
1. « Test and release », « Testing », « Internal testing », onglet « Testers ».
2. « Create email list » : mets-y l'adresse du compte Google de ton téléphone Android.
3. Coche la liste. Si un contact pour les retours est demandé, donne la même adresse qu'en A.4. « Save changes ».

Le lien d'installation ne servira qu'après le premier envoi.

## 3. Ce que fait l'agent

Écrit le 2026-12-20 (tâche 28, lot 2) :
- `scripts/serveur.sh` : met le serveur en ligne, crée le carnet, relie et révoque un téléphone.
- `scripts/installer-secrets.sh` : range l'adresse du serveur et crée la clé d'envoi Android. Ses valeurs restent sur ton PC, et l'agent ne les voit pas.
- `scripts/construire-android.sh` : construit l'App Bundle signé (`.aab`). Le numéro de version vient de l'heure du lancement : il augmente à chaque build, même si tu reconstruis le même commit, car Google refuse un numéro déjà envoyé (https://developer.android.com/studio/publish/versioning). Les numéros déjà pris sont gardés dans `~/.veganbrain/versions-android` : si l'horloge du PC recule, le script continue après le plus grand. Il ne connaît que les builds faits sur ce PC. Le script affiche aussi le commit construit.

Reste à faire :
1. **Icône des deux apps**, selon ta réponse. Il n'y en a aucune aujourd'hui. Non vérifié : qu'Apple refuse un build sans icône.
2. **Chiffrement** : Apple interroge sur celui de l'app à l'envoi (https://developer.apple.com/help/app-store-connect/manage-app-information/overview-of-export-compliance/). La réponse proposée est dans la page de pilotage ; la déclaration t'engage, tu la valides.
3. **Envoi vers TestFlight** (§5), que l'agent n'écrit pas seul : ta réponse du 2026-12-20, « Dans une session Claude où tu es présent (Recommandé) ».

## 4. Toi : serveur et Android

Dans Git Bash, à la racine du dépôt, sur main à jour.

**A. Mettre le serveur en ligne**
1. `wrangler login`.
2. `bash scripts/serveur.sh publier`. Relis ce que wrangler annonce avant de confirmer les migrations. Il affiche à la fin l'adresse du serveur, en `https://`.

**B. Ranger l'adresse et créer la clé d'envoi**
1. `bash scripts/installer-secrets.sh`. Donne l'adresse du serveur, sans « / » final, et accepte la création de la clé. L'adresse de contact Open Food Facts ne sert qu'à la tranche 2.
2. Copie `~/.veganbrain/envoi.p12` et son mot de passe (`veganbrain.cleEnvoiSecret` dans `~/.gradle/gradle.properties`) en lieu sûr. Si tu perds l'un des deux, supprime le fichier, relance le script et demande à Google de remplacer la clé : il garde lui-même la vraie clé de signature (https://support.google.com/googleplay/android-developer/answer/9842756).

**C. Construire et déposer l'app Android**
1. `bash scripts/construire-android.sh`.
2. Play Console : « Internal testing », « Create new release », dépose le `.aab` (https://support.google.com/googleplay/android-developer/answer/9859348).
3. Copie le lien de l'onglet « Testers », ouvre-le sur le téléphone et installe l'app. Après la première publication, le lien peut mettre plusieurs heures à marcher.

**D. Relier le téléphone**
1. `bash scripts/serveur.sh lier <surnom>` : un code s'affiche, valable 10 minutes. Le surnom désigne la personne, pas le téléphone.
2. Dans l'app, touche « Relier ce téléphone » et tape le code.
3. `bash scripts/serveur.sh appareils` montre les téléphones reliés, `bash scripts/serveur.sh revoquer <id>` en retire un.

## 5. Toi, avec Claude : TestFlight

1. Crée la clé : « Users and Access », « Integrations », « Team Keys », « Generate API Key ». Rôle prévu : Admin, qui gère les certificats gardés par Apple (https://developer.apple.com/help/account/access/roles/). Une clé d'équipe donne accès à toutes tes apps.
2. Télécharge le fichier `.p8` hors du dépôt et garde-le en lieu sûr. En cas de fuite ou de perte, révoque la clé au même endroit et crée-en une autre.
3. Crée l'environnement GitHub du dépôt, avec toi comme relecteur obligatoire et main pour seule branche : « Settings », « Environments » (https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments). Nom proposé : `testflight`. Ne coche pas « Prevent self-review » : tu ne pourrais plus approuver tes propres lancements.
4. Ouvre une session Claude dans le dépôt et demande-lui deux choses :
   - dans `scripts/installer-secrets.sh`, le rangement chez GitHub de la clé `.p8`, de ses deux identifiants, de l'identifiant d'équipe et de l'adresse du serveur ;
   - le workflow d'envoi : lancé à la main, sur main seulement, avec cet environnement. Il passe l'adresse à Gradle (`-Pveganbrain.serveur=…`), et à Xcode un numéro de build qui augmente (`CURRENT_PROJECT_VERSION`, 1 aujourd'hui dans iosApp/project.yml). L'app s'en sert aussi pour reprendre une synchro arrêtée par une de ses erreurs (ERR-03) : un build Release qui garde le numéro 1 est refusé, mais c'est au workflow de donner un numéro plus grand à chaque envoi.
5. Lance le script, puis l'envoi, et approuve-le. Non vérifié : que la signature par un certificat gardé par Apple marche en ligne de commande. Si ce premier envoi échoue, il faudra un certificat et un profil.
6. Quand Apple a traité le build : app VeganBrain, onglet « TestFlight », « + » à côté d'« Internal Testing », crée un groupe, ajoute-toi et ajoute le build (https://developer.apple.com/help/app-store-connect/test-a-beta-version/add-internal-testers/).
7. Sur l'iPhone, installe TestFlight et accepte l'invitation reçue par e-mail. Un build se teste pendant 90 jours. Relie ensuite l'iPhone comme au §4, D.

## L'autre personne

Pas nécessaire pour finir la tranche 1. Quand tu voudras l'ajouter :
- Apple : « Users and Access », « + », un rôle qui permet d'être testeur interne (Marketing suffit), limité à VeganBrain. L'invitation expire au bout de 3 jours (https://developer.apple.com/help/app-store-connect/manage-your-team/add-and-edit-users/). Ajoute-la ensuite au groupe TestFlight.
- Google : son adresse de compte Google dans la liste de testeurs.
