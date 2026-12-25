# Contrat de synchro

Écrit à la tâche 22 pour SYN-06 et SYN-13, complété à la tâche 28 (docs/suivi.md) : recettes, suppressions, validation des champs, heure du serveur ; puis à la tâche 29 : code-barres et marque des fiches préremplies par Open Food Facts ; puis à la tâche 30 : photos (SYN-12, SYN-16). Le modèle est celui de docs/cadrage.md:188-245. Viennent avec leurs tranches : liens (LIE-07, SYN-09, SYN-10), compteurs d'OFF-04 (une ligne par appareil et par mois, que seul cet appareil écrit ; le serveur garde la plus grande valeur reçue de chaque compteur). Les carnets et leurs membres se créent par `scripts/serveur.sh`.

Code : `worker/src/synchro.ts`, `worker/src/validation.ts`, `worker/src/photos.ts`, schéma `worker/migrations/0002_synchro.sql` et `0004_photos.sql`. Tests : `worker/test/`, avec le client simulé `worker/test/client-simule.ts`. La fusion est écrite deux fois, ici et dans le module partagé : les deux versions rejouent les mêmes cas, `docs/cas-fusion.json`.

## Commun

- Toute requête porte `Authorization: Bearer <jeton d'appareil>` ; sinon 401 sans corps (SYN-14). Seule exception : `POST /appareils`. L'utilisateur est celui de l'appareil.
- Un carnet a des membres (des utilisateurs). Une fiche appartient à un seul carnet et garde une seule entité, fixés à sa création : ni l'un ni l'autre ne change.
- Une fiche est rangée champ par champ : chaque champ garde sa valeur (JSON) et l'HLC de la modification qui l'a posée. C'est ce qui garde deux modifications de champs différents (SYN-06).
- Identifiants : carnet et mutation de 1 à 64 caractères `A-Z a-z 0-9 _ -` ; fiche en UUID minuscule (SYN-01).
- Deux champs sont posés une seule fois et ne valent que `true` ; ce qui compte est leur HLC. `creation` accompagne la première mutation d'une fiche : son HLC est la date d'ajout, qui ordonne les listes (LIS-06). `supprimee` est la pierre tombale (le `deleted_at` de SUP-05) : son HLC est la date de suppression.
- Une fiche supprimée n'a plus que son champ `supprimee` : ses autres champs sont effacés, et une modification qui arrive ensuite est acceptée sans rien écrire, quelle que soit son HLC (SYN-08). Le téléphone applique la même règle.
- HLC : chaîne `<instant en ms sur 15 chiffres>-<compteur sur 5 chiffres>-<identifiant d'appareil>`, par exemple `001797148800000-00001-appareil-a`. L'identifiant d'appareil fait de 1 à 64 caractères `A-Z a-z 0-9 _ -` et doit être celui de l'appareil authentifié : un appareil ne peut pas se faire passer pour un autre au départage. Le téléphone tire lui-même cet identifiant (un UUID) et s'en sert dès sa première fiche, avant toute liaison : `POST /appareils` l'enregistre tel quel. À largeur fixe, l'ordre des chaînes est celui de (instant, compteur, appareil) : la plus grande gagne, et l'identifiant d'appareil départage deux HLC égales par ailleurs (SYN-05, règle du 2026-12-05). Vient avec sa tranche : une borne de l'instant par l'heure du serveur (SYN-05) ; d'ici là, une HLC posée très loin dans le futur fige son champ.

## `POST /appareils`

Relie un téléphone (SYN-18). Seule route sans jeton. Code : `worker/src/liaison.ts`, `worker/migrations/0003_liaisons.sql`.

- Corps : `{ "code": "ABCD2345", "appareil": "<identifiant tiré par le téléphone>" }`. Le code fait 8 signes de la base 32 de Crockford (ni I, ni L, ni O, ni U), en majuscules et sans tiret : c'est l'app qui met la saisie sous cette forme.
- Réponse 200 : `{ "jeton": "<jeton d'appareil>", "carnet": "<carnet>" }`, avec `Cache-Control: no-store`. Le jeton fait 256 bits ; D1 n'en garde que l'empreinte SHA-256, comme du code.
- 403 sans corps, sans dire pourquoi : code inconnu, périmé (10 minutes), déjà utilisé ou annulé par 20 essais faux, ou téléphone déjà lié à une autre personne.
- 400 sans corps : corps illisible, code ou identifiant mal formé. Il ne compte pas comme un essai.
- Le code s'efface dans la transaction qui écrit l'appareil. Si la réponse se perd, le code a servi : il en faut un autre.
- Un code faux ne désigne aucune liaison : il compte contre toutes celles en cours. Quelqu'un qui connaît l'adresse du serveur peut donc annuler un code en cours et, en recommençant sans cesse, empêcher toute liaison. Il n'obtient aucun jeton, et les téléphones déjà liés n'y perdent rien.

## `POST /sync/push`

