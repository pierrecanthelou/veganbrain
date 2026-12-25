import SwiftUI
@preconcurrency import Partage

/// Fiche produit ou recette (README, Fiches), comme FeuilleFiche.kt : une feuille à 72 px du haut, le
/// bouton principal fixe en bas. Feuille dessinée ici et non `.sheet` : un glissement vers le bas doit
/// pouvoir ouvrir « Abandonner les modifications ? » (FPR-11), ce que `.sheet` ne signale pas.
struct FeuilleFiche: View {
    let feuille: Feuille
    let palette: Palette
    /// La saisie telle que le présentateur la tient à l'instant, absente une fois la fiche fermée.
    let saisieActuelle: () -> Saisie?
    let envoyer: (CarnetIntention) -> Void
    /// De combien le contenu est tiré sous son début ; 0 tant qu'il défile normalement.
    @State private var tirage: CGFloat = 0

    /// Opaque sur demande d'AccessibiliteUITests, comme celui de BoiteConfirmation : le bord de la fiche coupait
    /// « Non synchronisé » sur la liste des recettes, et l'audit signalait ce texte à demi visible, retiré exprès
    /// de l'arbre, sans désigner d'élément (run 51698156046, capture jointe).
    private var voileFiche: Color {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-voileOpaque") { return palette.fond }
        #endif
        return palette.voileFiche
    }
    @Environment(\.colorScheme) private var apparence

