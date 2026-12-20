import XCTest

/// Parcours de la tranche 1 (docs/suivi.md, tâche 28) : ajouter, modifier, abandonner et supprimer un
/// produit et une recette. LIS-07, LIS-10, FPR-06, FPR-08, FPR-11, RCT-01, RCT-02, SUP-02 à SUP-06.
///
/// La base reste sur le simulateur d'un test à l'autre : chaque test range une fiche au nom unique, la
/// cherche par ce nom et la supprime lui-même.
final class CoeurUITests: XCTestCase {
    private let delai: TimeInterval = 10

    @MainActor
    func testUnProduitSAjouteSeModifieEtSeSupprime() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launch()
        let nom = nomUnique()

        toucher(app.buttons["produits.ajouter"])
        let valider = app.buttons["fiche.valider"]
        XCTAssertTrue(valider.waitForExistence(timeout: delai), "La fiche « Nouveau produit » ne s'ouvre pas")
        XCTAssertFalse(valider.isEnabled, "FPR-06 : sans nom, « Ajouter au carnet » est désactivé")
        XCTAssertFalse(app.buttons["fiche.supprimer"].exists, "SUP-06 : pas de « Supprimer » sur une fiche nouvelle")
        saisir(nom + "\n", dans: "fiche.nom", app)
        toucher(app.buttons["fiche.note-super"])
        toucher(valider)
        let ligne = app.buttons["\(nom), Super"]
        XCTAssertTrue(ligne.waitForExistence(timeout: delai), "FPR-08 : le produit ajouté n'est pas dans la liste")

        // SYN-02 : la fiche est dans la base du téléphone, pas seulement à l'écran.
        app.terminate()
        app.launch()
        toucher(ligne)
        saisir("Marque", dans: "fiche.marque", app)
        XCTAssertFalse(ligne.exists, "Sous la fiche, la liste ne doit plus être lue")
        toucher(app.buttons["fiche.fermer"])
        toucher(app.buttons["abandon.continuer"])
        XCTAssertEqual(champ("fiche.marque", app).value as? String, "Marque", "FPR-11 : « Continuer » ne perd rien")
        toucher(app.buttons["fiche.fermer"])
        toucher(app.buttons["abandon.abandonner"])
        XCTAssertTrue(ligne.waitForExistence(timeout: delai), "FPR-11 : « Abandonner » n'enregistre rien")

