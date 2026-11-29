import XCTest

/// LIS-08 (docs/criteres.md:47) : la barre d'onglets mène à Produits et à Recettes ; l'onglet de l'écran
/// courant est marqué comme courant. Même parcours que le flux Maestro d'Android
/// (spikes/maestro/flows/onglets.yaml), par les identifiants communs de docs/criteres.md §13.
/// « Courant » se lit dans le trait « sélectionné » de l'onglet (XCUIElement.isSelected).
final class OngletsUITests: XCTestCase {
    @MainActor
    func testLaBarreMeneAuxDeuxOngletsEtMarqueLeCourant() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launch()

        let produits = app.buttons["onglets.produits"]
        let recettes = app.buttons["onglets.recettes"]
        XCTAssertTrue(produits.waitForExistence(timeout: 15), "Onglet Produits introuvable")
        XCTAssertTrue(recettes.exists, "Onglet Recettes introuvable")
        XCTAssertTrue(produits.isSelected, "Au lancement, Produits doit être l'onglet courant")
        XCTAssertFalse(recettes.isSelected, "Au lancement, Recettes ne doit pas être courant")

        recettes.tap()
        XCTAssertTrue(
            recettes.wait(for: \.isSelected, toEqual: true, timeout: 5),
            "Après un toucher sur Recettes, Recettes doit être l'onglet courant"
        )
        XCTAssertFalse(produits.isSelected, "Sur Recettes, Produits ne doit plus être courant")

        produits.tap()
        XCTAssertTrue(
            produits.wait(for: \.isSelected, toEqual: true, timeout: 5),
            "Après un toucher sur Produits, Produits doit redevenir l'onglet courant"
        )
        XCTAssertFalse(recettes.isSelected, "Sur Produits, Recettes ne doit plus être courant")
    }
}
