import XCTest

/// Accessibilité automatisée (niveau A, docs/criteres.md:26), tâche 16 : audit d'accessibilité de XCUITest
/// sur les deux onglets du squelette, toutes catégories (`.all` : description des éléments, zone de
/// toucher, contraste, Dynamic Type, texte coupé…).
///
/// `performAccessibilityAudit(for:_:)` : iOS 17 et plus (iosApp/project.yml), apparu avec Xcode 15
/// (notes de version de Xcode 15, « Accessibility Audit support »), documenté aujourd'hui dans le
/// framework XCUIAutomation (https://developer.apple.com/documentation/xcuiautomation/xcuiapplication/performaccessibilityaudit(for:_:),
/// lue le 2026-12-06). Le gestionnaire écrit chaque problème trouvé dans le journal, puis le laisse
/// compter comme un échec (il rend `false`) : rien n'est ignoré.
///
/// Le défaut volontaire de la tâche 16 (un bouton sans nom accessible) est posé par le témoin
/// `a11y-bouton-sans-nom-ios` de scripts/ci/temoins-ios.sh, qui exige l'échec de cette classe.
final class AccessibiliteUITests: XCTestCase {
    @MainActor
    func testLesDeuxOngletsPassentLAudit() throws {
        let app = XCUIApplication()
        app.launch()

        let recettes = app.buttons["onglets.recettes"]
        XCTAssertTrue(recettes.waitForExistence(timeout: 15), "Onglet Recettes introuvable")
        try auditer(app, ecran: "Produits")

        recettes.tap()
        XCTAssertTrue(
            recettes.wait(for: \.isSelected, toEqual: true, timeout: 5),
            "Après un toucher sur Recettes, Recettes doit être l'onglet courant"
        )
        try auditer(app, ecran: "Recettes")
    }

    @MainActor
    private func auditer(_ app: XCUIApplication, ecran: String) throws {
        try app.performAccessibilityAudit(for: .all) { probleme in
            let element = probleme.element.map { "« \($0.label) » (\($0.identifier))" } ?? "aucun élément"
            print("Audit \(ecran) : \(probleme.auditType) sur \(element) : \(probleme.compactDescription) ; \(probleme.detailedDescription)")
            return false
        }
    }
}
