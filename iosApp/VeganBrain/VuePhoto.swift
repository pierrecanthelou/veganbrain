import Accessibility
@preconcurrency import AVFoundation
import ImageIO
import PhotosUI
import SwiftUI
@preconcurrency import Partage

/// La photo de la fiche produit (FPR-09, FPR-10) : une zone en pointillés tant qu'il n'y en a pas, sinon un bloc de
/// 150 px et « Changer la photo ».
struct PhotoDeLaFiche: View {
    let feuille: Feuille
    let palette: Palette
    let envoyer: (CarnetIntention) -> Void
    @State private var appareilOuvert = false
    @State private var choixOuvert = false
    @State private var choisie: PhotosPickerItem?
    @State private var refus: Refus?
    @Environment(\.openURL) private var ouvrir
    @Environment(\.scenePhase) private var phase

    private enum Refus { case camera, appareilAbsent }

    var body: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space2) {
            if feuille.aUnePhoto { bloc } else { zoneVide }
            if feuille.photoEnCours {
                HStack(spacing: Jetons.Espacements.space2) {
                    ProgressView()
                    Text(verbatim: "Préparation de la photo…")
                        .font(.subheadline)
                        .foregroundStyle(palette.encre)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .accessibilityElement(children: .combine)
            }
            if let mention = feuille.mentionPhoto {
                Text(verbatim: mention)
                    .font(.footnote)
                    .foregroundStyle(palette.encreDouce)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("fiche.mention-photo")
            }
            if let message = feuille.messagePhoto { annonce(message, identifiant: "fiche.photo-message") }
            switch refus {
            case .camera: cameraRefusee
            case .appareilAbsent:
                annonce("L'appareil photo n'est pas disponible sur ce téléphone.", identifiant: "fiche.photo-refus")
            case nil: EmptyView()
            }
        }
        .fullScreenCover(isPresented: $appareilOuvert) {
            AppareilPhoto { image in
                appareilOuvert = false
                if let image { charger { await enJpeg(image) } }
            }
            .ignoresSafeArea()
        }
        .photosPicker(isPresented: $choixOuvert, selection: $choisie, matching: .images)
        .onChange(of: choisie) { _, element in
            guard let element else { return }
            choisie = nil // la même photo peut se choisir deux fois de suite
            charger { try? await element.loadTransferable(type: Data.self) }
        }
        // De retour des réglages, l'autorisation a pu changer.
        .onChange(of: phase) { _, nouvelle in
            guard nouvelle == .active, refus == .camera else { return }
            if AVCaptureDevice.authorizationStatus(for: .video) == .authorized { refus = nil }
        }
    }

    // MARK: Dessin

    private var zoneVide: some View {
        VStack(spacing: 10) {
            Image(systemName: "photo")
                .font(.system(size: 28))
                .foregroundStyle(palette.encreDouce)
                .accessibilityHidden(true)
            Text(verbatim: "Aucune photo pour l'instant")
                .font(.subheadline)
                .foregroundStyle(palette.encreDouce)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
            CoteACoteOuEmpile {
                Button(action: prendre) {
                    DessinBoutonPhoto(
                        libelle: "Prendre une photo", symbole: "camera", fond: palette.menthe, texte: palette.encreSurCouleur
                    )
                }
                .accessibilityIdentifier("fiche.photo-prendre")
                Button(action: choisir) {
                    DessinBoutonPhoto(libelle: "Choisir", symbole: "photo", fond: palette.repos, texte: palette.encre)
                }
                .accessibilityIdentifier("fiche.photo-choisir")
            }
            .buttonStyle(.plain)
        }
        .padding(.vertical, 16)
        .padding(.horizontal, 12)
        .frame(maxWidth: .infinity)
        .background(palette.surface.opacity(0.5), in: RoundedRectangle(cornerRadius: 16))
        .overlay {
            RoundedRectangle(cornerRadius: 16)
                .strokeBorder(palette.noteSuper, style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
                .accessibilityHidden(true)
        }
    }

    private var bloc: some View {
        ZStack(alignment: .bottomTrailing) {
            ImageReduite(origine: origine, pixels: 1_600, taille: 28, palette: palette)
                .frame(maxWidth: .infinity, minHeight: 150, maxHeight: 150)
                .clipShape(RoundedRectangle(cornerRadius: 16))
                .accessibilityElement(children: .ignore)
                .accessibilityAddTraits(.isImage)
                .accessibilityLabel(origine == nil ? "Photo pas encore reçue" : "Photo du produit")
                .accessibilityIdentifier("fiche.photo")
            Menu {
                Button(action: prendre) { Label("Prendre une photo", systemImage: "camera") }
                Button(action: choisir) { Label("Choisir", systemImage: "photo") }
            } label: {
                DessinBoutonPhoto(libelle: "Changer la photo", symbole: "camera", fond: palette.surface, texte: palette.encre)
            }
            .buttonStyle(.plain)
            .shadow(color: .black.opacity(0.2), radius: 4, y: 2)
            .padding(10)
            .accessibilityIdentifier("fiche.photo-changer")
        }
    }

    /// La photo choisie passe devant celle de la fiche.
    private var origine: ImageReduite.Origine? {
        if let nouvelle = feuille.photoNouvelle {
            return ImageReduite.Origine(cle: nouvelle.cle) { donneesDe(photo: nouvelle) }
        }
        return feuille.photo?.chemin.map { ImageReduite.Origine(chemin: $0) }
    }

    /// A11-12 : annoncé à son apparition, sans déplacer le focus.
    private func annonce(_ message: String, identifiant: String) -> some View {
        Text(verbatim: message)
            .font(.footnote)
            .foregroundStyle(palette.encre)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityIdentifier(identifiant)
            .onAppear { AccessibilityNotification.Announcement(message).post() }
    }

    /// Comme SCN-12 pour le scan : pourquoi la caméra sert, et le chemin des réglages. « Choisir » reste possible.
    private var cameraRefusee: some View {
        VStack(alignment: .leading, spacing: 0) {
            annonce("La caméra n'est pas autorisée. Vous pouvez l'autoriser dans les réglages, ou choisir une photo déjà prise.",
                    identifiant: "fiche.photo-refus")
            Button {
                if let reglages = URL(string: UIApplication.openSettingsURLString) { ouvrir(reglages) }
            } label: {
                Text(verbatim: "Ouvrir les réglages")
                    .font(.subheadline.weight(.semibold))
                    .underline()
                    .foregroundStyle(palette.encre)
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("fiche.photo-reglages")
        }
    }

    // MARK: Actions

    private func choisir() {
        refus = nil
        choixOuvert = true
    }

    private func prendre() {
        refus = nil
        Task {
            var autorisation = AVCaptureDevice.authorizationStatus(for: .video)
            // Le simulateur n'a pas d'appareil photo : le build de test rend une image dessinée, sauf caméra refusée.
            if BuildDeTest.actif, autorisation != .denied {
                charger { await enJpeg(photoSimulee()) }
                return
            }
            if autorisation == .notDetermined {
                _ = await AVCaptureDevice.requestAccess(for: .video)
                autorisation = AVCaptureDevice.authorizationStatus(for: .video)
            }
            if autorisation != .authorized {
                refus = .camera
            } else if UIImagePickerController.isSourceTypeAvailable(.camera) {
                appareilOuvert = true
            } else {
                refus = .appareilAbsent
            }
        }
    }

    /// La fiche attend la photo dès le choix : une photo restée dans iCloud met du temps à venir. Vide si rien n'arrive :
    /// le présentateur le dit.
    private func charger(_ lire: @escaping @MainActor () async -> Data?) {
        let choix = UUID().uuidString
        envoyer(CarnetIntentionAttendrePhoto(choix: choix))
        Task {
            let donnees = await lire() ?? Data()
            envoyer(CarnetIntentionChoisirPhoto(choix: choix, octets: octetsDe(donnees: donnees)))
        }
    }
}

/// Icône et texte, dans une pilule de 44 px au moins.
private struct DessinBoutonPhoto: View {
    let libelle: String
    let symbole: String
    let fond: Color
    let texte: Color

    var body: some View {
        HStack(spacing: 6) {
            Image(systemName: symbole).accessibilityHidden(true)
            Text(verbatim: libelle).fixedSize(horizontal: false, vertical: true)
        }
        .font(.subheadline.weight(.semibold))
        .foregroundStyle(texte)
        .padding(.horizontal, 14)
        .padding(.vertical, 6)
        .frame(minHeight: 44)
        .background(fond, in: RoundedRectangle(cornerRadius: 22))
        .contentShape(RoundedRectangle(cornerRadius: 22))
    }
}

/// Hors du fil principal : encoder 12 Mpx prend un moment. Presque sans perte, l'app réduit ensuite (SYN-12).
private func enJpeg(_ image: UIImage) async -> Data? {
    await Task.detached { image.jpegData(compressionQuality: 0.95) }.value
}

/// Plus grande que la limite de SYN-12, pour que la réduction serve aussi sous les tests.
@MainActor private func photoSimulee() -> UIImage {
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    let taille = CGSize(width: 2_400, height: 1_800)
    return UIGraphicsImageRenderer(size: taille, format: format).image { contexte in
        UIColor(red: 0.62, green: 0.78, blue: 0.62, alpha: 1).setFill()
        contexte.fill(CGRect(origin: .zero, size: taille))
        UIColor(red: 0.93, green: 0.55, blue: 0.24, alpha: 1).setFill()
        contexte.cgContext.fillEllipse(in: CGRect(x: 700, y: 400, width: 1_000, height: 1_000))
    }
}

/// L'appareil photo du système (https://developer.apple.com/documentation/uikit/uiimagepickercontroller), en plein écran.
private struct AppareilPhoto: UIViewControllerRepresentable {
    let fini: (UIImage?) -> Void

    func makeCoordinator() -> Suivi { Suivi(fini: fini) }

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let appareil = UIImagePickerController()
        appareil.sourceType = .camera
        appareil.delegate = context.coordinator
        return appareil
    }

    func updateUIViewController(_ appareil: UIImagePickerController, context: Context) {}

    @MainActor
    final class Suivi: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        private let fini: (UIImage?) -> Void

        init(fini: @escaping (UIImage?) -> Void) { self.fini = fini }

        func imagePickerController(
            _ picker: UIImagePickerController,
            didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
        ) {
            fini(info[.originalImage] as? UIImage)
        }

        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { fini(nil) }
    }
}

