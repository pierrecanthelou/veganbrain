import SwiftUI
@preconcurrency import Partage

@main
struct VeganBrainApp: App {
    // Un présentateur pour la vie de l'app : la base n'est ouverte qu'une fois.
    private let onglets = OngletsPresenter()
    // Le build de test interroge le faux serveur OFF (docs/criteres.md:34).
    private let carnet = ouvrirCarnet(fauxOff: BuildDeTest.actif)

    var body: some Scene {
        WindowGroup {
            EcranPrincipal(onglets: onglets, carnet: carnet)
        }
    }
}
