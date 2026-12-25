import SwiftUI
// Module partagé Kotlin, lu à travers SKIE (shared/build.gradle.kts). `@preconcurrency` : ses types,
// Kotlin ou générés par SKIE, ne déclarent pas leur `Sendable` ; le mode Swift 6 ne signale donc pas
// leur passage entre contextes d'isolation, dont l'itérateur du StateFlow (SkieSwiftFlowIterator).
@preconcurrency import Partage

/// Écran principal : les deux listes, la barre d'onglets et la fiche ouverte, comme `EcranPrincipal` de
/// MainActivity.kt. L'état vient des présentateurs communs ; les vues n'envoient que des intentions.
struct EcranPrincipal: View {
    let onglets: OngletsPresenter
    let carnet: CarnetPresenter
    @State private var etatOnglets: OngletsEtat
    @State private var etat: CarnetEtat
    @Environment(\.colorScheme) private var apparence
    @Environment(\.accessibilityReduceMotion) private var sansMouvement

    init(onglets: OngletsPresenter, carnet: CarnetPresenter) {
        self.onglets = onglets
        self.carnet = carnet
        _etatOnglets = State(initialValue: onglets.etat.value)
        _etat = State(initialValue: carnet.etat.value)
    }

    var body: some View {
        // Le thème suit le réglage du système (A11-08), avec les jetons de tokens.json.
        let palette = apparence == .dark ? Jetons.sombre : Jetons.clair
        // Sous une feuille ou le scan, la liste reste visible mais sort de l'arbre d'accessibilité.
        let cachee = etat.feuille != nil || etat.liaison != nil || etat.scan != nil
        ZStack {
            VStack(spacing: 0) {
                EcranListe(etat: etat, entite: entiteCourante, palette: palette, cachee: cachee, envoyer: envoyer)
                // Sous une feuille, qui la recouvre, la barre n'existe plus : `.accessibilityHidden` la laissait
                // dans l'arbre (voir BoutonDeZone, FeuilleFiche.swift).
                if !cachee {
                    BarreOnglets(etat: etatOnglets, palette: palette) { onglet in
                        onglets.envoyer(intention: OngletsIntentionChoisir(onglet: onglet))
                    } ajouter: {
                        // LIS-09 : le « + » des produits ouvre le scan.
                        if entiteCourante == .produit {
                            envoyer(CarnetIntentionOuvrirScan.shared)
                        } else {
                            envoyer(CarnetIntentionAjouter(entite: .recette))
                        }
                    }
                    .padding(.horizontal, Jetons.Espacements.space4)
                    .padding(.vertical, Jetons.Espacements.space2)
                }
            }
            .background(palette.fond.ignoresSafeArea())
            .accessibilityHidden(cachee)

            // Sous une fiche ouverte depuis le scan (FPR-12), le scan n'est pas dessiné : sa caméra s'arrête, et la fiche
            // seule est lue. Il revient à la fermeture de la fiche.
            if let scan = etat.scan, etat.feuille == nil {
                VueScan(scan: scan, palette: palette,
                        codeActuel: { (carnet.etat.value.scan as? EcranScanCamera)?.saisie?.texte }, envoyer: envoyer)
                    .transition(.move(edge: .bottom))
            }
            if let feuille = etat.feuille {
                FeuilleFiche(feuille: feuille, palette: palette,
                             saisieActuelle: { carnet.etat.value.feuille?.saisie }, envoyer: envoyer)
                    .transition(.move(edge: .bottom))
                if let boite = feuille.boite {
                    BoiteConfirmation(boite: boite, palette: palette, envoyer: envoyer)
                }
            }
            if let liaison = etat.liaison {
                FeuilleRelier(feuille: liaison, palette: palette,
                              saisieActuelle: { carnet.etat.value.liaison?.saisie }, envoyer: envoyer)
                    .transition(.move(edge: .bottom))
            }
        }
        .animation(sansMouvement ? nil : .easeOut(duration: 0.42), value: cachee)
        .animation(sansMouvement ? nil : .easeOut(duration: 0.42), value: etat.scan == nil)
        .task {
            // Le StateFlow du présentateur, vu par SKIE comme une AsyncSequence, suivi tant que la vue vit.
            for await nouvel in onglets.etat { etatOnglets = nouvel }
        }
        .task {
            // Relu à chaque fois : une valeur arrivée avec un temps de retard effacerait la dernière lettre tapée.
            for await _ in carnet.etat { etat = carnet.etat.value }
        }
    }

    private var entiteCourante: Entite {
        switch etatOnglets.courant {
        case .produits: .produit
        case .recettes: .recette
        }
    }

    // L'état est relu tout de suite : un champ de texte retrouve sa valeur sans attendre le Flow, et le
    // curseur ne saute pas pendant la frappe.
    private func envoyer(_ intention: CarnetIntention) {
        carnet.envoyer(intention: intention)
        etat = carnet.etat.value
    }
}

/// Barre d'onglets de la maquette (Main.dc.html:87-100) : une piste en pilule, un « + » rond au centre, et
/// une capsule de la couleur de la section qui englobe l'onglet courant et ce rond.
private struct BarreOnglets: View {
    let etat: OngletsEtat
    let palette: Palette
    let choisir: (Onglet) -> Void
    let ajouter: () -> Void

    private let rond: CGFloat = 60

    var body: some View {
        HStack(spacing: 0) {
            bouton(.produits)
            boutonAjouter
            bouton(.recettes)
        }
        .background {
            GeometryReader { cadre in
                let hauteur = cadre.size.height - 12
                let largeur = (cadre.size.width + rond) / 2 + 4
                Capsule().fill(piste).frame(height: hauteur).offset(y: 6)
                Capsule().fill(surProduits ? palette.potironClair : palette.violetteClair)
                    .frame(width: largeur, height: hauteur)
                    .offset(x: surProduits ? 0 : cadre.size.width - largeur, y: 6)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isTabBar)
    }

    private var surProduits: Bool { etat.courant == .produits }

    /// Piste de la barre : piste-produits sur Produits, piste-recettes sur Recettes (tokens.json).
    private var piste: Color { surProduits ? palette.pisteProduits : palette.pisteRecettes }

    private func bouton(_ onglet: Onglet) -> some View {
        let courant = etat.estCourant(onglet: onglet)
        return Button {
            choisir(onglet)
        } label: {
            Text(verbatim: onglet.libelle)
                .font(.subheadline)
                .fontWeight(courant ? .semibold : .medium)
                .foregroundStyle(courant ? palette.encre : palette.encreDouce)
                .frame(maxWidth: .infinity, minHeight: 48)
                .padding(.vertical, 6)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        // Identifiants communs Android et iOS (docs/criteres.md §13). L'onglet courant porte le
        // trait « sélectionné », lu par VoiceOver et par XCUITest (isSelected) : LIS-08.
        .accessibilityIdentifier(onglet.identifiant)
        .accessibilityAddTraits(courant ? .isSelected : [])
    }

    /// LIS-09 (le scan, sur Produits) et LIS-10.
    private var boutonAjouter: some View {
        Button(action: ajouter) {
            Image(systemName: "plus")
                .font(.title2.weight(.semibold))
                .foregroundStyle(palette.encreSurCouleur)
                .frame(width: rond, height: rond)
                .background(surProduits ? palette.potiron : palette.violette, in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(surProduits ? "Ajouter un produit" : "Ajouter une recette")
        .accessibilityIdentifier(surProduits ? "produits.ajouter" : "recettes.ajouter")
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
