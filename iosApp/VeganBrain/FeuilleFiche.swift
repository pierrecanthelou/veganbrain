import SwiftUI
@preconcurrency import Partage

/// Fiche produit ou recette (README, Fiches), comme FeuilleFiche.kt : une feuille à 72 px du haut, le
/// bouton principal fixe en bas. Feuille dessinée ici et non `.sheet` : un glissement vers le bas doit
/// pouvoir ouvrir « Abandonner les modifications ? » (FPR-11), ce que `.sheet` ne signale pas.
struct FeuilleFiche: View {
    let feuille: Feuille
    let palette: Palette
    let envoyer: (CarnetIntention) -> Void

    var body: some View {
        VStack(spacing: 0) {
            barre
            ScrollView {
                VStack(alignment: .leading, spacing: Jetons.Espacements.space3) {
                    Text(verbatim: feuille.titre)
                        .font(.title2.bold())
                        .foregroundStyle(palette.encre)
                        .accessibilityAddTraits(.isHeader)
                    switch feuille.entite {
                    case .produit: champsProduit
                    case .recette: champsRecette
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, Jetons.Espacements.space4)
                .padding(.vertical, Jetons.Espacements.space2)
            }
            BoutonPlein(
                libelle: feuille.bouton,
                fond: feuille.entite == .produit ? palette.potiron : palette.violette,
                texte: palette.encreSurCouleur,
                palette: palette,
                actif: feuille.valide
            ) { envoyer(CarnetIntentionValider.shared) }
                .accessibilityIdentifier("fiche.valider")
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

    private var barre: some View {
        HStack {
            if feuille.peutSupprimer {
                Button {
                    envoyer(CarnetIntentionSupprimer.shared)
                } label: {
                    Label("Supprimer", systemImage: "trash")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.danger)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityIdentifier("fiche.supprimer")
            }
            Spacer()
            Button {
                envoyer(CarnetIntentionFermer.shared)
            } label: {
                Image(systemName: "xmark")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(palette.encre)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("Fermer")
            .accessibilityIdentifier("fiche.fermer")
        }
        .buttonStyle(.plain)
        .padding(.horizontal, Jetons.Espacements.space3)
        .padding(.top, Jetons.Espacements.space2)
        .overlay(alignment: .top) {
            Capsule().fill(palette.poignee)
                .frame(width: 36, height: 5)
                .padding(.top, Jetons.Espacements.space2)
                .accessibilityHidden(true)
        }
        .contentShape(Rectangle())
        // FPR-11 : glisser la feuille vers le bas suit la règle de « Fermer ».
        .gesture(DragGesture(minimumDistance: 20).onEnded { geste in
            if geste.translation.height > 80 { envoyer(CarnetIntentionFermer.shared) }
        })
    }

    @ViewBuilder private var champsProduit: some View {
        Champ(libelle: "Nom du produit", aide: "Ce qui est écrit sur l'emballage", identifiant: "fiche.nom", palette: palette,
              texte: lier(feuille.saisie.nom) { CarnetIntentionChangerNom(texte: $0) })
        Champ(libelle: "Marque", aide: "Marque", identifiant: "fiche.marque", palette: palette,
              texte: lier(feuille.saisie.marque) { CarnetIntentionChangerMarque(texte: $0) })
        choixNote
        Champ(libelle: "Notre avis", aide: "Goût, texture, à racheter ou non…", identifiant: "fiche.avis", palette: palette,
              long: true, texte: lier(feuille.saisie.avis) { CarnetIntentionChangerAvis(texte: $0) })
    }

    @ViewBuilder private var champsRecette: some View {
        Champ(libelle: "Nom de la recette", aide: "Nom de la recette", identifiant: "fiche.nom", palette: palette,
              texte: lier(feuille.saisie.nom) { CarnetIntentionChangerNom(texte: $0) })
        GroupeDeChoix(titre: "D'où vient-elle ?", palette: palette) {
            ForEach([TypeSource.insta, .livre, .adaptee], id: \.code) { type in
                Option(libelle: type.libelle, symbole: nil, choisie: feuille.saisie.source?.type == type,
                       fond: palette.menthe, palette: palette) { envoyer(CarnetIntentionChoisirSource(type: type)) }
                    .accessibilityIdentifier("fiche.source-\(type.code)")
            }
        }
        Champ(libelle: "Nos ajustements", aide: "Ce qu'on a remplacé ou changé", identifiant: "fiche.ajustements",
              palette: palette, long: true,
              texte: lier(feuille.saisie.ajustements) { CarnetIntentionChangerAjustements(texte: $0) })
        choixNote
    }

    private var choixNote: some View {
        GroupeDeChoix(titre: "Notre note", palette: palette) {
            ForEach([Note.pasBon, .bon, .extra], id: \.code) { note in
                Option(libelle: note.libelle, symbole: note.symbole, choisie: feuille.saisie.note == note,
                       fond: note.couleur(palette), palette: palette) { envoyer(CarnetIntentionChoisirNote(note: note)) }
                    .accessibilityIdentifier("fiche.note-\(note.code.replacingOccurrences(of: "_", with: "-"))")
            }
        }
    }

    private func lier(_ valeur: String, _ intention: @escaping @Sendable (String) -> CarnetIntention) -> Binding<String> {
        Binding(get: { valeur }, set: { envoyer(intention($0)) })
    }
}

private struct Champ: View {
    let libelle: String
    let aide: String
    let identifiant: String
    let palette: Palette
    var long = false
    @Binding var texte: String
    @FocusState private var focus: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space1) {
            Text(verbatim: libelle)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(palette.encre)
                .accessibilityHidden(true) // porté par le champ
            TextField(
                libelle,
                text: $texte,
                prompt: Text(verbatim: aide).foregroundStyle(palette.encreDouce),
                axis: long ? .vertical : .horizontal
            )
            .lineLimit(long ? 3...10 : 1...1)
            .font(.subheadline)
            .foregroundStyle(palette.encre)
            .focused($focus)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .frame(minHeight: 48)
            .background(palette.surface, in: RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.bordure, lineWidth: 1))
            .contentShape(Rectangle())
            .onTapGesture { focus = true } // les marges font partie du champ
            // Contour de focus de 2 px, détaché de 2 px (A11-04).
            .padding(4)
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(focus ? palette.encreDouce : .clear, lineWidth: 2))
            .accessibilityLabel(libelle)
            .accessibilityIdentifier(identifiant)
        }
    }
}

