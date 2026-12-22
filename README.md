# veganbrain

[![CI Linux](https://github.com/pierrecanthelou/veganbrain/actions/workflows/ci-linux.yml/badge.svg)](https://github.com/pierrecanthelou/veganbrain/actions/workflows/ci-linux.yml)
[![Mutation](https://github.com/pierrecanthelou/veganbrain/actions/workflows/mutation.yml/badge.svg)](https://github.com/pierrecanthelou/veganbrain/actions/workflows/mutation.yml)

**Un carnet partagé pour se souvenir des produits vegan qui sont bons.**

Nous testons beaucoup de produits à deux, et nous oublions lesquels racheter. L'app doit répondre à cette question en magasin : on scanne, et on voit notre note.

## État

En cours de développement, pour un usage privé à deux.

- [x] Produits et recettes : ajouter, noter, modifier, supprimer
- [x] Synchronisation hors-ligne : écrite et testée, pas encore branchée dans l'app
- [ ] Scan en magasin
- [ ] Photos
- [ ] Recherche et liens entre produits et recettes
- [ ] Rappels
- [ ] Partage du carnet

Les tests d'interface iOS échouent encore en partie dans la CI. Le suivi détaillé est dans [`docs/suivi.md`](docs/suivi.md).

## Choix techniques

| Sujet | Choix | Pourquoi |
|---|---|---|
| Interface | Jetpack Compose et SwiftUI, natifs | Scan, tablette et accessibilité s'appuient sur les composants stables de chaque plateforme |
| Logique | Kotlin Multiplatform | État et règles écrits une seule fois |
| Serveur | Cloudflare Workers et D1 | SQLite des deux côtés, donc un seul langage de schéma |
| Conflits | Dernier écrit gagnant, champ par champ, avec horloge logique hybride | Deux modifications de champs différents fusionnent sans perte |

Les options écartées et leurs sources sont dans [`docs/cadrage.md`](docs/cadrage.md).

## Qualité

- [`docs/criteres.md`](docs/criteres.md) : les critères d'acceptation, écrits avant le code et reliés aux tests.
- Des tests « témoins » vérifient que la CI échoue quand elle le doit.
- La fusion est écrite en Kotlin et en TypeScript : un même fichier de cas exige le même résultat des deux versions.
- La CI lance aussi des tests de mutation sur le domaine, des contrôles d’accessibilité et un scan de secrets sur tout l’historique.

## Organisation

```
shared/      logique commune (Kotlin Multiplatform)
androidApp/  interface Android (Jetpack Compose)
iosApp/      interface iOS (SwiftUI)
worker/      API de synchronisation (TypeScript, Cloudflare)
docs/        cadrage, critères, design, suivi
```

Développé avec Claude Code, relu par un second outil (Codex).
