import Accessibility
import SwiftUI
@preconcurrency import Partage

/// « Relier ce téléphone » (SYN-18), non dessiné dans les maquettes : la feuille et le champ des fiches, comme
/// FeuilleRelier.kt.
struct FeuilleRelier: View {
    let feuille: FeuilleLiaison
    let palette: Palette
    /// La saisie telle que le présentateur la tient à l'instant (voir `lier` dans FeuilleFiche.swift).
    let saisieActuelle: () -> String?
    let envoyer: (CarnetIntention) -> Void

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Spacer()
                Button {
                    envoyer(CarnetIntentionFermerLiaison.shared)
                } label: {
                    Image(systemName: "xmark")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(palette.encre)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Fermer")
                .accessibilityIdentifier("liaison.fermer")
            }
            .padding(.horizontal, Jetons.Espacements.space3)
            .padding(.top, Jetons.Espacements.space2)
            ScrollView {
                VStack(alignment: .leading, spacing: Jetons.Espacements.space3) {
                    Text(verbatim: feuille.titre)
                        .font(.title2.bold())
                        .accessibilityAddTraits(.isHeader)
                    Text(verbatim: feuille.texte)
                        .font(.subheadline)
                    Champ(libelle: "Code", aide: "8 lettres et chiffres", identifiant: "liaison.code", palette: palette,
                          texte: Binding(get: { saisieActuelle() ?? feuille.saisie },
                                         set: { envoyer(CarnetIntentionChangerCode(texte: $0)) }))
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                    if let message = feuille.message {
                        Text(verbatim: message)
                            .font(.subheadline)
                            .foregroundStyle(palette.danger)
                            .accessibilityIdentifier("liaison.message")
                            // Annoncé sans déplacer le focus (A11-12).
                            .onAppear { AccessibilityNotification.Announcement(message).post() }
                    }
                }
                .foregroundStyle(palette.encre)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, Jetons.Espacements.space4)
                .padding(.vertical, Jetons.Espacements.space2)
            }
            BoutonPlein(libelle: feuille.bouton, fond: palette.menthe, texte: palette.encreSurCouleur,
                        palette: palette, actif: feuille.valide) { envoyer(CarnetIntentionRelier.shared) }
                .accessibilityIdentifier("liaison.valider")
                .padding(.horizontal, Jetons.Espacements.space4)
                .padding(.vertical, Jetons.Espacements.space2)
        }
        .background {
            UnevenRoundedRectangle(topLeadingRadius: 28, topTrailingRadius: 28)
                .fill(palette.fond)
                .ignoresSafeArea(edges: .bottom)
        }
        .padding(.top, 72)
        .background(palette.voileFiche.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
    }
}
