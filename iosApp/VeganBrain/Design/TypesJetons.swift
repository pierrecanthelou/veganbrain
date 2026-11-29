import CoreGraphics

// Types des jetons Swift, écrits à la main comme leurs équivalents Kotlin
// (shared/src/commonMain/kotlin/app/veganbrain/design/Types.kt). Les valeurs sont dans Jetons.swift,
// généré depuis docs/design/tokens.json par la tâche Gradle genererJetonsSwift.

/// Rayon d'angle : en points (1 px des maquettes), ou arrondi complet (moitié de la hauteur, radius-pill).
enum Rayon: Sendable, Equatable {
    case px(CGFloat)
    case complet
}

/// Familles de type.families : display (titres) et sans (texte).
enum Famille: Sendable, Equatable {
    case display
    case sans
}

/// Style de texte de type.groups ; tailles et interlignes en points.
struct StyleTexte: Sendable, Equatable {
    let famille: Famille
    let taillePx: CGFloat
    let interlignePx: CGFloat
    let graisse: Int
}
