import SwiftUI
import XCTest
@testable import VeganBrain

/// Les couleurs Swift générées (Jetons.swift, tâche Gradle genererJetonsSwift) valent celles de
/// docs/design/tokens.json : chaque couleur de base et chaque couleur dérivée, dans les deux thèmes.
/// L'oracle est tokens.json lui-même, copié dans ce bundle de test (iosApp/project.yml) et relu ici
/// sans passer par le générateur.
final class JetonsTests: XCTestCase {
    @MainActor
    func testChaqueCouleurSwiftValeurDeTokensJson() throws {
        let url = try XCTUnwrap(
            Bundle(for: JetonsTests.self).url(forResource: "tokens", withExtension: "json"),
            "tokens.json absent du bundle de test"
        )
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let couleurs = try XCTUnwrap(json["color"] as? [String: Any])
        let bases = try XCTUnwrap(couleurs["tokens"] as? [[String: Any]])
        let derives = try XCTUnwrap(couleurs["derived"] as? [[String: Any]])
        XCTAssertFalse(bases.isEmpty)
        XCTAssertFalse(derives.isEmpty)

        let palettes = [("clair", VeganBrain.Jetons.clair), ("sombre", VeganBrain.Jetons.sombre)]
        var verifiees = 0
        for (theme, palette) in palettes {
            let proprietes = Dictionary(
                uniqueKeysWithValues: Mirror(reflecting: palette).children.compactMap { enfant in
                    enfant.label.map { ($0, enfant.value) }
                }
            )
            XCTAssertEqual(
                proprietes.count, bases.count + derives.count,
                "Palette \(theme) : autant de couleurs que dans tokens.json"
            )

            var hexBases: [String: String] = [:]
            for jeton in bases {
                let nom = try XCTUnwrap(jeton["name"] as? String)
                let valeurs = try XCTUnwrap(jeton["value"] as? [String: Any])
                let hex = try XCTUnwrap(valeurs[theme] as? String, "\(nom) : pas de valeur \(theme)")
                hexBases[nom] = hex
                try verifier(proprietes, nom: nom, theme: theme, hex: hex, opacite: 1)
                verifiees += 1
            }
            for jeton in derives {
                let nom = try XCTUnwrap(jeton["name"] as? String)
                let source = try XCTUnwrap(jeton["color"] as? String)
                let hex = try XCTUnwrap(
                    source.hasPrefix("#") ? source : hexBases[source],
                    "\(nom) renvoie à une couleur inconnue"
                )
                let alphas = try XCTUnwrap(jeton["alpha"] as? [String: Any])
                let opacite = try XCTUnwrap((alphas[theme] as? NSNumber)?.doubleValue, "\(nom) : pas d'opacité \(theme)")
                try verifier(proprietes, nom: nom, theme: theme, hex: hex, opacite: opacite)
                verifiees += 1
            }
        }
        XCTAssertEqual(verifiees, 2 * (bases.count + derives.count))
    }

    /// Compare une couleur de la palette, résolue en sRGB, à son #RRGGBB et à son opacité.
    @MainActor
    private func verifier(_ proprietes: [String: Any], nom: String, theme: String, hex: String, opacite: Double) throws {
        let couleur = try XCTUnwrap(
            proprietes[Self.camelCase(nom)] as? Color,
            "\(theme).\(nom) : pas de couleur \(Self.camelCase(nom)) dans Palette"
        )
        let resolue = couleur.resolve(in: EnvironmentValues())
        let obtenu = String(
            format: "#%02X%02X%02X",
            Self.octet(resolue.red), Self.octet(resolue.green), Self.octet(resolue.blue)
        )
        XCTAssertEqual(obtenu, hex.uppercased(), "\(theme).\(nom)")
        XCTAssertEqual(Double(resolue.opacity), opacite, accuracy: 0.001, "\(theme).\(nom) : opacité")
    }

    /// Composante sRGB entre 0 et 1 → octet de 0 à 255.
    private static func octet(_ composante: Float) -> Int {
        Int((Double(composante) * 255).rounded())
    }

    /// « encre-sur-couleur » → « encreSurCouleur », la règle de nommage du générateur.
    private static func camelCase(_ nom: String) -> String {
        let parties = nom.split(separator: "-").map(String.init)
        guard let premiere = parties.first else { return nom }
        return premiere + parties.dropFirst().map { $0.prefix(1).uppercased() + $0.dropFirst() }.joined()
    }
}
