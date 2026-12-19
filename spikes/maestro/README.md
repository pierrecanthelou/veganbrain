# Spike Maestro, volets Android (tâche 10) et iOS (tâche 14)

But : vérifier, sur ce poste Windows et un émulateur Android, ce que Maestro sait piloter parmi les points à risque des lignes E de `docs/criteres.md` (`docs/cadrage.md:398`). Le volet iOS (tâche 14) tourne dans le job macOS de la CI, faute de Mac : voir « Volet iOS » en fin de fichier. Dans les sections du volet Android, ce qui est dit d'iOS vient de la documentation, sans essai.

Essais du 2026-11-27. Les chemins personnels sont retirés des sorties collées.

## Environnement

| Élément | Valeur |
|---|---|
| Poste | Windows 11, sans WSL |
| Maestro CLI | 2.12.1, zip de https://github.com/mobile-dev-inc/maestro/releases/tag/cli-2.12.1, extrait dans `%LOCALAPPDATA%\maestro` |
| Empreinte du zip | sha256 `54dbb0716425626604973cbb374c585ca30272375d9ce15177a1152765ddd9d7`, égale à celle de `checksums_sha256.txt` de la même release |
| Java | OpenJDK 17.0.18 (Maestro demande Java 17 ou plus, https://docs.maestro.dev/maestro-cli/how-to-install-maestro-cli) |
| Émulateur | 36.4.9.0, AVD « Medium Phone », image `android-36.1` `google_apis_playstore` x86_64, Android 16, langue anglaise |
| Caméras de l'AVD | `hw.camera.back=virtualscene`, `hw.camera.front=emulated` |

Pourquoi 2.12.1 : c'est la dernière version publiée avant le jour de l'essai. La 2.13.0 est sortie le 2026-11-27 à 09:23 UTC, le matin même ; elle n'a pas été essayée. La CI (tâche 11) épingle la 2.12.1 avec l'empreinte ci-dessus.

### Installation sans WSL

La documentation donne une installation Windows native : télécharger `maestro.zip` depuis les releases GitHub, l'extraire, ajouter `bin` au `PATH` (https://docs.maestro.dev/maestro-cli/how-to-install-maestro-cli, section « Windows »). WSL n'est qu'une autre option. L'installation native marche ici ; le `PATH` n'a pas été modifié, `maestro.bat` est appelé par son chemin.

Variables posées à chaque lancement (https://docs.maestro.dev/maestro-cli/environment-variables) :

```sh
MAESTRO_CLI_NO_ANALYTICS=true                  # pas de statistiques d'usage
MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED=true
MAESTRO_DISABLE_UPDATE_CHECK=true
MAESTRO_OPTS="-Dstdout.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8"
```

Sous la console Windows, les accents de la sortie s'affichent en « � » tant que la page de code n'est pas UTF-8. Lancer `chcp 65001` avant `maestro.bat`, avec `MAESTRO_OPTS` ci-dessus, les rétablit (`maestro.bat` passe `MAESTRO_OPTS` à la JVM). Les sélecteurs accentués marchent dans les deux cas : seul l'affichage est en cause.

## Ce qui a été construit

- `androidApp/.../MainActivity.kt` : `Modifier.semantics { testTagsAsResourceId = true }` sur la racine (point 1).
- `flows/onglets.yaml` : flux technique du squelette (LIS-08), celui que la CI reprendra.
- `flows/mode-avion-on.yaml`, `flows/mode-avion-off.yaml`, `flows/paysage.yaml`.
- `banc/` : app Android jetable (`app.veganbrain.banc`, Java, sans dépendance), qui demande l'autorisation de notifier, poste une notification qui rouvre l'app, demande la caméra et affiche son aperçu. Chaque résultat s'affiche en texte, pour que Maestro le lise. Installation : `./gradlew -p spikes/maestro/banc installDebug`.
- `flows/banc/*.yaml` : un flux par point, sur le banc.

Lancement d'un flux : `maestro test -e APP_ID=app.veganbrain spikes/maestro/flows/onglets.yaml`. Depuis la tâche 14, les flux de l'app (`onglets`, `paysage`, `mode-avion-on`, `mode-avion-off`) lisent leur `appId` dans `APP_ID`, pour servir aux deux plateformes : `app.veganbrain` sous Android, `app.veganbrain.ios` sous iOS. Les sorties collées plus bas datent d'avant ce changement.

## Résultats

| # | Point | Résultat |
|---|---|---|
| 1 | Lecture du `testTag` | **Oui**, par `id:`, à condition de poser `testTagsAsResourceId = true` |
| 2 | Mode avion | **Oui** sur Android (`setAirplaneMode`), coupure réelle vérifiée. Pas d'équivalent sur simulateur iOS (doc) |
| 3 | Boîtes d'autorisation | **Oui**, boîtes visibles et pilotables par identifiant. **Mais** la clé `all` et le défaut de `launchApp` sont sans effet : chaque autorisation doit être nommée |
| 4 | Caméra accordée d'avance | **Oui** : `launchApp` avec `permissions: { camera: allow }` (ou `adb shell pm grant`) |
| 5 | Caméra en émulateur | **Oui** pour l'écran caméra : aperçu de la scène virtuelle, images reçues. Prise de photo et lecture d'un code-barres non essayées |
| 6 | Notification touchée | **Oui** : volet ouvert par glissement, notification touchée, app rouverte avec son extra |
| 7 | Paysage | **Oui** : `setOrientation`, app pilotable en paysage (téléphone ; pas d'AVD tablette) |

### 1. Lecture du `testTag`

La doc des sélecteurs dit, pour Compose : « Use `Modifier.semantics { testTagsAsResourceId = true }` to ensure your test tags are discoverable as IDs » (https://docs.maestro.dev/reference/selectors/core-selectors). Le sélecteur `id:` lit alors le `testTag`.

Sans la propriété, `flows/onglets.yaml` échoue, et la hiérarchie capturée par `maestro hierarchy` ne contient aucun `onglets.produits` (0 occurrence) :

```
> Flow onglets
Launch app "app.veganbrain" with clear state... COMPLETED
Assert that id: onglets.produits, selected is visible... FAILED
Assertion is false: id: onglets.produits, selected is visible
```

Avec la propriété posée dans `MainActivity.kt` :

```
> Flow onglets
Launch app "app.veganbrain" with clear state... COMPLETED
Assert that id: onglets.produits, selected is visible... COMPLETED
Tap on id: onglets.recettes... COMPLETED
Assert that id: onglets.recettes, selected is visible... COMPLETED
Assert that id: onglets.produits, not selected is visible... COMPLETED
```

Le sélecteur d'état `selected` lit l'onglet courant. Sur iOS, `id` vise l'`accessibilityIdentifier` (même page de doc) : à vérifier à la tâche 14.

### 2. Mode avion

`setAirplaneMode: enabled|disabled` (https://docs.maestro.dev/reference/commands-available/setairplanemode). La coupure se vérifie par adb, hors Maestro :

```sh
maestro test -e APP_ID=app.veganbrain spikes/maestro/flows/mode-avion-on.yaml
adb shell settings get global airplane_mode_on
adb shell dumpsys connectivity | grep -m1 "Active default network"
adb shell "nc -z -w 5 world.openfoodfacts.org 443 && echo joignable || echo injoignable"
```

```
Launch app "app.veganbrain"... COMPLETED
Enable airplane mode... COMPLETED
Assert that id: onglets.produits is visible... COMPLETED
-- sonde
airplane_mode_on=1
Active default network: none
nc: world.openfoodfacts.org:443: No address associated with hostname
injoignable
```

Puis `flows/mode-avion-off.yaml` :

```
Disable airplane mode... COMPLETED
-- sonde
airplane_mode_on=0
Active default network: 107
joignable
```

Le `ping` ne sert pas de sonde : l'ICMP échoue sur l'émulateur même avec le réseau.

iOS : « This command is supported on Android only. iOS simulators do not have an airplane mode. On web or iOS, the command will pass but has no effect. » (même page). Un flux iOS hors réseau ne peut donc pas s'appuyer sur cette commande ; il passera la commande sans erreur et sans couper le réseau.

### 3. Boîtes d'autorisation

#### La clé `all` et le défaut ne font rien

La doc dit : « By default, Maestro grants all permissions » (https://docs.maestro.dev/maestro-flows/flow-control-and-logic/permissions) et, pour `launchApp`, « By default, all permissions are allowed » (https://docs.maestro.dev/reference/commands-available/launchapp). Elle ajoute pour Android : « the permission is granted silently without a prompt ».

Observé ici, autre chose. L'état réel est lu après chaque flux par :

```sh
adb shell dumpsys package app.veganbrain.banc | grep -E "(POST_NOTIFICATIONS|CAMERA): granted"
```

| Flux (après `pm clear`) | POST_NOTIFICATIONS | CAMERA |
|---|---|---|
| `launchApp` avec `clearState: true`, sans `permissions` | false | false |
| `launchApp` sans `clearState` ni `permissions` | false | false |
| `launchApp` avec `clearState: true` et `permissions: { all: allow }` | false | false |
| `clearState` puis `launchApp` | false | false |
| `launchApp`, puis `setPermissions: { permissions: { notifications: allow, camera: allow } }` | **true** | **true** |
| `launchApp` avec `clearState: true` et `permissions: { camera: allow, notifications: allow }` | **true** | **true** |

Et dans l'autre sens, en partant des deux autorisations accordées :

| Flux | POST_NOTIFICATIONS | CAMERA |
|---|---|---|
| `launchApp` avec `permissions: { all: deny }` | true | true |
| `setPermissions` avec `all: deny` | true | true |
| `setPermissions` avec `all: unset` | true | true |
| `setPermissions` avec `camera: deny`, `notifications: deny` | **false** | **false** |

Sortie type, ici le dernier cas :

```
Launch app "app.veganbrain.banc"... COMPLETED
Set permissions... COMPLETED
Assert that "(?i)demander notifications" is visible... COMPLETED
        android.permission.POST_NOTIFICATIONS: granted=false, flags=[ USER_SENSITIVE_WHEN_GRANTED|USER_SENSITIVE_WHEN_DENIED]
        android.permission.CAMERA: granted=false, flags=[ USER_SENSITIVE_WHEN_GRANTED|USER_SENSITIVE_WHEN_DENIED]
```

Le journal `maestro.log` (option `--debug-output`) ne trace pas l'accord des autorisations, qu'elles soient nommées ou non : il note seulement le paramètre lu, ici `permissions={all=allow}` dans la `LaunchAppCommand`. Il ne dit donc pas où `all` se perd. Aucune issue trouvée sur ce point : recherche `gh search issues --repo mobile-dev-inc/maestro` avec « permissions all », « android permissions not granted launchApp », « android 16 permissions », « setPermissions all android », et une recherche web ; la seule issue proche (#3417) concerne un iPhone réel.

**Règle pour les flux de l'app** : nommer chaque autorisation dans `launchApp` (`notifications`, `camera`, …), avec `allow`, `deny` ou `unset`, et ne jamais compter sur le défaut ni sur `all`.

#### Boîte de notification (RAP-04, RAP-12)

`flows/banc/notif-demande.yaml` : autorisation `unset` au lancement, première demande → boîte système, « Allow » → accordée ; seconde demande → pas de boîte.

```
Launch app "app.veganbrain.banc" with clear state... COMPLETED
Tap on "Demander notifications"... COMPLETED
Assert that id: com.android.permissioncontroller:id/permission_allow_button is visible... COMPLETED
Take screenshot boite-notifications... COMPLETED
Tap on id: com.android.permissioncontroller:id/permission_allow_button... COMPLETED
Assert that "Notifications accordées" is visible... COMPLETED
Tap on "Demander notifications"... COMPLETED
Assert that id: com.android.permissioncontroller:id/permission_allow_button is not visible... COMPLETED
Assert that "Notifications accordées" is visible... COMPLETED
```

`flows/banc/notif-refus.yaml` : « Don't allow » dans la boîte, puis tentative de notification.

```
Launch app "app.veganbrain.banc" with clear state... COMPLETED
Tap on "Demander notifications"... COMPLETED
Tap on id: com.android.permissioncontroller:id/permission_deny_button... COMPLETED
Assert that "Notifications refusées" is visible... COMPLETED
Tap on "Poster notification"... COMPLETED
Assert that "Notifications non accordées" is visible... COMPLETED
```

#### Boîte caméra (SCN-12)

Boutons relevés par `adb shell uiautomator dump` pendant la boîte :

```
text="Allow Banc Maestro to take pictures and record video?" resource-id="com.android.permissioncontroller:id/permission_message"
text="While using the app" resource-id="com.android.permissioncontroller:id/permission_allow_foreground_only_button"
text="Only this time" resource-id="com.android.permissioncontroller:id/permission_allow_one_time_button"
text="Don’t allow" resource-id="com.android.permissioncontroller:id/permission_deny_button"
```

`flows/banc/camera-refus.yaml` :

```
Launch app "app.veganbrain.banc" with clear state... COMPLETED
Tap on "Ouvrir caméra"... COMPLETED
Tap on id: com.android.permissioncontroller:id/permission_deny_button... COMPLETED
Assert that "Caméra refusée" is visible... COMPLETED
```

Les flux visent les boutons par identifiant, pas par texte : le texte dépend de la langue de l'appareil. Ces identifiants viennent du `permissioncontroller` de cette image système (`google_apis_playstore`, Android 16) ; l'image de la CI doit être du même type, sinon les flux sont à revérifier.

iOS, d'après la doc et sans essai : la boîte de notification n'est pas accordée en silence ; Maestro touche « Allow » de lui-même (page permissions, « Push notifications on iOS »). RAP-04 (« la boîte s'ouvre ») ne s'y observerait donc pas tel quel, et RAP-12 passerait par `notifications: deny` au lancement. À vérifier à la tâche 14.

### 4. Caméra accordée d'avance

Deux moyens vérifiés : `launchApp` avec `permissions: { camera: allow }` (tableau du point 3), et `adb shell pm grant app.veganbrain.banc android.permission.CAMERA` (`Success`, puis `CAMERA: granted=true`). Le premier reste dans le flux, sans appel adb : c'est lui que reprennent les flux qui ouvrent le scan. La doc le donne aussi pour iOS ; non essayé (tâche 14).

### 5. Caméra en émulateur

`flows/banc/camera-accordee.yaml` : caméra accordée d'avance, pas de boîte, aperçu Camera2 de la caméra arrière.

```
Launch app "app.veganbrain.banc" with clear state... COMPLETED
Tap on "Ouvrir caméra"... COMPLETED
Assert that id: com.android.permissioncontroller:id/permission_deny_button is not visible... COMPLETED
Assert that "Aperçu caméra actif" is visible... COMPLETED
Assert that "Images reçues : [0-9]+" is visible... COMPLETED
Take screenshot camera-virtualscene... COMPLETED
```

La capture montre la scène virtuelle de l'émulateur (une pièce, un écran en damier) et « Images reçues : 60 ».

Non essayé :
- la **prise** d'une photo (FPR-09 : « Changer la photo » puis photo prise) : seul l'aperçu l'a été ;
- la lecture d'un code-barres par la caméra : SCN-02 reste manuel (`docs/criteres.md:32`), les flux de scan passent par la saisie (SCN-16) ;
- la voie « Choisir » une photo : la doc a une commande `addMedia` et une recette « choose images from the gallery », non lues.

### 6. Notification touchée

`flows/banc/notif-touchee.yaml` : la notification est postée par le banc (canal à importance haute, `PendingIntent` qui rouvre l'activité avec un extra), l'app passe en arrière-plan, le volet est ouvert par un glissement depuis le haut.

```
Launch app "app.veganbrain.banc" with clear state... COMPLETED
Tap on "Poster notification"... COMPLETED
Assert that "Notification postée" is visible... COMPLETED
Press Home key... COMPLETED
Swipe from (50%, 1%) to (50%, 70%) in 400 ms... COMPLETED
Tap on "Rappel du banc"... COMPLETED
Assert that "Ouvert depuis la notification" is visible... COMPLETED
```

La notification de RAP-07 sera programmée (rappel) ; le spike la poste tout de suite. Le déclenchement à l'heure se teste ailleurs (U sur la planification).

### 7. Paysage

`flows/paysage.yaml` sur l'app :

```
Launch app "app.veganbrain" with clear state... COMPLETED
Set orientation LANDSCAPE_LEFT... COMPLETED
Tap on id: onglets.recettes... COMPLETED
Assert that id: onglets.recettes, selected is visible... COMPLETED
Take screenshot paysage... COMPLETED
Set orientation PORTRAIT... COMPLETED
```

A11-09 parle de tablette ; l'essai est sur un téléphone, faute d'AVD tablette. La commande est la même.

## Stabilité

`onglets` et les cinq flux du banc ont été rejoués trois fois de suite, code de sortie de `maestro test` noté à chaque passage. Les flux du mode avion et du paysage n'ont tourné qu'une à deux fois, le mode avion avec la sonde adb à chaque fois.

```
onglets essai 1 : code 0
onglets essai 2 : code 0
onglets essai 3 : code 0
banc/notif-demande essai 1 : code 0
banc/notif-demande essai 2 : code 0
banc/notif-demande essai 3 : code 0
banc/notif-refus essai 1 : code 0
banc/notif-refus essai 2 : code 0
banc/notif-refus essai 3 : code 0
banc/notif-touchee essai 1 : code 0
banc/notif-touchee essai 2 : code 0
banc/notif-touchee essai 3 : code 0
banc/camera-accordee essai 1 : code 0
banc/camera-accordee essai 2 : code 0
banc/camera-accordee essai 3 : code 0
banc/camera-refus essai 1 : code 0
banc/camera-refus essai 2 : code 0
banc/camera-refus essai 3 : code 0
```

Avant ces répétitions, un échec isolé a été vu une fois, au premier essai d'un flux du banc avec `clearState: true` : le logcat montre « Destroy timeout of remove-task » puis « Killing …:app.veganbrain.banc … remove task » 12 ms plus tard, juste après le relancement. Android a tué le processus neuf en retirant l'ancienne tâche, et l'app précédente est revenue au premier plan. Le flux a échoué au premier `tapOn`. C'est une course entre la remise à zéro et le relancement, côté Android.

## Ce qui restait pour la tâche 14 (iOS)

Réponses dans « Volet iOS », ci-dessous.

- `id:` sur `accessibilityIdentifier` ;
- boîtes d'autorisation sur simulateur, et la boîte de notification acceptée d'office ;
- écran caméra en simulateur, le risque nommé en `docs/cadrage.md:430` (« Maestro ne peut pas piloter l'écran caméra en simulateur (non vérifié) ») : levé ici pour l'émulateur Android seulement ;
- pas de mode avion en simulateur (doc ci-dessus).

## Volet iOS (tâche 14)

Pas de Mac : tout tourne dans le job macOS de `.github/workflows/ci-macos.yml` (runner `macos-26` arm64, Xcode 26.6, simulateur iPhone choisi par `scripts/ci/choisir-simulateur.py`), par `scripts/ci/maestro-ios.sh`. Les résultats ci-dessous viennent du premier run, sur la PR #6 : run 47557929770, commit 33fbf55, simulateur iPhone 17 Pro sous iOS 26.5 (https://github.com/pierrecanthelou/veganbrain/actions/runs/47557929770, 2026-12-05). Sources : tableau « Spike Maestro iOS » du résumé du job, journal du job, artefact `rapports-tests-ios` (dossier `build/ios/maestro/` : sorties, captures, hiérarchies, `commands.json`).

### Ce qui a été construit

- Maestro CLI 2.12.1, même zip et même empreinte que la CI Linux (`scripts/ci/installer-maestro.sh`, qui vérifie l'empreinte par `shasum -a 256` quand `sha256sum` manque). Le pilote iOS a 180 s pour démarrer (`MAESTRO_DRIVER_STARTUP_TIMEOUT`, 15 000 ms par défaut, https://docs.maestro.dev/maestro-cli/environment-variables, lu le 2026-12-05).
- `flows/onglets.yaml`, le même fichier que sous Android, lancé avec `-e APP_ID=app.veganbrain.ios` sur l'app du squelette. La doc iOS de Maestro donne ce passage de l'`appId` par `-e` (https://docs.maestro.dev/get-started/supported-platform/ios.md, lu le 2026-12-05). Ce flux est exigé par `scripts/ci/resume-tests.py ios` à chaque run du job, nuit comprise. La hiérarchie vue par Maestro juste après est gardée (`hierarchie-app.json`).
- `banc-ios/` : app SwiftUI jetable (`app.veganbrain.banc`, Swift 5, projet XcodeGen), équivalent du banc Android. Elle demande l'autorisation de notifier, programme une notification à 10 s qui rouvre l'app, demande la caméra, dit si un appareil de capture existe et si le sélecteur d'image a une source caméra, compte les images reçues, et sonde le réseau.
- `flows/banc-ios/*.yaml` : un flux par point. Avant chaque essai, le banc est désinstallé, réinstallé, et ses autorisations TCC sont remises à zéro (`simctl privacy … reset all`). L'autorisation de notifier n'est pas un service de `simctl privacy` : la liste des services, telle que la reprend la crate Rust `simctl` 0.1.1 (https://docs.rs/simctl/latest/src/simctl/privacy.rs.html, lu le 2026-12-05 ; pas une page d'Apple), n'a pas `notifications`. Le banc lit donc son propre état avant l'essai : lancé avec `--etat-autorisations` par `simctl launch --stdout=…`, il écrit l'état des notifications et de la caméra, puis se ferme. Si l'état n'est pas celui que le flux suppose, le simulateur est effacé (`simctl erase`), redémarré, et l'état relu ; s'il ne convient toujours pas, l'essai n'est pas lancé. États exigés : `notifications` à `notDetermined` pour `notif-defaut`, `notif-demande`, `notif-refus` et `notif-deny-lancement` ; `notDetermined` ou `authorized` pour `notif-touchee` et `notif-centre`, puisqu'iOS ne rouvre pas la boîte d'une autorisation refusée ; `camera` à `notDetermined` pour `camera-defaut` et `camera-refus`. La colonne « État avant » du tableau donne l'état lu, « non lu » si la sonde n'a rien écrit en 20 s : le départ vierge n'est alors pas confirmé. Elle dira aussi si la désinstallation suffit à effacer l'autorisation de notifier, ce qui n'est pas vérifié avant le run. Au premier run, chaque flux a tourné trois fois (étape limitée à 50 min, tableau du résumé écrit au fil des essais), dans un ordre fixe où les flux du défaut de `launchApp` passent avant ceux qui accordent, sur les PR et au lancement à la main seulement. Un flux du spike en échec ne fait pas échouer le job : c'est un résultat. Depuis, seul `notif-centre` est rejoué (voir « Après le premier run »).

### Points et flux

| # | Point | Flux | Ce que dit la doc (lue le 2026-12-05) | Résultat |
|---|---|---|---|---|
| 1 | `id:` sur `accessibilityIdentifier`, état `selected` | `onglets` (app) | `id` « Maps to the `accessibilityIdentifier` » sur iOS (https://docs.maestro.dev/reference/selectors/core-selectors). `selected` n'est pas décrit sur cette page | **Oui**, 3 sur 3 (et le flux exigé, 1 sur 1). La hiérarchie vue par Maestro (`hierarchie-app.json`) donne `resource-id` `onglets.produits` et `onglets.recettes`, avec l'attribut `selected` juste après le toucher : `id:` lit l'`accessibilityIdentifier`, `selected` lit l'onglet courant |
| 2 | Mode avion | `mode-avion-on` (app), `banc-ios/reseau-mode-avion` | « iOS simulators do not have an airplane mode » : la commande passe sans effet (https://docs.maestro.dev/reference/commands-available/setairplanemode, lu le 2026-11-27) | **Sans effet, comme annoncé** : `mode-avion-on` passe 3 sur 3, la commande ne fait pas échouer le flux. `reseau-mode-avion` n'a pas tourné (délai de l'étape dépassé avant lui) et n'est plus rejoué : la doc et ce passage suffisent |
| 3 | Boîte de notification | `banc-ios/notif-demande`, `notif-refus`, `notif-deny-lancement`, `notif-defaut` | « iOS does not grant notification permissions silently » ; Maestro touche « Allow » de lui-même quand le flux règle `notifications` (https://docs.maestro.dev/maestro-flows/flow-control-and-logic/permissions). La 2.13.0 corrige ce toucher automatique, qui tombait pendant l'apparition de la boîte (CHANGELOG.md de mobile-dev-inc/maestro) ; la CI reste en 2.12.1 | **Oui**, 3 sur 3 pour chacun. Avec `notifications: unset`, la boîte s'ouvre à la première demande, Maestro ne la touche pas de lui-même, « Allow » et « Don’t Allow » se touchent par leur texte, et pas de seconde boîte après accord (`notif-demande`, `notif-refus`). Avec `notifications: deny` au lancement, l'app se voit refusée sans boîte visible (`notif-deny-lancement`). **Différence avec Android** : le défaut de `launchApp`, sans `permissions`, accorde les notifications sans boîte (`notif-defaut`) |
| 4 | Caméra accordée d'avance, et défaut de `launchApp` | `banc-ios/camera-accordee`, `camera-defaut` | « By default, all permissions are allowed » (https://docs.maestro.dev/reference/commands-available/launchapp) ; `camera` figure parmi les autorisations iOS (page permissions) | **Oui**, 3 sur 3 : sans `permissions`, la caméra est accordée sans boîte (`camera-defaut`) ; avec `camera: allow`, « Caméra accordée » sans boîte (`camera-accordee`, jusqu'à la capture). Même différence avec Android que pour les notifications |
| 5 | Caméra en simulateur (`docs/cadrage.md:430`) | `banc-ios/camera-accordee` | Rien sur la caméra du simulateur | **Non : pas de caméra en simulateur.** `camera-accordee` échoue 3 sur 3 sur `assertNotVisible: "Appareil : aucun"` : aucun appareil de capture, et le sélecteur d'image n'a pas de source caméra (« Source caméra du sélecteur : non », capture `camera-simulateur.png`). Le risque de `docs/cadrage.md:430` est confirmé pour iOS |
| 6 | Boîte caméra et refus (SCN-12) | `banc-ios/camera-refus` | Maestro « can interact with these system prompts directly » (page iOS) | **Oui**, 3 sur 3 : la boîte caméra s'ouvre avec `camera: unset`, « Don’t Allow » touché, « Caméra refusée » lu (`boite-camera.png`) |
| 7 | Notification touchée (RAP-07) | `banc-ios/notif-touchee` (bannière), `notif-centre` (centre de notifications) | `pressKey: home` sans restriction de plateforme (https://docs.maestro.dev/reference/commands-available/presskey) | **Oui par la bannière**, 3 sur 3 (`notif-touchee`, `banniere-notification.png`). **Par le centre de notifications : non au premier run** (voir « Après le premier run ») ; pas relancé |
| 8 | Paysage (A11-09) | `paysage` (app) | `setOrientation` : seul le web est exclu (https://docs.maestro.dev/reference/commands-available/setorientation) | **Oui**, 3 sur 3 sur iPhone : `setOrientation: LANDSCAPE_LEFT`, onglet touché et lu `selected` en paysage, retour en portrait par `onFlowComplete` (`paysage.png`). Pas de simulateur iPad essayé |

Les textes des boîtes système sont ceux d'un simulateur en anglais (« Allow », « Don’t Allow ») ; « Don’t » prend une apostrophe typographique, d'où l'expression `Don.t Allow` dans les flux. Vérifié au run : « Allow » et « Don’t Allow » sous iOS 26.5, touchés par ces expressions. La bannière et le centre de notifications se lisent en un seul libellé (« BANC MAESTRO, now, Rappel du banc, Touchez pour rouvrir le banc » dans la hiérarchie), d'où l'expression `.*Rappel du banc.*`.

Non essayé, comme sous Android : la prise d'une photo et la lecture d'un code-barres par la caméra. Sur simulateur iOS, elles ne sont pas possibles : il n'a pas d'appareil de capture (point 5). La voie « Choisir » une photo passe par `addMedia`, donné pour Android et iOS (https://docs.maestro.dev/reference/commands-available/addmedia) : non essayé.

### Après le premier run

**`notif-centre`.** Au premier essai, le seul qui a tourné seul sur le simulateur, le flux va jusqu'au bout du centre de notifications : bannière vue puis disparue, glissement depuis le haut à 20 % de la largeur, notification trouvée et touchée (`centre-notifications.png`). Mais l'app ne s'ouvre pas : 10 s après le toucher, l'écran montre encore le centre, la notification toujours là, et « Ouvert depuis la notification » n'apparaît pas (« Assertion is false »). Le deuxième essai n'a pas trouvé « Demander notifications » au lancement ; le troisième a échoué comme le premier. Ces deux essais ne comptent pas : ils ont tourné après la fin de l'étape, pendant les témoins (paragraphe suivant). Pas relancé (ta décision du 2026-12-06 : un autre run sur simulateur n'apporterait rien). RAP-07 ne dépend pas de ce résultat : la bannière suffit (point 7). Pour le relancer à la main : `FLUX_SPIKE=notif-centre`, qui redémarre le simulateur avant chaque essai pour que le centre ouvert par un essai ne recouvre pas le suivant.

**Délai de l'étape.** L'étape a atteint ses 50 min juste après le premier essai de `notif-centre` (« has timed out after 50 minutes »). GitHub l'a marquée en échec et a lancé les témoins, mais `scripts/ci/maestro-ios.sh` a continué en tâche de fond : les dossiers `notif-centre-2` et `notif-centre-3` de l'artefact datent de 20:12 et 20:16, pendant les témoins (20:11 à 20:18), sur le même simulateur. Le tableau du résumé n'a reçu que deux lignes de `notif-centre`. Le script s'arrête maintenant de lui-même avant le délai de l'étape (`BUDGET_SPIKE`, 40 min) : au-delà, plus aucun essai ne part et le tableau le dit.

**Colonne « Première commande en échec ».** Elle est restée vide au premier run : le script cherchait « FAILED », la forme des sorties sous Android (« Assert that … FAILED »), alors que Maestro 2.12.1 écrit sous iOS, en fin de flux, « [Failed] camera-accordee (36s) (Assertion is false: "Appareil : aucun" is not visible) ». Le script prend maintenant la cause entre les dernières parenthèses de la ligne « [Failed] », ou la ligne « … FAILED » des sorties plus anciennes, et échappe les « | » pour le tableau Markdown (`premier_echec` dans `scripts/ci/maestro-ios.sh`). Essai sur les sorties de l'artefact : « Assertion is false: "Appareil : aucun" is not visible » pour `camera-accordee`, « Element not found: Text matching regex: Demander notifications » pour le deuxième essai de `notif-centre` ; l'ancienne recherche rendait une cellule vide dans les deux cas.

**Flux rejoués.** `scripts/ci/maestro-ios.sh` ne rejoue plus que les flux de `FLUX_SPIKE`, vide par défaut depuis la clôture de la tâche 14. Les flux de l'app (`onglets`, `paysage`, `mode-avion-on`) ne sont plus répétés dans le spike ; `onglets` reste exigé à chaque run du job. `reseau-mode-avion` n'est plus lancé : la commande est sans effet sous iOS (doc, et `mode-avion-on` ci-dessus), et le hors-réseau iOS passe par une coupure du build de test (`docs/criteres.md:34`).

### Lignes E : ce qui est tranché

Ta décision du 2026-12-06 pour la caméra : **scanner simulé**, puis **vérification manuelle par TestFlight** une fois la distribution en place (dès la première tranche de la phase 3, réponse du 2026-12-19). Les autres lignes suivent les résultats ci-dessus. Le détail est dans `docs/criteres.md:32` et `docs/criteres.md:34`.

| Lignes | Niveau E sur les deux plateformes | Reste manuel |
|---|---|---|
| Scan (SCN-02 et les parcours qui partent d'un code lu) | Le build de test remplace la caméra par un scanner simulé, qui livre un code fixé par le flux au même point d'entrée qu'une lecture réelle. « Saisir le code-barres » reste le chemin propre de SCN-16 | SCN-02 : lecture d'un vrai code par la caméra, sur ton iPhone par TestFlight, une fois la distribution en place |
| Photo prise (FPR-09) | Même principe : la prise de photo est simulée dans le build de test | Prise d'une vraie photo, par TestFlight, une fois la distribution en place |
| RAP-04, RAP-12, SCN-12 | Maestro, chaque autorisation nommée dans `launchApp` ; `unset` pour voir la boîte, `deny` pour partir d'un refus. Ne jamais compter sur le défaut, qui n'a pas le même effet sur les deux plateformes | — |
| RAP-07 | Maestro : volet ouvert par glissement sous Android, bannière touchée sous iOS | — |
| CHR-01, SCN-04, SCN-09, FPR-08 (hors réseau) | Inchangé : `setAirplaneMode` sous Android, coupure du build de test sous iOS | — |
| A11-09 | Inchangé (tablette Android) ; la rotation marche aussi sur simulateur iPhone | Contrôle visuel des captures |
