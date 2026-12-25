import XCTest

/// Accessibilité automatisée (niveau A, docs/criteres.md:26), tâche 16 : audit d'accessibilité de XCUITest
/// sur les deux onglets, les deux fiches, la feuille de liaison et les deux boîtes (abandon, suppression), toutes catégories (`.all` : description des éléments, zone de
/// toucher, contraste, Dynamic Type, texte coupé…).
///
/// `performAccessibilityAudit(for:_:)` : iOS 17 et plus (iosApp/project.yml), apparu avec Xcode 15
/// (notes de version de Xcode 15, « Accessibility Audit support »), documenté aujourd'hui dans le
/// framework XCUIAutomation (https://developer.apple.com/documentation/xcuiautomation/xcuiapplication/performaccessibilityaudit(for:_:),
/// lue le 2026-12-06, qui indique, elle, Xcode 16.3 : sans doute la version du nouveau framework, non
/// vérifié).
///
/// Le gestionnaire signale lui-même chaque problème par `XCTFail`, avec le marqueur « AUDIT-PROBLEME »,
/// le type, l'élément et la description : le message tombe sur la ligne « error: -[…] » du journal. Il
/// rend ensuite `true`, le problème étant déjà compté ; la page Apple ne dit pas ce que veut dire la
/// valeur rendue. Constaté au run 50606581943 : `true` écarte le problème, XCTest n'en compte aucun lui-même.
///
/// Aucun signalement n'est écarté. Sous la boîte, les textes de la fiche se voient à travers le voile, mais
/// sont retirés exprès de l'arbre d'accessibilité : l'audit signalait des textes inaccessibles sans désigner
/// d'élément (run 50606581943 ; même signalement derrière une feuille SwiftUI :
/// https://developer.apple.com/forums/thread/854036, lu le 2026-12-20). Les fiches et les boîtes s'auditent donc
/// avec `-voileOpaque` (BoiteConfirmation et FeuilleFiche, build de debug) : seule change la couleur du voile des
/// boîtes et de la fiche. Sous la fiche, le bord coupait « Non synchronisé » de la liste (run 51698156046).
///
/// Le défaut volontaire de la tâche 16 (un bouton sans nom accessible) est posé par le témoin
/// `a11y-bouton-sans-nom-ios` de scripts/ci/temoins-ios.sh, qui exige un échec de cette classe portant
/// le marqueur « AUDIT-PROBLEME ».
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
    func testLesFichesEtLaBoitePassentLAudit() throws {
        let app = XCUIApplication()
        app.launchArguments += ["-voileOpaque"]
        app.launch()
        for (onglet, section) in [("onglets.produits", "produits"), ("onglets.recettes", "recettes")] {
            let bouton = app.buttons[onglet]
            XCTAssertTrue(bouton.waitForExistence(timeout: 15), "\(onglet) introuvable")
            bouton.tap()
            let ajouter = app.buttons["\(section).ajouter"]
            XCTAssertTrue(ajouter.waitForExistence(timeout: 5), "\(section).ajouter introuvable")
            verifierBarre(app, section: section, lue: true)
            ajouter.tap()
            if section == "produits" {
                // LIS-09 : le « + » des produits ouvre le scan, audité par testLesEcransDuScanPassentLAudit.
                toucher(app.buttons["scan.saisir-nom"])
            }
            let note = app.buttons["fiche.note-bon"]
            XCTAssertTrue(note.waitForExistence(timeout: 5), "La fiche de \(section) ne s'ouvre pas")
            verifierBarre(app, section: section, lue: false)
            let fermer = app.buttons["fiche.fermer"]
            XCTAssertLessThan(fermer.frame.width, 60, "Le cadre de « Fermer » doit être celui de la croix")
            try auditer(app, ecran: "fiche de \(section)")
            note.tap()
            fermer.tap()
            let abandonner = app.buttons["abandon.abandonner"]
            XCTAssertTrue(abandonner.waitForExistence(timeout: 5), "La boîte d'abandon ne s'ouvre pas")
            XCTAssertFalse(fermer.exists, "Sous la boîte, la fiche ne doit plus être lue")
            XCTAssertFalse(app.buttons["fiche.valider"].exists, "Sous la boîte, le bouton du bas ne doit plus être lu")
            // Dans le défilement, sans masquage propre : celui de la fiche doit l'atteindre.
            XCTAssertFalse(note.exists, "Sous la boîte, les boutons de note ne doivent plus être lus")
            for texte in ["Abandonner les modifications ?", "Ce que vous avez changé sur cette fiche ne sera pas enregistré."] {
                XCTAssertTrue(app.staticTexts[texte].exists, "A11-07 : « \(texte) » doit être lu")
            }
            try auditer(app, ecran: "boîte d'abandon de \(section)")
            abandonner.tap()
            // Ouverte depuis le scan, la fiche fermée ramène au scan, qu'on ferme pour retrouver la liste.
            if section == "produits" { toucher(app.buttons["scan.fermer"]) }
        }
    }

    /// SYN-18 : le simulateur n'est jamais relié, le lien « Relier ce téléphone » y est donc toujours.
    @MainActor
    func testLaFeuilleDeLiaisonPasseLAudit() throws {
        let app = XCUIApplication()
        app.launch()
        let relier = app.buttons["liste.relier"]
        toucher(relier)
        let fermer = app.buttons["liaison.fermer"]
        XCTAssertTrue(fermer.waitForExistence(timeout: 10), "La feuille de liaison ne s'ouvre pas")
        verifierBarre(app, section: "produits", lue: false)
        XCTAssertFalse(app.buttons["liaison.valider"].isEnabled, "Sans code, « Relier » doit être grisé")
        try auditer(app, ecran: "feuille de liaison")
        fermer.tap()
        XCTAssertTrue(relier.waitForExistence(timeout: 10), "La liste ne revient pas")
    }

    /// A11-07 : la boîte de suppression n'existe que sur une fiche enregistrée. Le test en ajoute une, au nom
    /// unique, et la supprime après l'audit : la liste redevient ce qu'elle était.
    @MainActor
    func testLesBoitesDeSuppressionPassentLAudit() throws {
        let app = XCUIApplication()
        app.launchArguments += ["-voileOpaque"]
        app.launch()
        let cas: [(section: String, source: String?, suite: String, titre: String, texte: String)] = [
            (section: "produits", source: nil, suite: "Bon", titre: "Supprimer ce produit ?",
             texte: "Sa note, votre avis et sa photo seront effacés du carnet. Il sera aussi retiré des recettes qui l'utilisent. Cette action est définitive."),
            (section: "recettes", source: "fiche.source-livre", suite: "Livre, Bon", titre: "Supprimer cette recette ?",
             texte: "Sa source, vos ajustements et sa note seront effacés du carnet. Cette action est définitive."),
        ]
        for (section, source, suite, titre, texte) in cas {
            let nom = "E-\(UUID().uuidString.prefix(8))"
            toucher(app.buttons["onglets.\(section)"])
            toucher(app.buttons["\(section).ajouter"])
            if section == "produits" { toucher(app.buttons["scan.saisir-nom"]) }
            let champ = app.descendants(matching: .any)["fiche.nom"].firstMatch
            toucher(champ)
            champ.typeText(nom + "\n")
            if let source { toucher(app.buttons[source]) }
            toucher(app.buttons["fiche.note-bon"])
            toucher(app.buttons["fiche.valider"])

            let ligne = app.buttons["\(nom), \(suite)"]
            XCTAssertTrue(ligne.waitForExistence(timeout: 10), "La fiche enregistrée de \(section) n'est pas dans la liste")
            // LIS-01 : la liste remplie ; testLesDeuxOngletsPassentLAudit la voit vide.
            var erreurDAudit: Error?
            do { try auditer(app, ecran: "liste remplie de \(section)") } catch { erreurDAudit = error }
            toucher(ligne)
            let supprimer = app.buttons["fiche.supprimer"]
            XCTAssertTrue(supprimer.waitForExistence(timeout: 10), "La fiche enregistrée de \(section) ne s'ouvre pas")
            verifierBarre(app, section: section, lue: false)
            supprimer.tap()
            let confirmer = app.buttons["confirmation.supprimer"]
            XCTAssertTrue(confirmer.waitForExistence(timeout: 10), "La boîte de suppression ne s'ouvre pas")
            XCTAssertFalse(supprimer.exists, "Sous la boîte, la fiche ne doit plus être lue")
            XCTAssertFalse(app.buttons["fiche.valider"].exists, "Sous la boîte, le bouton du bas ne doit plus être lu")
            for lu in [titre, "\(nom). \(texte)"] {
                // Par prédicat : `staticTexts[lu]` refuse un texte de plus de 128 caractères (run 51814824542).
                let element = app.staticTexts.matching(NSPredicate(format: "label == %@", lu)).firstMatch
                XCTAssertTrue(element.exists, "A11-07 : « \(lu) » doit être lu")
            }
            // La fiche est supprimée même si l'audit échoue : restée dans la liste, elle fausserait l'audit des
            // onglets (run 51281351754).
            do { try auditer(app, ecran: "boîte de suppression de \(section)") } catch { erreurDAudit = error }
            confirmer.tap()
            XCTAssertTrue(ligne.waitForNonExistence(timeout: 10), "La fiche ajoutée pour l'audit est encore dans la liste")
            if let erreurDAudit { throw erreurDAudit }
        }
    }

    /// Les écrans du scan, avec le scanner simulé et le faux serveur OFF du build de test : « Identifier un produit »,
    /// la saisie du code (SCN-16), l'écran Erreur (ERR-01), le produit scanné et son encart (SCN-07), « Déjà dans le
    /// carnet » (SCN-04). Le produit ajouté pour l'audit est supprimé à la fin.
    @MainActor
    func testLesEcransDuScanPassentLAudit() throws {
        let app = XCUIApplication()
        app.launchArguments += ["-voileOpaque"]
        app.launch()
        toucher(app.buttons["produits.ajouter"])
        XCTAssertTrue(app.buttons["scan.saisir-code"].waitForExistence(timeout: 10), "LIS-09 : le « + » doit ouvrir le scan")
        verifierBarre(app, section: "produits", lue: false)
        try auditer(app, ecran: "scan")

        toucher(app.buttons["scan.saisir-code"])
        // À plusieurs lignes, le champ est un `textView` ou un `textField` selon la version d'iOS.
        let code = app.descendants(matching: .any)["saisie-code.champ"].firstMatch
        toucher(code)
        code.typeText("123")
        let message = app.staticTexts["saisie-code.message"]
        XCTAssertTrue(message.waitForExistence(timeout: 5), "SCN-16 : message de refus absent")
        XCTAssertEqual(message.label, "Un code-barres a 8 ou 13 chiffres.", "SCN-16 : message de longueur")
        XCTAssertFalse(app.buttons["saisie-code.valider"].isEnabled, "SCN-16 : « Valider » grisé")
        try auditer(app, ecran: "saisie du code")
        toucher(app.buttons["saisie-code.annuler"])

        lire("2000000000015", app)
        XCTAssertTrue(app.buttons["erreur.reessayer"].waitForExistence(timeout: 10), "SCN-08 : l'écran Erreur doit s'ouvrir")
        try auditer(app, ecran: "erreur")
        toucher(app.buttons["erreur.reessayer"])

        lire("2000000000008", app)
        let valider = app.buttons["fiche.valider"]
        let voir = app.buttons["deja.voir"]
        // Resté d'un run interrompu, le produit d'essai serait déjà dans le carnet.
        if valider.waitForExistence(timeout: 10) {
            XCTAssertEqual(app.staticTexts["fiche.encart"].label, "Trouvé dans Open Food Facts, vérifiez", "SCN-07 : encart du produit trouvé")
            // FPR-09 : l'image du faux OFF arrive après la fiche.
            XCTAssertTrue(app.staticTexts["fiche.mention-photo"].waitForExistence(timeout: 10), "FPR-09 : mention de l'image d'OFF")
            try auditer(app, ecran: "produit scanné")
            toucher(valider)
            // LIS-01 : la liste avec la photo du produit en vignette.
            XCTAssertTrue(app.buttons["produits.ligne"].firstMatch.waitForExistence(timeout: 10), "Le produit scanné n'est pas dans la liste")
            try auditer(app, ecran: "liste avec vignette")
            toucher(app.buttons["produits.ajouter"])
            lire("2000000000008", app)
        }
        XCTAssertTrue(voir.waitForExistence(timeout: 10), "SCN-04 : « Déjà dans le carnet » doit s'ouvrir")
        try auditer(app, ecran: "déjà dans le carnet")
        toucher(voir)
        toucher(app.buttons["fiche.supprimer"])
        toucher(app.buttons["confirmation.supprimer"])
        // Le produit n'existe plus : « Déjà dans le carnet » laisse place à la liste.
        XCTAssertTrue(app.buttons["produits.ajouter"].waitForExistence(timeout: 10), "Après la suppression, retour à la liste")
    }

    /// FPR-10 : la fiche avec une photo prise, dessinée par le build de test. Sans photo, la fiche est auditée par
    /// testLesFichesEtLaBoitePassentLAudit. Rien n'est enregistré.
    @MainActor
    func testLaFicheAvecPhotoPasseLAudit() throws {
        let app = XCUIApplication()
        app.launchArguments += ["-voileOpaque"]
        app.launch()
        toucher(app.buttons["produits.ajouter"])
        toucher(app.buttons["scan.saisir-nom"])
        XCTAssertTrue(app.buttons["fiche.photo-choisir"].waitForExistence(timeout: 10), "FPR-10 : « Choisir » absent sans photo")
        toucher(app.buttons["fiche.photo-prendre"])
        XCTAssertTrue(app.buttons["fiche.photo-changer"].waitForExistence(timeout: 15), "FPR-10 : la photo prise ne s'affiche pas")
        XCTAssertFalse(app.buttons["fiche.photo-prendre"].exists, "FPR-10 : la zone en pointillés doit laisser place à la photo")
        XCTAssertFalse(app.staticTexts["fiche.mention-photo"].exists, "FPR-09 : pas de mention sur une photo prise")
        // L'audit agrandit le texte puis le remet à sa taille : le champ doit retrouver sa hauteur. Resté grand, il
        // poussait la note sous le bouton du bas, où l'audit la disait sans contraste (run 51828542878).
        let nom = app.descendants(matching: .any)["fiche.nom"].firstMatch
        XCTAssertTrue(nom.waitForExistence(timeout: 10), "Le champ du nom est introuvable")
        let hauteur = nom.frame.height
        try auditer(app, ecran: "fiche avec photo")
        XCTAssertEqual(nom.frame.height, hauteur, accuracy: 1, "Après un changement de taille du texte, le champ garde sa grande hauteur")
        toucher(app.buttons["fiche.fermer"])
        toucher(app.buttons["abandon.abandonner"])
        toucher(app.buttons["scan.fermer"])
    }

    /// Le scanner simulé : le code tapé, puis « Lire ».
    @MainActor
    private func lire(_ code: String, _ app: XCUIApplication) {
        let champ = app.textFields["scan.simule-code"]
        toucher(champ)
        champ.typeText(code)
        toucher(app.buttons["scan.simule-lire"])
    }

    /// Les trois boutons de la barre d'onglets : lus sur la liste, absents de l'arbre sous une fiche. La
    /// présence se vérifie aussi, sinon un identifiant renommé ferait passer l'absence sans rien prouver.
    @MainActor
    private func verifierBarre(_ app: XCUIApplication, section: String, lue: Bool, ligne: UInt = #line) {
        for identifiant in ["onglets.produits", "onglets.recettes", "\(section).ajouter"] {
            XCTAssertEqual(
                app.buttons[identifiant].exists, lue,
                lue ? "\(identifiant) introuvable sur la liste" : "Sous la fiche, \(identifiant) ne doit plus être lu",
                line: ligne
            )
        }
    }

    @MainActor
    private func toucher(_ element: XCUIElement, ligne: UInt = #line) {
        XCTAssertTrue(element.waitForExistence(timeout: 10), "\(element) introuvable", line: ligne)
        element.tap()
    }

    /// Un audit qui dépasse son délai (« Audit failed to complete in time », code -56) est relancé une fois.
    /// Vu sur la boîte de suppression (run 51281351754) et sur la fiche avec photo (run 51821369537), sans cause
    /// trouvée. Tout autre échec remonte tel quel.
    @MainActor
    private func auditer(_ app: XCUIApplication, ecran: String) throws {
        do {
            try auditerUneFois(app, ecran: ecran)
        } catch let erreur as NSError where erreur.domain == "com.apple.xcode.xctest.accessibilityAudit" && erreur.code == -56 {
            print("Audit de \(ecran) hors délai, relancé une fois")
            try auditerUneFois(app, ecran: ecran)
        }
    }

    /// La capture de l'écran audité reste dans le rapport si le test échoue : l'audit ne dit pas ce qu'il a vu
    /// (« Contrast failed » et « Potentially inaccessible text » sans élément au run 51689264751).
    @MainActor
    private func auditerUneFois(_ app: XCUIApplication, ecran: String) throws {
        let capture = XCTAttachment(screenshot: app.screenshot())
        capture.name = "audit \(ecran)"
        capture.lifetime = .deleteOnSuccess
        add(capture)
        try app.performAccessibilityAudit(for: .all) { probleme in
            let element = probleme.element.map { "« \($0.label) » (\($0.identifier))" } ?? "aucun élément"
            XCTFail("AUDIT-PROBLEME \(ecran) : type \(probleme.auditType.rawValue) sur \(element) : \(probleme.compactDescription) ; \(probleme.detailedDescription)")
            return true
        }
    }
}