    /// Sous une boîte ouverte, la fiche sort de l'arbre d'accessibilité : le masquage du conteneur atteint ce qui
    /// défile. Il n'atteint pas la barre et le bouton du bas : leurs boutons y sont remplacés par leur dessin (`BoutonDeZone`).
    private var cachee: Bool { feuille.boite != nil }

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
                .onGeometryChange(for: CGFloat.self) { max(0, $0.frame(in: .scrollView).minY) } action: { tirage = $0 }
            }
            .scrollBounceBehavior(.always) // une fiche courte se tire aussi
            // Le contenu défile sous le même geste : il ne ferme que tiré au-delà de son début, jamais en
            // remontant dans la fiche ou dans un avis long.
            .simultaneousGesture(glissement { tirage > 40 })
            BoutonDeZone(dessinSeul: cachee, identifiant: "fiche.valider", actif: feuille.valide) {
                envoyer(CarnetIntentionValider.shared)
            } dessin: {
                DessinBoutonPlein(
                    libelle: feuille.bouton,
                    fond: feuille.entite == .produit ? palette.potiron : palette.violette,
                    texte: palette.encreSurCouleur,
                    palette: palette,
                    actif: feuille.valide
                )
            }
            .padding(.horizontal, Jetons.Espacements.space4)
            .padding(.vertical, Jetons.Espacements.space2)
            // Prioritaire : un glissement commencé sur le bouton n'enregistre pas la fiche.
            .highPriorityGesture(glissement())
        }
        .background {
            UnevenRoundedRectangle(topLeadingRadius: 28, topTrailingRadius: 28)
                .fill(palette.fond)
                .ignoresSafeArea(edges: .bottom)
        }
        .padding(.top, 72)
        .background(voileFiche.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
        .accessibilityHidden(cachee)
    }

    private var barre: some View {
        HStack {
            if feuille.peutSupprimer {
                BoutonDeZone(dessinSeul: cachee, identifiant: "fiche.supprimer") {
                    envoyer(CarnetIntentionSupprimer.shared)
                } dessin: {
                    Label("Supprimer", systemImage: "trash")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.danger)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
            }
            Spacer()
            BoutonDeZone(dessinSeul: cachee, identifiant: "fiche.fermer", nom: "Fermer") {
                envoyer(CarnetIntentionFermer.shared)
            } dessin: {
                Image(systemName: "xmark")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(palette.encre)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
        }
        .padding(.horizontal, Jetons.Espacements.space3)
        .padding(.top, Jetons.Espacements.space2)
        .overlay(alignment: .top) {
            Capsule().fill(palette.poignee)
                .frame(width: 36, height: 5)
                .padding(.top, Jetons.Espacements.space2)
                .accessibilityHidden(true)
        }
        // Toute la barre se glisse. La forme est posée sur un fond : sur la pile elle-même, elle étendait le
        // cadre d'accessibilité de « Fermer » à toute la barre, et le toucher au centre tombait à côté.
        .background { Color.clear.contentShape(Rectangle()) }
        .gesture(glissement())
    }

    /// FPR-11 : glisser la feuille vers le bas, d'où que parte le doigt, suit la règle de « Fermer ».
    private func glissement(si permis: @escaping () -> Bool = { true }) -> some Gesture {
        DragGesture(minimumDistance: 20).onEnded { geste in
            if geste.translation.height > 80, permis() { envoyer(CarnetIntentionFermer.shared) }
        }
    }

    /// FPR-01 : photo, nom, marque et catégorie, note, avis, lieu d'achat.
    @ViewBuilder private var champsProduit: some View {
        if let encart = feuille.encart { encartScan(encart) }
        PhotoDeLaFiche(feuille: feuille, palette: palette, envoyer: envoyer)
        Champ(libelle: "Nom du produit", aide: "Ce qui est écrit sur l'emballage", identifiant: "fiche.nom", palette: palette,
              texte: lier({ $0.nom }) { CarnetIntentionChangerNom(texte: $0) })
        Champ(libelle: "Marque", aide: "Marque", identifiant: "fiche.marque", palette: palette,
              texte: lier({ $0.marque }) { CarnetIntentionChangerMarque(texte: $0) })
        Champ(libelle: "Catégorie", aide: "Rayon ou type de produit", identifiant: "fiche.categorie", palette: palette,
              texte: lier({ $0.categorie }) { CarnetIntentionChangerCategorie(texte: $0) })
        choixNote
        Champ(libelle: "Notre avis", aide: "Goût, texture, à racheter ou non…", identifiant: "fiche.avis", palette: palette,
              long: true, texte: lier({ $0.avis }) { CarnetIntentionChangerAvis(texte: $0) })
        Champ(libelle: "Lieu d'achat", aide: "Magasin ou marché", identifiant: "fiche.lieu-achat", palette: palette,
              texte: lier({ $0.lieuAchat }) { CarnetIntentionChangerLieuAchat(texte: $0) })
        // FPR-13 : sur la fiche d'un produit prérempli, sans l'encart du scan, le lien seul.
        if feuille.encart == nil, let lien = feuille.lienOdbl { lienOdbl(lien, couleur: palette.encre) }
    }

    /// SCN-07, SCN-09 : encart `encart-scan`, texte `encre-sur-couleur` en clair et `encre` en sombre (README, Couleurs).
    private func encartScan(_ texte: String) -> some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space1) {
            Text(verbatim: texte)
                .font(.subheadline)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("fiche.encart")
            if let lien = feuille.lienOdbl { lienOdbl(lien, couleur: couleurEncart) }
        }
        .foregroundStyle(couleurEncart)
        .padding(Jetons.Espacements.space3)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.encartScan, in: RoundedRectangle(cornerRadius: 12))
    }

    private var couleurEncart: Color { apparence == .dark ? palette.encre : palette.encreSurCouleur }

    /// FPR-13 : la page du produit sur Open Food Facts, en français. La couleur est posée sur le texte : celle d'un
    /// `Link` serait la teinte d'accent.
    @ViewBuilder private func lienOdbl(_ adresse: String, couleur: Color) -> some View {
        if let url = URL(string: adresse) {
            Link(destination: url) {
                Text(verbatim: feuille.libelleOdbl)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(couleur)
                    .underline()
                    .frame(minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .accessibilityIdentifier("fiche.odbl")
        }
    }

    @ViewBuilder private var champsRecette: some View {
        Champ(libelle: "Nom de la recette", aide: "Nom de la recette", identifiant: "fiche.nom", palette: palette,
              texte: lier({ $0.nom }) { CarnetIntentionChangerNom(texte: $0) })
        GroupeDeChoix(titre: "D'où vient-elle ?", palette: palette) {
            ForEach([TypeSource.insta, .livre, .adaptee], id: \.code) { type in
                Option(libelle: type.libelle, symbole: nil, choisie: feuille.saisie.source?.type == type,
                       fond: palette.menthe, palette: palette) { envoyer(CarnetIntentionChoisirSource(type: type)) }
                    .accessibilityIdentifier("fiche.source-\(type.code)")
            }
        }
        Champ(libelle: "Nos ajustements", aide: "Ce qu'on a remplacé ou changé", identifiant: "fiche.ajustements",
              palette: palette, long: true,
              texte: lier({ $0.ajustements }) { CarnetIntentionChangerAjustements(texte: $0) })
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

    /// Lit la saisie du présentateur, et non celle du dernier rendu : quand la frappe va plus vite que les
    /// rendus, « Retour » remettait dans le champ ce texte périmé, sans les dernières lettres tapées.
    private func lier(
        _ lire: @escaping @Sendable (Saisie) -> String,
        _ intention: @escaping @Sendable (String) -> CarnetIntention
    ) -> Binding<String> {
        Binding(get: { lire(saisieActuelle() ?? feuille.saisie) }, set: { envoyer(intention($0)) })
    }
}

/// Un bouton hors d'un `ScrollView`, ou son seul dessin quand une boîte le recouvre.
///
/// `.accessibilityHidden` ne suffit pas : XCUITest y trouvait encore les boutons, que le masquage soit posé sur le
/// conteneur (runs 50527752146 et 50606581943), sur chaque bouton (run 50641358447) ou sur une vue UIKit qui les
/// contient (run 50656418633, qui coupait aussi leurs textes). Un bouton absent de la vue ne peut plus être lu.
struct BoutonDeZone<Dessin: View>: View {
    let dessinSeul: Bool
    let identifiant: String
    var nom: String?
    var actif = true
    let action: () -> Void
    @ViewBuilder let dessin: () -> Dessin

    var body: some View {
        if dessinSeul {
            dessin().accessibilityHidden(true)
        } else if let nom {
            bouton.accessibilityLabel(nom)
        } else {
            bouton
        }
    }

    private var bouton: some View {
        Button(action: action, label: dessin)
            .buttonStyle(SansAttenuation())
            .disabled(!actif)
            .accessibilityIdentifier(identifiant)
    }
}

struct Champ: View {
    let libelle: String
    let aide: String
    let identifiant: String
    let palette: Palette
    var long = false
    @Binding var texte: String
    @FocusState private var focus: Bool
    @Environment(\.dynamicTypeSize) private var tailleTexte

    var body: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space1) {
            Text(verbatim: libelle)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(palette.encre)
                .accessibilityHidden(true) // porté par le champ
            ZStack(alignment: .topLeading) {
                // Aide dessinée ici et non en `prompt`, qui ne passe pas à la ligne : coupée en grande
                // taille de texte (A11-06).
                if texte.isEmpty {
                    marges(Text(verbatim: aide).fixedSize(horizontal: false, vertical: true))
                        .foregroundStyle(palette.encreDouce)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true) // lue comme indication du champ
                }
                // Toujours sur l'axe vertical : sur une seule ligne, un nom rempli par Open Food Facts était coupé en
                // grande taille de texte (audit du run 51683568962). Un champ court ne garde pas de retour à la
                // ligne : Retour referme le clavier, comme avant.
                marges(
                    TextField(libelle, text: saisie, prompt: Text(verbatim: ""), axis: .vertical)
                        .lineLimit(long ? 3...10 : 1...5)
                        .focused($focus)
                        .onSubmit { focus = false }
                        // Refait quand la taille du texte change : agrandi puis réduit, le champ gardait sa grande
                        // hauteur (vidéo du run 51828542878). Le texte saisi vit dans le présentateur ; seul le focus se perd.
                        .id(tailleTexte)
                )
                .foregroundStyle(palette.encre)
                .contentShape(Rectangle())
                .onTapGesture { focus = true } // les marges font partie du champ
                .accessibilityLabel(libelle)
                .accessibilityHint(aide == libelle ? "" : aide)
                .accessibilityIdentifier(identifiant)
            }
            .font(.subheadline)
            .background(palette.surface, in: RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.contourChamp, lineWidth: 1))
            // Contour de focus de 2 px, détaché de 2 px (A11-04).
            .padding(4)
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(focus ? palette.encreDouce : .clear, lineWidth: 2))
        }
    }

    private var saisie: Binding<String> {
        Binding(get: { texte }, set: { nouveau in
            if !long && nouveau.contains("\n") {
                texte = nouveau.replacingOccurrences(of: "\n", with: "")
                focus = false
            } else {
                texte = nouveau
            }
        })
    }

    /// Mêmes marges pour le texte et pour l'aide, qui se superposent.
    private func marges(_ contenu: some View) -> some View {
        contenu
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, minHeight: 48, alignment: long ? .topLeading : .leading)
    }
}

