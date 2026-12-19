import SwiftUI
@preconcurrency import Partage

@main
struct VeganBrainApp: App {
    // Un présentateur pour la vie de l'app : la base n'est ouverte qu'une fois.
    private let onglets = OngletsPresenter()
    private let carnet = ouvrirCarnet()

    var body: some Scene {
        WindowGroup {
            EcranPrincipal(onglets: onglets, carnet: carnet)
        }
    }
}
