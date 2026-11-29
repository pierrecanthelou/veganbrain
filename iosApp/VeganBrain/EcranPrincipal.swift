import SwiftUI
// Module partagé Kotlin, lu à travers SKIE (shared/build.gradle.kts). `@preconcurrency` : ses types,
// Kotlin ou générés par SKIE, ne déclarent pas leur `Sendable` ; le mode Swift 6 ne signale donc pas
// leur passage entre contextes d'isolation, dont l'itérateur du StateFlow (SkieSwiftFlowIterator).
@preconcurrency import Partage

/// Écran principal : deux onglets, Produits et Recettes, comme `EcranPrincipal` de MainActivity.kt.
/// L'état vient d'OngletsPresenter, commun aux deux plateformes ; la vue n'envoie que des intentions.
struct EcranPrincipal: View {
    // Squelette : l'état n'est pas encore conservé à la mort du processus, comme sous Android.
    @State private var presenter: OngletsPresenter
    @State private var etat: OngletsEtat
    // Un chemin typé par onglet (NavigationStack(path:root:), docs/cadrage.md:438) : chaque onglet
    // garde sa pile quand on change d'onglet.
    @State private var cheminProduits: [Route] = []
    @State private var cheminRecettes: [Route] = []
    @Environment(\.colorScheme) private var apparence

    init() {
        let presenter = OngletsPresenter()
        _presenter = State(initialValue: presenter)
        _etat = State(initialValue: presenter.etat.value)
    }

    var body: some View {
        // Le thème suit le réglage du système (A11-08), avec les jetons de tokens.json.
        let palette = apparence == .dark ? Jetons.sombre : Jetons.clair
        VStack(spacing: 0) {
            switch etat.courant {
            case .produits:
                NavigationStack(path: $cheminProduits) { EcranVide(palette: palette) }
            case .recettes:
                NavigationStack(path: $cheminRecettes) { EcranVide(palette: palette) }
            }
            BarreOnglets(etat: etat, palette: palette) { onglet in
                presenter.envoyer(intention: OngletsIntentionChoisir(onglet: onglet))
            }
            .padding(.horizontal, Jetons.Espacements.space4)
            .padding(.vertical, Jetons.Espacements.space2)
        }
        .background(palette.fond.ignoresSafeArea())
        .task {
            // Le StateFlow du présentateur, vu par SKIE comme une AsyncSequence, suivi tant que la vue vit.
            for await nouvel in presenter.etat {
                etat = nouvel
            }
        }
    }
}

/// Destinations des piles de navigation. Vide pour l'instant : la fiche d'un élément arrive avec LIS-07.
enum Route: Hashable {}

/// Contenu d'un onglet : vide, il arrive avec les tranches de phase 3 (comme sous Android).
private struct EcranVide: View {
    let palette: Palette

    var body: some View {
        palette.fond.ignoresSafeArea()
    }
}

/// Barre d'onglets de la maquette (Main.dc.html:87-100) : une piste en pilule, et sous l'onglet courant
/// une capsule de la couleur de sa section. Le « + » central arrivera avec LIS-09.
private struct BarreOnglets: View {
    let etat: OngletsEtat
    let palette: Palette
    let choisir: (Onglet) -> Void

    private let onglets: [Onglet] = [.produits, .recettes]

    var body: some View {
        HStack(spacing: 0) {
            ForEach(onglets, id: \.self) { onglet in
                let courant = etat.estCourant(onglet: onglet)
                Button {
                    choisir(onglet)
                } label: {
                    Text(verbatim: onglet.libelle)
                        .font(.subheadline)
                        .fontWeight(courant ? .semibold : .medium)
                        .foregroundStyle(courant ? palette.encre : palette.encreDouce)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, Jetons.Espacements.space3)
                        .background {
                            if courant {
                                Capsule().fill(capsule(onglet))
                            }
                        }
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                // Identifiants communs Android et iOS (docs/criteres.md §13). L'onglet courant porte le
                // trait « sélectionné », lu par VoiceOver et par XCUITest (isSelected) : LIS-08.
                .accessibilityIdentifier(onglet.identifiant)
                .accessibilityAddTraits(courant ? .isSelected : [])
            }
        }
        .background(piste, in: Capsule())
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isTabBar)
    }

    /// Piste de la barre : piste-produits sur Produits, piste-recettes sur Recettes (tokens.json).
    private var piste: Color {
        switch etat.courant {
        case .produits: palette.pisteProduits
        case .recettes: palette.pisteRecettes
        }
    }

    /// Capsule de l'onglet courant : potiron-clair pour Produits, violette-clair pour Recettes.
    private func capsule(_ onglet: Onglet) -> Color {
        switch onglet {
        case .produits: palette.potironClair
        case .recettes: palette.violetteClair
        }
    }
}

private extension Onglet {
    /// Mêmes libellés que androidApp/src/main/res/values/strings.xml.
    var libelle: String {
        switch self {
        case .produits: "Produits"
        case .recettes: "Recettes"
        }
    }

    /// Identifiants communs Android et iOS : docs/criteres.md §13.
    var identifiant: String {
        switch self {
        case .produits: "onglets.produits"
        case .recettes: "onglets.recettes"
        }
    }
}