/// Choix côte à côte, ou l'un sous l'autre aux tailles de texte d'accessibilité (A11-06).
private struct GroupeDeChoix<Contenu: View>: View {
    let titre: String
    let palette: Palette
    @ViewBuilder let contenu: () -> Contenu
    @Environment(\.dynamicTypeSize) private var taille

    var body: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space2) {
            Text(verbatim: titre)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(palette.encre)
            let disposition = taille >= .xxxLarge
                ? AnyLayout(VStackLayout(spacing: Jetons.Espacements.space2))
                : AnyLayout(HStackLayout(spacing: Jetons.Espacements.space2))
            disposition { contenu() }
        }
    }
}

/// Au repos : fond `repos`, sans contour. Choisie : fond plein et contour collé de 2 px `encre` (A11-11).
private struct Option: View {
    let libelle: String
    let symbole: String?
    let choisie: Bool
    let fond: Color
    let palette: Palette
    let choisir: () -> Void

    var body: some View {
        Button(action: choisir) {
            VStack(spacing: 4) {
                if let symbole { Image(systemName: symbole).accessibilityHidden(true) }
                Text(verbatim: libelle)
            }
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(choisie ? palette.encreSurCouleur : palette.encreDouce)
            .frame(maxWidth: .infinity, minHeight: symbole == nil ? 48 : 68)
            .background(choisie ? fond : palette.repos, in: RoundedRectangle(cornerRadius: 12))
            .overlay {
                if choisie { RoundedRectangle(cornerRadius: 12).strokeBorder(palette.encre, lineWidth: 2) }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(libelle)
        .accessibilityAddTraits(choisie ? .isSelected : [])
    }
}

/// Grisé (FPR-06, RCT-02) : fond `repos`, texte `encre-douce`, annoncé comme désactivé.
private struct BoutonPlein: View {
    let libelle: String
    let fond: Color
    let texte: Color
    let palette: Palette
    var actif = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(verbatim: libelle)
                .font(.callout.weight(.semibold))
                .foregroundStyle(actif ? texte : palette.encreDouce)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(actif ? fond : palette.repos, in: RoundedRectangle(cornerRadius: 12))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!actif)
    }
}

/// Boîte modale, nommée par son titre et décrite par son texte (A11-07).
struct BoiteConfirmation: View {
    let boite: Boite
    let palette: Palette
    let envoyer: (CarnetIntention) -> Void
    @AccessibilityFocusState private var surLeTitre: Bool
    @Environment(\.colorScheme) private var apparence

    private var suppression: Bool { boite.type == .suppression }

    var body: some View {
        ViewThatFits(in: .vertical) {
            contenu
            ScrollView { contenu }
        }
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 24))
        // En sombre seulement : l'ombre ne se voit plus sur le voile (README, Danger).
        .overlay(RoundedRectangle(cornerRadius: 24).strokeBorder(apparence == .dark ? palette.bordure : .clear, lineWidth: 1))
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(palette.voile.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
        .onAppear { surLeTitre = true }
    }

    private var contenu: some View {
        VStack(spacing: 12) {
            if suppression {
                Image(systemName: "trash")
                    .font(.title2)
                    .foregroundStyle(palette.danger)
                    .frame(width: 56, height: 56)
                    .background(palette.dangerClair, in: Circle())
                    .accessibilityHidden(true)
            }
            Text(verbatim: boite.titre)
                .font(.title2.bold())
                .accessibilityAddTraits(.isHeader)
                .accessibilityFocused($surLeTitre)
            texte.font(.subheadline)
            HStack(spacing: Jetons.Espacements.space2) {
                BoutonPlein(libelle: boite.annuler, fond: palette.repos, texte: palette.encre, palette: palette) {
                    envoyer(CarnetIntentionFermerBoite.shared)
                }
                .accessibilityIdentifier(suppression ? "confirmation.annuler" : "abandon.continuer")
                BoutonPlein(
                    libelle: boite.confirmer,
                    fond: suppression ? palette.danger : palette.menthe,
                    texte: suppression ? palette.surface : palette.encreSurCouleur,
                    palette: palette
                ) { envoyer(CarnetIntentionConfirmer.shared) }
                    .accessibilityIdentifier(suppression ? "confirmation.supprimer" : "abandon.abandonner")
            }
        }
        .multilineTextAlignment(.center)
        .foregroundStyle(palette.encre)
        .padding(Jetons.Espacements.space4)
    }

    private var texte: Text {
        guard let nom = boite.nom else { return Text(verbatim: boite.texte) }
        return Text("\(Text(verbatim: "\(nom).").bold()) \(Text(verbatim: boite.texte))")
    }
}
