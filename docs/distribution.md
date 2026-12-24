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
| Choisir l'icône, valider la réponse sur le chiffrement | Toi | Répondu le 2026-12-20, posé dans les deux apps le 2026-12-24 |
| Mettre le serveur en ligne, construire et déposer l'app Android, relier le téléphone | Toi (§4) | Une fois ce lot fusionné |
| Créer l'environnement GitHub, écrire le rangement et l'envoi vers TestFlight | Claude, dans une session où tu étais présent (§5) | Fait le 2026-12-20 |
| Créer la clé d'API, lancer le rangement puis l'envoi vers TestFlight | Toi (§5) | Une fois l'envoi fusionné |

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

Fait ensuite (ce qui reste à faire est en §4 et §5) :
1. **Icône des deux apps** : posée le 2026-12-24 d'après ta réponse du 2026-12-20, ébauche validée par toi le 2026-12-24. Dessin source : `docs/design/icone.svg`. iOS : `iosApp/VeganBrain/Assets.xcassets`, une image de 1024 px sans transparence. Android : icône adaptative, `androidApp/src/main/res/mipmap-anydpi/ic_launcher.xml`. Pour la fiche Google Play, il faut une image de 512 px de côté, rendue depuis le même dessin.
2. **Chiffrement** : Apple interroge sur celui de l'app à l'envoi (https://developer.apple.com/help/app-store-connect/manage-app-information/overview-of-export-compliance/). Ta réponse du 2026-12-20 : déclarer l'exemption dans l'app. `ITSAppUsesNonExemptEncryption` vaut donc NO dans `iosApp/Info.plist`, et le job macOS le relit dans l'app construite.
3. **Envoi vers TestFlight** (§5) : écrit le 2026-12-20 dans une session Claude où tu étais présent, ta réponse du même jour.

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
3. L'environnement GitHub `testflight` existe : créé le 2026-12-20 par Claude, à ta demande, avec toi comme relecteur obligatoire et main pour seule branche (« Settings », « Environments », https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments). « Prevent self-review » reste décoché : sans quoi tu ne pourrais plus approuver tes propres lancements.
4. Le rangement et l'envoi sont écrits (session Claude du 2026-12-20, ta demande) :
   - `scripts/installer-secrets.sh` range chez GitHub, dans l'environnement `testflight`, le contenu du `.p8`, ses deux identifiants, l'identifiant d'équipe et l'adresse du serveur. Il lit le `.p8` là où tu l'as mis, et refuse un fichier placé dans un dépôt Git. Il faut GitHub CLI connecté (`gh auth login`).
   - `.github/workflows/testflight.yml`, « Envoi TestFlight » : lancé à la main, sur main seulement, avec cet environnement. Il archive l'app sans la signer, puis la fait signer par Apple et l'envoie (`scripts/ci/envoyer-testflight.sh`). Le numéro de build vaut « numéro du lancement.essai », par exemple `7.1` : il augmente à chaque lancement et à chaque relance.
5. Lance `bash scripts/installer-secrets.sh` (réponds « non » aux étapes déjà faites), puis, sur GitHub : « Actions », « Envoi TestFlight », « Run workflow » sur main. Approuve le lancement quand GitHub le demande. Le workflow n'existe dans « Actions » qu'une fois fusionné dans main. La signature par un certificat gardé par Apple marche en ligne de commande : premier envoi du 2026-12-24 (run 51578658855), refusé ensuite par App Store Connect faute d'icône et d'orientations, corrigées depuis. Si ce premier envoi échoue, le journal du workflow dit à quelle étape : il faudra peut-être un certificat et un profil.
6. Quand Apple a traité le build : app VeganBrain, onglet « TestFlight », « + » à côté d'« Internal Testing », crée un groupe, ajoute-toi et ajoute le build (https://developer.apple.com/help/app-store-connect/test-a-beta-version/add-internal-testers/).
7. Sur l'iPhone, installe TestFlight et accepte l'invitation reçue par e-mail. Un build se teste pendant 90 jours. Relie ensuite l'iPhone comme au §4, D.

## L'autre personne

Pas nécessaire pour finir la tranche 1. Quand tu voudras l'ajouter :
- Apple : « Users and Access », « + », un rôle qui permet d'être testeur interne (Marketing suffit), limité à VeganBrain. L'invitation expire au bout de 3 jours (https://developer.apple.com/help/app-store-connect/manage-your-team/add-and-edit-users/). Ajoute-la ensuite au groupe TestFlight.
- Google : son adresse de compte Google dans la liste de testeurs.