        toucher(ligne)
        toucher(app.buttons["fiche.supprimer"])
        toucher(app.buttons["confirmation.annuler"])
        XCTAssertTrue(app.buttons["fiche.supprimer"].exists, "SUP-04 : « Annuler » ramène à la fiche")
        toucher(app.buttons["fiche.supprimer"])
        toucher(app.buttons["confirmation.supprimer"])
        XCTAssertTrue(ligne.waitForNonExistence(timeout: delai), "SUP-05 : le produit supprimé est encore dans la liste")
    }

    @MainActor
    func testUneRecetteExigeNomSourceEtNote() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launch()
        let nom = nomUnique()

        toucher(app.buttons["onglets.recettes"])
        toucher(app.buttons["recettes.ajouter"])
        let valider = app.buttons["fiche.valider"]
        XCTAssertTrue(valider.waitForExistence(timeout: delai), "LIS-10 : la fiche « Nouvelle recette » ne s'ouvre pas")
        for source in ["insta", "livre", "adaptee"] {
            XCTAssertFalse(app.buttons["fiche.source-\(source)"].isSelected, "RCT-01 : aucune source présélectionnée")
        }
        saisir(nom + "\n", dans: "fiche.nom", app)
        toucher(app.buttons["fiche.source-livre"])
        XCTAssertFalse(valider.isEnabled, "RCT-02 : sans note, « Ajouter au carnet » est désactivé")
        toucher(app.buttons["fiche.note-bon"])
        toucher(valider)
        let ligne = app.buttons["\(nom), Livre, Bon"]
        XCTAssertTrue(ligne.waitForExistence(timeout: delai), "La recette ajoutée n'est pas dans la liste")

        toucher(ligne)
        toucher(app.buttons["fiche.supprimer"])
        toucher(app.buttons["confirmation.supprimer"])
        XCTAssertTrue(ligne.waitForNonExistence(timeout: delai), "SUP-05 : la recette supprimée est encore dans la liste")
    }

    /// FPR-11 : glisser la feuille vers le bas, depuis son contenu ou sa barre, vaut « Fermer ».
    @MainActor
    func testGlisserLaFicheVersLeBasVautFermer() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launch()
        let note = app.buttons["fiche.note-bon"]

        toucher(app.buttons["produits.ajouter"])
        XCTAssertTrue(note.waitForExistence(timeout: delai), "La fiche « Nouveau produit » ne s'ouvre pas")
        glisser(depuis: centre(note), de: 300)
        XCTAssertTrue(note.waitForNonExistence(timeout: delai), "FPR-11 : sans modification, glisser le contenu ferme la fiche")

        toucher(app.buttons["produits.ajouter"])
        toucher(note)
        glisser(depuis: centre(note), de: 300)
        toucher(app.buttons["abandon.continuer"])
        XCTAssertTrue(note.waitForExistence(timeout: delai), "FPR-11 : « Continuer » ramène à la fiche")
        XCTAssertTrue(note.isSelected, "FPR-11 : « Continuer » ne perd rien")
        // La barre, à gauche de la croix.
        glisser(depuis: centre(app.buttons["fiche.fermer"]).withOffset(CGVector(dx: -120, dy: 0)), de: 300)
        toucher(app.buttons["abandon.abandonner"])
        XCTAssertTrue(note.waitForNonExistence(timeout: delai), "FPR-11 : « Abandonner » ferme la fiche")
    }

    /// Remonter dans une fiche plus longue que l'écran la fait défiler, sans la fermer. La plus grande
    /// taille de texte la rend assez longue.
    @MainActor
    func testRemonterDansUneFicheLongueNeLaFermePas() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
        app.launch()

        toucher(app.buttons["produits.ajouter"])
        let nom = champ("fiche.nom", app)
        XCTAssertTrue(nom.waitForExistence(timeout: delai), "La fiche « Nouveau produit » ne s'ouvre pas")
        let depart = nom.frame.minY
        app.swipeUp()
        let defile = nom.frame.minY
        XCTAssertLessThan(defile, depart - 200, "La fiche doit avoir défilé d'au moins 200 points")
        glisser(depuis: centre(app), de: 150)
        XCTAssertFalse(nom.waitForNonExistence(timeout: 2), "Remonter dans la fiche ne doit pas la fermer")
        XCTAssertGreaterThan(nom.frame.minY, defile, "La fiche doit défiler sous le doigt")
    }

    /// Sans espace ni mot : l'autocorrection du simulateur n'y touche pas.
    private func nomUnique() -> String { "E-\(UUID().uuidString.prefix(8))" }

    @MainActor
    private func toucher(_ element: XCUIElement, ligne: UInt = #line) {
        XCTAssertTrue(element.waitForExistence(timeout: delai), "\(element) introuvable", line: ligne)
        element.tap()
    }

    @MainActor
    private func centre(_ element: XCUIElement) -> XCUICoordinate {
        element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
    }

    /// Vers le bas, de `hauteur` points.
    @MainActor
    private func glisser(depuis depart: XCUICoordinate, de hauteur: CGFloat) {
        depart.press(forDuration: 0.05, thenDragTo: depart.withOffset(CGVector(dx: 0, dy: hauteur)))
    }

    /// Un champ de plusieurs lignes est un `textView` ou un `textField` selon la version d'iOS.
    @MainActor
    private func champ(_ identifiant: String, _ app: XCUIApplication) -> XCUIElement {
        app.descendants(matching: .any)[identifiant].firstMatch
    }

    /// « \n » ferme le clavier, qui couvrirait la suite du formulaire. Le champ, vide au départ, doit garder
    /// toutes les lettres : il en perdait jusqu'à six sur un simulateur lent (runs 50538695738 et 50606581943).
    @MainActor
    private func saisir(_ texte: String, dans identifiant: String, _ app: XCUIApplication, ligne: UInt = #line) {
        let cible = champ(identifiant, app)
        toucher(cible)
        cible.typeText(texte)
        let attendu = texte.trimmingCharacters(in: .newlines)
        XCTAssertEqual(champ(identifiant, app).value as? String, attendu, "\(identifiant) a perdu des lettres", line: ligne)
    }
}
