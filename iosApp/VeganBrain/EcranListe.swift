import Accessibility
import SwiftUI
@preconcurrency import Partage

/// Liste des produits ou des recettes (LIS-01 à LIS-07, LIS-11), comme EcranListe.kt. Recherche et
/// filtres : tranche 4.
struct EcranListe: View {
    let etat: CarnetEtat
    let entite: Entite
    let palette: Palette
    let cachee: Bool
    let envoyer: (CarnetIntention) -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                enTete
                if let lignes = entite == .produit ? etat.produits : etat.recettes {
                    if lignes.isEmpty {
                        Text(verbatim: etat.texteVide(entite: entite))
                            .font(.subheadline)
                            .foregroundStyle(palette.encreDouce)
                    }
                    LazyVStack(spacing: 0) {
                        ForEach(lignes, id: \.id) { ligne in
                            bouton(ligne)
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(Jetons.Espacements.space4)
        }
    }

    private var enTete: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space1) {
            HStack(alignment: .top) {
                Text(entite == .produit ? "Nos produits" : "Nos recettes")
                    .font(.title.bold())
                    .foregroundStyle(palette.encre)
                    .accessibilityAddTraits(.isHeader)
                Spacer(minLength: Jetons.Espacements.space2)
                if entite == .produit { boutonScan }
            }
            Capsule()
                .fill(entite == .produit ? palette.potiron : palette.violette)
                .frame(width: 36, height: 5)
                .accessibilityHidden(true)
            // ERR-03 : indicateur discret, puis messages, annoncés sans déplacer le focus (A11-12).
            if etat.nonSynchronise {
                Text("Non synchronisé")
                    .font(.footnote)
                    .foregroundStyle(palette.encreDouce)
                    .accessibilityIdentifier("liste.non-synchronise")
            }
            ForEach(etat.messages, id: \.self) { message in
                Text(verbatim: message)
                    .font(.footnote)
                    .foregroundStyle(palette.encre)
                    .onAppear { AccessibilityNotification.Announcement(message).post() }
            }
            // SYN-18 : absent dès que le téléphone a son accès au serveur.
            if etat.aRelier {
                Button {
                    envoyer(CarnetIntentionOuvrirLiaison.shared)
                } label: {
                    Text(verbatim: etat.libelleRelier)
                        .font(.subheadline.weight(.semibold))
                        .underline()
                        .foregroundStyle(palette.encre)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("liste.relier")
                .accessibilityHidden(cachee)
            }
        }
        .padding(.bottom, Jetons.Espacements.space4)
    }

    /// LIS-09 : le bouton de scan de l'en-tête, fond `surface` et contour `bordure` (README, Couleurs).
    private var boutonScan: some View {
        Button {
            envoyer(CarnetIntentionOuvrirScan.shared)
        } label: {
            Image(systemName: "barcode.viewfinder")
                .font(.title3.weight(.semibold))
                .foregroundStyle(palette.encre)
                .frame(width: 44, height: 44)
                .background(palette.surface, in: Circle())
                .overlay(Circle().strokeBorder(palette.bordure, lineWidth: 1))
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Scanner un code-barres")
        .accessibilityIdentifier("produits.scanner")
        .accessibilityHidden(cachee)
    }

    private func bouton(_ ligne: LigneListe) -> some View {
        Button {
            envoyer(CarnetIntentionOuvrir(entite: entite, id: ligne.id))
        } label: {
            HStack(spacing: 12) {
                if entite == .produit {
                    VignetteProduit(chemin: ligne.photo, palette: palette)
                } else {
                    Image(systemName: symbole(ligne.source))
                        .foregroundStyle(palette.encreDouce)
                        .frame(width: 52, height: 52)
                        .background(palette.vignette, in: RoundedRectangle(cornerRadius: 12))
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(verbatim: ligne.nom)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.encre)
                    if let sousTitre = ligne.sousTitre {
                        Text(verbatim: sousTitre)
                            .font(.footnote)
                            .foregroundStyle(palette.encreDouce)
                    }
                }
                // Sans limite de lignes : en grande taille de texte, un nom coupé n'est plus lisible en entier
                // (audit d'accessibilité, « Text clipped », run 51281351754).
                .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                PastilleNote(note: ligne.note, palette: palette)
            }
            .padding(.vertical, Jetons.Espacements.space2)
            .frame(minHeight: 76)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        // Filet gravé : `bordure`, doublé juste en dessous de `separateur` (README, Couleurs).
        .overlay(alignment: .bottom) {
            VStack(spacing: 0) {
                palette.bordure.frame(height: 1)
                palette.separateur.frame(height: 1)
            }
        }
        // Un seul élément : nom, sous-titre, puis le libellé de la note (LIS-02, LIS-03).
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isButton)
        .accessibilityLabel([ligne.nom, ligne.sousTitre, ligne.libelleNote].compactMap { $0 }.joined(separator: ", "))
        .accessibilityIdentifier(entite == .produit ? "produits.ligne" : "recettes.ligne")
        .accessibilityHidden(cachee)
    }

    private func symbole(_ source: TypeSource?) -> String {
        switch source {
        case .insta: "link"
        case .adaptee: "arrow.left.arrow.right"
        default: "book.closed"
        }
    }
}

/// LIS-02, LIS-03 : 36 px, icône seule ; « À noter » en pointillés. Le nom accessible est sur la ligne.
private struct PastilleNote: View {
    let note: Note?
    let palette: Palette

    var body: some View {
        Image(systemName: note?.symbole ?? "clock")
            .font(.system(size: 16, weight: .semibold))
            .foregroundStyle(note == nil ? palette.encre : palette.encreSurCouleur)
            .frame(width: 36, height: 36)
            .background(note?.couleur(palette) ?? palette.surface, in: Circle())
            .overlay {
                if note == nil {
                    Circle().strokeBorder(palette.encreDouce, style: StrokeStyle(lineWidth: 1.5, dash: [3, 3]))
                }
            }
    }
}

extension Note {
    /// Étoile, coche, croix (README, Iconographie).
    var symbole: String {
        switch self {
        case .extra: "star"
        case .bon: "checkmark"
        case .pasBon: "xmark"
        }
    }

    func couleur(_ palette: Palette) -> Color {
        switch self {
        case .extra: palette.noteSuper
        case .bon: palette.noteBon
        case .pasBon: palette.notePasBon
        }
    }
}