/// Côte à côte, ou l'un sous l'autre en grande taille de texte (A11-06).
struct CoteACoteOuEmpile<Contenu: View>: View {
    @ViewBuilder let contenu: () -> Contenu
    @Environment(\.dynamicTypeSize) private var taille

    var body: some View {
        let disposition = taille >= .xxxLarge
            ? AnyLayout(VStackLayout(spacing: Jetons.Espacements.space2))
            : AnyLayout(HStackLayout(spacing: Jetons.Espacements.space2))
        disposition { contenu() }
    }
}

private struct GroupeDeChoix<Contenu: View>: View {
    let titre: String
    let palette: Palette
    @ViewBuilder let contenu: () -> Contenu

    var body: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space2) {
            Text(verbatim: titre)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(palette.encre)
            CoteACoteOuEmpile { contenu() }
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
struct BoutonPlein: View {
    let libelle: String
    let fond: Color
    let texte: Color
    let palette: Palette
    var actif = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            DessinBoutonPlein(libelle: libelle, fond: fond, texte: texte, palette: palette, actif: actif)
        }
        .buttonStyle(SansAttenuation())
        .disabled(!actif)
    }
}

struct DessinBoutonPlein: View {
    let libelle: String
    let fond: Color
    let texte: Color
    let palette: Palette
    var actif = true