// MARK: - Images réduites

/// Une image qui remplit son cadre, réduite à `pixels` au décodage et hors du fil principal ; l'icône en attendant, ou
/// si le fichier n'est pas sur le téléphone.
struct ImageReduite: View {
    /// `cle` désigne le contenu : une photo changée a une autre clé, et un autre fichier.
    struct Origine: Equatable {
        let cle: String
        let lire: () -> Data?
        let chemin: String?

        init(cle: String, lire: @escaping () -> Data?) {
            self.cle = cle
            self.lire = lire
            chemin = nil
        }

        init(chemin: String) {
            cle = chemin
            lire = { nil }
            self.chemin = chemin
        }

        static func == (a: Origine, b: Origine) -> Bool { a.cle == b.cle }
    }

    let origine: Origine?
    let pixels: Int
    let taille: CGFloat
    let palette: Palette
    @State private var image: UIImage?

    var body: some View {
        palette.vignette
            .overlay {
                if let affichee = image ?? origine.flatMap({ Miniatures.enMemoire($0.cle, pixels) }) {
                    Image(uiImage: affichee).resizable().scaledToFill()
                } else {
                    Image(systemName: "photo").font(.system(size: taille)).foregroundStyle(palette.encreDouce)
                }
            }
            .clipped()
            .allowsHitTesting(false) // l'image dépasse du cadre qui la coupe
            .task(id: origine?.cle) {
                image = nil
                guard let origine else { return }
                let lue = await Miniatures.lire(origine, pixels)
                if !Task.isCancelled { image = lue }
            }
    }
}

