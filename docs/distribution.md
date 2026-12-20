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
| Icône, numéros de version, build signé, script des secrets, envoi vers TestFlight | L'agent (§3) | Lot 2 de la tâche 28 |
| Créer la clé d'API et la clé d'envoi Android, les donner au script | Toi (§4) | Quand le script est prêt, pas avant |
| Approuver l'envoi, installer l'app sur les téléphones | Toi (§4) | Au premier build |

Tu n'as ni certificat, ni profil, ni Mac à prévoir, si l'essai de signature par Apple réussit (§3).

## Valeurs à saisir

Les deux identifiants sont ceux de ta réponse du 2026-12-19, « Garder les deux actuels (Recommandé) ». Ils sont déjà dans le code. **Recopie-les exactement.**

| Champ | Apple | Google |
|---|---|---|
| Identifiant | `app.veganbrain.ios` (Bundle ID, iosApp/project.yml:59) | `app.veganbrain` (Package name, androidApp/build.gradle.kts:17) |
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

Au lot 2 de la tâche 28, que tu lances depuis la page de pilotage. Rien de cette liste n'est encore écrit.

1. **Icône des deux apps.** Il n'y en a aucune aujourd'hui, ni dans iosApp/, ni dans androidApp/. Il t'en proposera. Non vérifié : qu'Apple refuse un build sans icône.
2. **Numéros de version** qui augmentent à chaque envoi : `versionCode` sur Android, numéro de build sur iOS.
3. **Build Android signé**, au format App Bundle (`.aab`).
4. **Script des secrets** : scripts/installer-secrets.sh demandera les valeurs du §4 et les rangera. L'agent ne les voit pas.
5. **Envoi vers TestFlight** depuis GitHub Actions, signé par un certificat que garde Apple (ta réponse du 2026-12-19, « Clé d'API et certificat géré par Apple (Recommandé) »). Non vérifié : que cette signature marche en ligne de commande. Le premier envoi le dira ; s'il échoue, il faudra un certificat et un profil.
6. **Chiffrement** : Apple interroge sur celui de l'app à l'envoi (https://developer.apple.com/help/app-store-connect/manage-app-information/overview-of-export-compliance/). L'agent prépare une réponse sourcée ; la déclaration t'engage, tu la valides.

Deux points attendent ta réponse dans la page de pilotage : qui écrit le workflow d'envoi vers TestFlight, et par où passe le build Android.

## 4. Toi, quand le script est prêt

**Apple**
1. Crée la clé : « Users and Access », « Integrations », « Team Keys », « Generate API Key ». Rôle prévu : Admin, qui gère les certificats gardés par Apple (https://developer.apple.com/help/account/access/roles/). Une clé d'équipe donne accès à toutes tes apps.
2. Télécharge le fichier `.p8` hors du dépôt et garde-le en lieu sûr. En cas de fuite ou de perte, révoque la clé au même endroit et crée-en une autre.
3. Crée l'environnement GitHub du dépôt, avec toi comme relecteur obligatoire et main pour seule branche : « Settings », « Environments » (https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments). Ne coche pas « Prevent self-review » : tu ne pourrais plus approuver tes propres lancements. Le nom de l'environnement te sera donné avec le script.
4. Lance le script, puis l'envoi, et approuve-le.
5. Quand Apple a traité le build : app VeganBrain, onglet « TestFlight », « + » à côté d'« Internal Testing », crée un groupe, ajoute-toi et ajoute le build (https://developer.apple.com/help/app-store-connect/test-a-beta-version/add-internal-testers/).
6. Sur l'iPhone, installe TestFlight et accepte l'invitation reçue par e-mail. Un build se teste pendant 90 jours.

**Google**
1. Crée la clé d'envoi, avec la commande ou le script qui te sera donné. Google garde la vraie clé de signature ; si tu perds la clé d'envoi, il peut la remplacer (https://support.google.com/googleplay/android-developer/answer/9842756).
2. Envoie le `.aab` : « Internal testing », « Create new release » (https://support.google.com/googleplay/android-developer/answer/9859348), ou par GitHub, selon ta réponse.
3. Copie le lien de l'onglet « Testers », ouvre-le sur le téléphone et installe l'app. Après la première publication, le lien peut mettre plusieurs heures à marcher.

## L'autre personne

Pas nécessaire pour finir la tranche 1. Quand tu voudras l'ajouter :
- Apple : « Users and Access », « + », un rôle qui permet d'être testeur interne (Marketing suffit), limité à VeganBrain. L'invitation expire au bout de 3 jours (https://developer.apple.com/help/app-store-connect/manage-your-team/add-and-edit-users/). Ajoute-la ensuite au groupe TestFlight.
- Google : son adresse de compte Google dans la liste de testeurs.