    var body: some View {
        Text(verbatim: libelle)
            .font(.callout.weight(.semibold))
            .foregroundStyle(actif ? texte : palette.encreDouce)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(actif ? fond : palette.repos, in: RoundedRectangle(cornerRadius: 12))
            .contentShape(Rectangle())
    }
}

/// `.plain` pâlit un bouton désactivé : le texte grisé passait sous 4,5:1 (A11-01).
private struct SansAttenuation: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.opacity(configuration.isPressed ? 0.75 : 1)
    }
}

/// Boîte modale, nommée par son titre et décrite par son texte (A11-07).
struct BoiteConfirmation: View {
    let boite: Boite
    let palette: Palette
    let envoyer: (CarnetIntention) -> Void
    @State private var hauteur: CGFloat = 0
    @AccessibilityFocusState private var surLeTitre: Bool
    @Environment(\.colorScheme) private var apparence

    private var suppression: Bool { boite.type == .suppression }

    /// Opaque sur demande d'AccessibiliteUITests, dans le seul build de debug : à travers le voile, l'audit
    /// signale les textes de la fiche, masqués exprès, sans dire lesquels.
    private var voile: Color {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-voileOpaque") { return palette.fond }
        #endif
        return palette.voile
    }

    var body: some View {
        // Aussi haute que son contenu, et défilante s'il dépasse l'écran. Pas de `ViewThatFits` : il change de
        // vue quand le texte grandit, et l'audit signale alors des textes qui ne suivent pas Dynamic Type.
        ScrollView {
            contenu.onGeometryChange(for: CGFloat.self) { $0.size.height } action: { hauteur = $0 }
        }
        .scrollBounceBehavior(.basedOnSize)
        .frame(maxHeight: hauteur)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 24))
        // En sombre seulement : l'ombre ne se voit plus sur le voile (README, Danger).
        .overlay(RoundedRectangle(cornerRadius: 24).strokeBorder(apparence == .dark ? palette.bordure : .clear, lineWidth: 1))
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(voile.ignoresSafeArea())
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
            CoteACoteOuEmpile {
                BoutonPlein(libelle: boite.annuler, fond: palette.repos, texte: palette.encre, palette: palette) {
                    envoyer(CarnetIntentionFermerBoite.shared)
                }
                .accessibilityIdentifier(suppression ? "confirmation.annuler" : "abandon.continuer")
                BoutonPlein(
                    libelle: boite.confirmer,
                    fond: palette.danger, // les deux font perdre quelque chose (README, Danger)
                    texte: palette.surface,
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