/// La vignette d'un produit, dans la liste (LIS-01) et sur « Déjà dans le carnet » (SCN-04).
struct VignetteProduit: View {
    let chemin: String?
    let palette: Palette

    var body: some View {
        // 52 px sur un écran à trois pixels par point, et de quoi remplir le carré avec une photo en longueur.
        ImageReduite(origine: chemin.map { ImageReduite.Origine(chemin: $0) }, pixels: 320, taille: 17, palette: palette)
            .frame(width: 52, height: 52)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .accessibilityHidden(true)
    }
}

@MainActor
private enum Miniatures {
    private static let memoire: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 100
        return cache
    }()

    /// Les vignettes seules restent en mémoire : une photo de fiche y pèserait des mégaoctets.
    private static func gardee(_ pixels: Int) -> Bool { pixels <= 400 }

    static func enMemoire(_ cle: String, _ pixels: Int) -> UIImage? {
        gardee(pixels) ? memoire.object(forKey: cle as NSString) : nil
    }

    static func lire(_ origine: ImageReduite.Origine, _ pixels: Int) async -> UIImage? {
        if let deja = enMemoire(origine.cle, pixels) { return deja }
        let chemin = origine.chemin
        let donnees = origine.lire()
        let image = await Task.detached { () -> UIImage? in
            let source: CGImageSource? = if let chemin {
                CGImageSourceCreateWithURL(URL(fileURLWithPath: chemin) as CFURL, nil)
            } else {
                donnees.flatMap { CGImageSourceCreateWithData($0 as CFData, nil) }
            }
            guard let source else { return nil }
            let options: [CFString: Any] = [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceThumbnailMaxPixelSize: pixels,
            ]
            return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary).map { UIImage(cgImage: $0) }
        }.value
        if let image, gardee(pixels) { memoire.setObject(image, forKey: origine.cle as NSString) }
        return image
    }
}