Corps. L'exemple crée une fiche ; une modification ne porte que les champs modifiés, sans `creation`, par exemple `{ "note": "super" }` :

```json
{
  "mutations": [
    {
      "id": "<identifiant de mutation>",
      "carnet": "<carnet>",
      "entite": "produit",
      "fiche": "<UUID de la fiche>",
      "hlc": "001797148800000-00001-appareil-a",
      "champs": { "nom": "Steak végétal au poivre", "note": "bon", "creation": true }
    }
  ]
}
```

- `entite` vaut `produit` ou `recette`. Champs admis (SYN-17) ; un champ absent de la mutation ne change pas :

| Entité | Champ | Valeur |
|---|---|---|
| `produit` | `nom`, `marque`, `categorie`, `avis`, `lieu_achat` | texte de 10 000 points de code au plus, vide permis |
| `produit` | `note` | `super`, `bon`, `pas_bon`, ou `null` pour « À noter » |
| `produit` | `code_barres` | 8 ou 13 chiffres ASCII (SCN-07, SCN-16) ; la clé est contrôlée par le téléphone |
| `produit` | `off` | `true` : fiche préremplie par Open Food Facts, qui porte le lien ODbL (FPR-13) |
| `recette` | `nom`, `ajustements` | texte de 10 000 points de code au plus, vide permis |
| `recette` | `note` | `super`, `bon` ou `pas_bon` |
| `recette` | `source` | `{ "type": "insta", "lien"? }`, `{ "type": "livre", "livre"?, "page"? }` ou `{ "type": "adaptee", "origine"? }` ; règles de la page et du lien : SYN-17 |
| les deux | `creation` | `true` |
| les deux | `supprimee` | `true`, seul champ de sa mutation |

- Les mutations s'appliquent dans l'ordre du lot, en une seule transaction D1 (`batch()`, https://developers.cloudflare.com/d1/worker-api/d1-database/, modifiée le 2026-12-08 : « D1 runs the statements in order in one SQLite transaction and commits them together »).
- Une fiche inconnue est créée dans le carnet de la mutation, qui doit porter `creation` ; sinon 422, car sans date d'ajout aucun téléphone ne l'afficherait (revue Codex du 2026-12-19). Chaque champ n'est écrit que si l'HLC de la mutation dépasse celle de la valeur en place ; les autres champs de la fiche ne bougent pas.
- Chaque champ du lot consomme une séquence serveur, croissante dans l'ordre du lot. Un champ non écrit (HLC perdante) garde la sienne inutilisée : les séquences ont des trous, et un client ne doit rien en déduire.
- Renvoyer un lot déjà appliqué est sans effet : une HLC égale ne dépasse pas celle en place. Le serveur accuse de nouveau toutes ses mutations (SYN-03).
- Réponse 200 : `{ "acceptees": ["<identifiant de mutation>", …], "heure": 1797148800000 }`. `heure` est celle du serveur, en millisecondes : le téléphone en déduit l'écart de son horloge (SYN-05). Le client retire ces lignes de son outbox. Une mutation acceptée peut n'avoir rien écrit : champ dont l'HLC perd le départage, fiche supprimée, ou fiche créée entre-temps dans un autre carnet ou sous une autre entité par une requête concurrente (garde `WHERE EXISTS` de l'écriture).

Refus, rien n'est écrit :

| Code | Cas | Corps |
|---|---|---|
| 400 | Corps qui n'est pas du JSON, sans tableau `mutations`, ou dont un élément du lot n'a pas d'`id` texte (pas un objet, `id` absent ou d'un autre type) : aucune mutation à désigner | vide |
| 403 | Une mutation vise un carnet dont l'utilisateur n'est pas membre, ou une fiche d'un autre carnet (SYN-15) | `{ "refusee": "<identifiant de mutation>" }` |
| 413 | Lot de plus de 100 mutations (contrôlé avant la forme des mutations) ou de plus de 500 champs | vide |
| 422 | Mutation qui n'a pas la forme ci-dessus (identifiants, fiche hors UUID, entité inconnue, HLC mal formée ou d'un autre appareil, `champs` vide) ou dont un champ ou une valeur n'est pas dans la table ci-dessus (SYN-17), ou qui vise une fiche inconnue sans porter `creation`, suppression comprise, ou dont l'`entite` n'est pas celle de la fiche, suppression comprise (revue Codex du 2026-12-19) ; le carnet est contrôlé avant (403) | `{ "refusee": "<identifiant de mutation>" }`, l'`id` reçu tel quel, même mal formé : tout 422 désigne une mutation (ERR-03, SYN-17) |

Choix annoncés : les bornes du lot, 100 mutations et 500 champs, soit au plus 601 instructions dans le batch d'écriture, plus deux par suppression (801 au plus). C'est un garde-fou contre un envoi aberrant : un `batch()` ne compte que pour une requête dans la limite de 1 000 par invocation (docs/cadrage.md:94). Le code 413 pour un lot trop grand. Le 400 pour un élément sans `id` texte (revue Codex du 2026-12-14), et le premier élément invalide du lot décide du code.

## `GET /sync/pull?since=<curseur>&limit=<n>`

- `since` : dernier curseur reçu, 0 au premier pull (défaut 0). `limit` : taille de page, 100 par défaut et au plus ; une valeur plus grande, quel que soit son nombre de chiffres, est ramenée à 100 (choix annoncés, SYN-04).
- Renvoie, par séquence croissante, l'état actuel des champs dont la séquence dépasse `since`, dans les seuls carnets dont l'utilisateur de l'appareil est membre (SYN-13).
- Réponse 200 :

```json
{
  "changements": [
    { "seq": 42, "carnet": "<carnet>", "entite": "produit", "fiche": "<UUID>", "champ": "note", "valeur": "bon", "hlc": "001797148800000-00001-appareil-a" }
  ],
  "curseur": 42,
  "reste": false,
  "heure": 1797148800000
}
```

- `curseur` est la séquence du dernier changement de la page (ou `since` si la page est vide) ; `reste` dit s'il faut relancer.
- Un champ modifié de nouveau reçoit une nouvelle séquence : il revient dans un pull suivant, avec sa nouvelle valeur. Le client applique chaque changement par champ, en gardant la valeur d'HLC la plus grande.
- Le pull renvoie aussi l'écho des mutations de l'appareil qui demande. Un changement ne porte pas d'identifiant de mutation : le client reconnaît l'écho à son HLC, égale à celle du champ en place, ou plus petite si le champ a changé depuis, et il n'écrit rien (SYN-11).
- 400 si `since` ou `limit` n'est pas un entier positif, ou si `limit` vaut 0.

## `PUT /photos/<fiche>/<hlc>[/off]`

Envoie la photo d'un produit (SYN-12, SYN-16). `/off` à la fin : image venue d'Open Food Facts. Le corps est le JPEG, déjà réduit par l'app ; `Content-Length` est obligatoire.

- L'image est rangée dans R2 sous la clé `<fiche>/<hlc>`, ou `<fiche>/<hlc>/off` : la fin du chemin de la requête. La fiche la désigne par son champ `photo`, de valeur `{ "cle", "off"?: true }`, qui redescend par `/sync/pull` comme les autres champs. Seul le serveur pose ce champ : `/sync/push` le refuse (422). Une fiche ne désigne donc jamais une image qui n'est pas encore dans R2.
- La création de la fiche part avant sa photo : une fiche inconnue du serveur est refusée.
- Une photo prise ou choisie bat une image d'OFF, quelles que soient leurs HLC (FPR-09, SCN-14) ; à origine égale, la plus grande HLC gagne. L'origine est dans la clé, donc l'ordre entre deux clés ne change jamais : une clé battue ne redevient pas celle de la fiche.
- Le serveur a arbitré : le téléphone prend la valeur de `photo` reçue du pull telle quelle, sans comparer son HLC à celle en place. Seule une fiche supprimée ne la reçoit pas.
- Réponse 200 : `{ "photo": { "cle", "off"? }, "heure": <ms> }`, la photo en place après l'envoi. Ce n'est pas celle envoyée si une autre la bat. Renvoyer une photo sous une clé déjà prise est sans effet : l'objet en place garde son image (`If-None-Match: *`).
- Une photo remplacée, battue, ou dont la fiche est supprimée (SUP-03) est effacée de R2. Sa clé est inscrite dans `photos_a_effacer` par la transaction qui la rend inutile, puis l'objet est effacé. Si R2 échoue à ce moment, la requête réussit quand même et l'effacement est repris au push ou à l'envoi de photo suivant.

Refus, rien n'est écrit. Le corps est `{ "refusee": "<fiche>" }`, sauf pour le 401 :

| Code | Cas |
|---|---|
| 401 | Jeton absent ou inconnu |
| 403 | Fiche d'un autre carnet |
| 422 | Identifiant de fiche ou HLC mal formé, HLC d'un autre appareil ; fiche inconnue, supprimée ou qui n'est pas un produit ; `Content-Length` absent ou illisible ; plus de 2 000 000 octets, annoncés ou reçus ; corps qui ne commence pas par la signature JPEG `FF D8 FF` |

Une fiche supprimée par l'autre téléphone pendant que la photo attendait donne aussi un 422 : le téléphone reçoit ensuite la pierre tombale et oublie la photo.

Choix annoncés : l'HLC dans le chemin, qui donne à chaque photo une clé définitive ; le champ `photo` réservé au serveur ; le corps lu en entier avant `put()`, qui exige une longueur connue (https://developers.cloudflare.com/r2/api/workers/workers-api-reference/, 2026-12-08).

## `GET /photos/<cle>`

Rend l'image (`image/jpeg`) aux membres du carnet de la fiche. Une clé garde toujours la même image : la réponse se met en cache sans limite (`private, immutable`). 404 sans corps si l'objet est absent ou si la fiche est d'un autre carnet, sans dire lequel des deux.
