@preconcurrency import AVFoundation
import Accessibility
import SwiftUI
@preconcurrency import Partage

/// Le build de test : debug sur simulateur. Le simulateur n'a pas de caméra ; le scan y passe par un scanner
/// simulé, et OFF par un faux serveur (docs/criteres.md:32-34).
enum BuildDeTest {
    static var actif: Bool {
        #if DEBUG && targetEnvironment(simulator)
        true
        #else
        false
        #endif
    }
}

/// Les écrans du scan (`EcranScan` du présentateur), posés sur la liste des produits : « Identifier un produit »,
/// « Déjà dans le carnet » (SCN-04 à SCN-06) et l'écran Erreur (ERR-01).
struct VueScan: View {
    let scan: EcranScan
    let palette: Palette
    /// Le texte du code-barres tel que le présentateur le tient à l'instant (voir `lier` de FeuilleFiche.swift).
    let codeActuel: () -> String?
    let envoyer: (CarnetIntention) -> Void

    var body: some View {
        Group {
            if let camera = scan as? EcranScanCamera {
                VueCamera(camera: camera, palette: palette, codeActuel: codeActuel, envoyer: envoyer)
            } else if let deja = scan as? EcranScanDejaDansLeCarnet {
                VueDejaDansLeCarnet(deja: deja, palette: palette, envoyer: envoyer)
            } else if let erreur = scan as? EcranScanErreur {
                VueErreur(erreur: erreur, palette: palette, envoyer: envoyer)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(palette.fond.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
    }
}

/// Barre commune : le titre de l'écran, s'il en a un ici, et « Fermer », qui ramène à la liste des produits (SCN-05,
/// SCN-13, ERR-01).
private struct BarreScan: View {
    let titre: String?
    let identifiant: String
    let palette: Palette
    let envoyer: (CarnetIntention) -> Void

    var body: some View {
        HStack(alignment: .top) {
            if let titre {
                Text(verbatim: titre)
                    .font(.title2.bold())
                    .foregroundStyle(palette.encre)
                    .accessibilityAddTraits(.isHeader)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: Jetons.Espacements.space2)
            Button {
                envoyer(CarnetIntentionFermerScan.shared)
            } label: {
                Image(systemName: "xmark")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(palette.encre)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Fermer")
            .accessibilityIdentifier(identifiant)
        }
        .padding(.horizontal, Jetons.Espacements.space4)
        .padding(.top, Jetons.Espacements.space2)
    }
}

// MARK: - Identifier un produit

/// SCN-01 à SCN-03, SCN-11 à SCN-13, SCN-16. La caméra, ou dans le build de test le scanner simulé, livre au
/// présentateur les codes de chaque image (`CodesVus`), au même point d'entrée.
private struct VueCamera: View {
    let camera: EcranScanCamera
    let palette: Palette
    let codeActuel: () -> String?
    let envoyer: (CarnetIntention) -> Void
    @State private var autorisation = AVCaptureDevice.authorizationStatus(for: .video)
    @Environment(\.openURL) private var ouvrir
    @Environment(\.scenePhase) private var phase

    var body: some View {
        ZStack {
            VStack(alignment: .leading, spacing: Jetons.Espacements.space3) {
                BarreScan(titre: "Identifier un produit", identifiant: "scan.fermer", palette: palette, envoyer: envoyer)
                ScrollView {
                    VStack(alignment: .leading, spacing: Jetons.Espacements.space3) {
                        zoneDeLecture
                        if camera.attente { attente }
                        BoutonPlein(libelle: "Saisir le code-barres", fond: palette.potiron,
                                    texte: palette.encreSurCouleur, palette: palette, actif: !camera.attente) {
                            envoyer(CarnetIntentionSaisirCodeBarres.shared)
                        }
                        .accessibilityIdentifier("scan.saisir-code")
                        Button {
                            envoyer(CarnetIntentionSaisirNomALaMain.shared)
                        } label: {
                            Text(verbatim: "Saisir le nom à la main")
                                .font(.subheadline.weight(.semibold))
                                .underline()
                                .foregroundStyle(palette.encre)
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(camera.attente)
                        .accessibilityIdentifier("scan.saisir-nom")
                    }
                    .padding(.horizontal, Jetons.Espacements.space4)
                    .padding(.bottom, Jetons.Espacements.space4)
                }
            }
            .accessibilityHidden(camera.saisie != nil)

            if let saisie = camera.saisie {
                FeuilleSaisieCode(saisie: saisie, palette: palette, codeActuel: codeActuel, envoyer: envoyer)
            }
        }
        .task {
            // Première ouverture : la boîte système demande l'accès ; la réponse change l'écran. Le scanner simulé
            // n'a pas besoin de la caméra : il ne la demande pas, mais un refus posé par le flux reste vu (SCN-12).
            if autorisation == .notDetermined && !BuildDeTest.actif {
                _ = await AVCaptureDevice.requestAccess(for: .video)
                autorisation = AVCaptureDevice.authorizationStatus(for: .video)
            }
        }
        // De retour des réglages (SCN-12), l'autorisation a pu changer.
        .onChange(of: phase) { _, nouvelle in
            if nouvelle == .active { autorisation = AVCaptureDevice.authorizationStatus(for: .video) }
        }
    }

    /// La caméra autorisée ; dans le build de test, le scanner simulé, qui ne la demande pas, tant qu'elle n'est pas refusée.
    private var lecturePossible: Bool {
        autorisation == .authorized || (BuildDeTest.actif && autorisation == .notDetermined)
    }

    @ViewBuilder private var zoneDeLecture: some View {
        if autorisation == .denied || autorisation == .restricted {
            cameraRefusee
        } else if lecturePossible {
            Group {
                if BuildDeTest.actif {
                    // Plus haut que 280 points en grande taille de texte : à hauteur fixe, son titre était coupé
                    // (audit du run 51683568962).
                    ScannerSimule(palette: palette, vus: vus).frame(minHeight: 280)
                } else {
                    ApercuCamera(vus: vus).frame(height: 280)
                }
            }
            .frame(maxWidth: .infinity)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            // Cadre de capture : contour de 2 px `note-super` (README, Couleurs).
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(palette.noteSuper, lineWidth: 2))
        } else {
            Color.clear.frame(height: 280)
        }
    }

    private func vus(_ codes: Set<String>) {
        envoyer(CarnetIntentionCodesVus(codes: codes))
    }

    /// SCN-03 : l'attente est annoncée au lecteur d'écran sans déplacer le focus, comme les messages d'A11-12.
    private var attente: some View {
        HStack(spacing: Jetons.Espacements.space2) {
            ProgressView()
            Text(verbatim: "Recherche dans Open Food Facts…")
                .font(.subheadline)
                .foregroundStyle(palette.encre)
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("scan.attente")
        .onAppear { AccessibilityNotification.Announcement("Recherche dans Open Food Facts").post() }
    }

    /// SCN-12 : pourquoi la caméra sert, un lien vers les réglages ; « Saisir le code-barres » reste dessous.
    private var cameraRefusee: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space2) {
            Text(verbatim: "La caméra n'est pas autorisée")
                .font(.headline)
                .foregroundStyle(palette.encre)
                .accessibilityAddTraits(.isHeader)
            Text(verbatim: "VeganBrain se sert de la caméra pour lire le code-barres des produits. Vous pouvez l'autoriser dans les réglages, ou saisir le code à la main.")
                .font(.subheadline)
                .foregroundStyle(palette.encre)
                .fixedSize(horizontal: false, vertical: true)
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
            .accessibilityIdentifier("scan.reglages")
        }
        .padding(Jetons.Espacements.space4)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.bordure, lineWidth: 1))
        // Sans `.contain`, l'identifiant de la pile passait à chaque enfant et écrasait `scan.reglages` (flux Maestro
        // scan, run 51689264751).
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("scan.camera-refusee")
    }
}

/// Le scanner simulé du build de test (décision du 2026-12-06, docs/criteres.md:32) : le flux tape un code, « Lire »
/// le livre comme une image de la caméra où il apparaît, puis une image où il est sorti du cadre.
private struct ScannerSimule: View {
    let palette: Palette
    let vus: (Set<String>) -> Void
    @State private var code = ""

    var body: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space2) {
            Text(verbatim: "Scanner simulé (build de test)")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(palette.encre)
                .fixedSize(horizontal: false, vertical: true)
            TextField("Code simulé", text: $code, prompt: Text(verbatim: "Code simulé"))
                .keyboardType(.numberPad)
                .padding(12)
                .background(palette.surface, in: RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.contourChamp, lineWidth: 1))
                .accessibilityIdentifier("scan.simule-code")
            BoutonPlein(libelle: "Lire", fond: palette.repos, texte: palette.encre, palette: palette) {
                vus([code])
                vus([])
            }
            .accessibilityIdentifier("scan.simule-lire")
        }
        .padding(Jetons.Espacements.space4)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.vignette)
    }
}

/// SCN-16 : champ à clavier numérique, un seul message à la fois, « Valider » grisé tant que le code est refusé.
private struct FeuilleSaisieCode: View {
    let saisie: SaisieCode
    let palette: Palette
    let codeActuel: () -> String?
    let envoyer: (CarnetIntention) -> Void
    @FocusState private var focus: Bool
    @State private var hauteur: CGFloat = 0

    /// Comme BoiteConfirmation : aussi haute que son contenu, et défilante s'il dépasse la place laissée par le
    /// clavier. Sans défilement, le clavier comprimait la carte et l'audit signalait tous ses textes coupés
    /// (run 51683568962).
    var body: some View {
        ScrollView {
            contenu.onGeometryChange(for: CGFloat.self) { $0.size.height } action: { hauteur = $0 }
        }
        .scrollBounceBehavior(.basedOnSize)
        .frame(maxHeight: hauteur)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 24))
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(palette.voile.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
        .onAppear { focus = true }
    }

    private var contenu: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(verbatim: "Saisir le code-barres")
                .font(.title3.bold())
                .foregroundStyle(palette.encre)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
            // Axe vertical : rempli, un champ d'une ligne est signalé coupé en grande taille de texte (run
            // 51689264751) ; le nom de la fiche, passé à l'axe vertical, ne l'est plus. Le pavé numérique n'a pas de Retour.
            TextField("Code-barres", text: texte, prompt: Text(verbatim: "8 ou 13 chiffres"), axis: .vertical)
                .lineLimit(1...3)
                .keyboardType(.numberPad)
                .focused($focus)
                .padding(.horizontal, 14)
                .frame(minHeight: 48)
                .background(palette.surface, in: RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.contourChamp, lineWidth: 1))
                .padding(4)
                .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(focus ? palette.encreDouce : .clear, lineWidth: 2))
                .accessibilityIdentifier("saisie-code.champ")
            if let message = saisie.message {
                Text(verbatim: message)
                    .font(.footnote)
                    .foregroundStyle(palette.encre)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("saisie-code.message")
            }
            CoteACoteOuEmpile {
                BoutonPlein(libelle: "Annuler", fond: palette.repos, texte: palette.encre, palette: palette) {
                    envoyer(CarnetIntentionFermerSaisieCode.shared)
                }
                .accessibilityIdentifier("saisie-code.annuler")
                BoutonPlein(libelle: "Valider", fond: palette.potiron, texte: palette.encreSurCouleur,
                            palette: palette, actif: saisie.valide) {
                    envoyer(CarnetIntentionValiderCodeBarres.shared)
                }
                .accessibilityIdentifier("saisie-code.valider")
            }
        }
        .padding(Jetons.Espacements.space4)
    }

    private var texte: Binding<String> {
        Binding(get: { codeActuel() ?? saisie.texte }, set: { envoyer(CarnetIntentionChangerCodeBarres(texte: $0)) })
    }
}

// MARK: - Déjà dans le carnet

/// SCN-04 à SCN-06 : photo, nom, « marque · catégorie », la note avec son libellé (ou « À noter ») et l'avis.
private struct VueDejaDansLeCarnet: View {
    let deja: EcranScanDejaDansLeCarnet
    let palette: Palette
    let envoyer: (CarnetIntention) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space3) {
            BarreScan(titre: "Déjà dans le carnet", identifiant: "deja.fermer", palette: palette, envoyer: envoyer)
            ScrollView {
                VStack(alignment: .leading, spacing: Jetons.Espacements.space3) {
                    carte
                    BoutonPlein(libelle: "Voir ou modifier la fiche", fond: palette.surface, texte: palette.encre, palette: palette) {
                        envoyer(CarnetIntentionVoirLaFiche.shared)
                    }
                    .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.bordure, lineWidth: 1))
                    .accessibilityIdentifier("deja.voir")
                    BoutonPlein(libelle: "Scanner un autre produit", fond: palette.potiron, texte: palette.encreSurCouleur,
                                palette: palette) {
                        envoyer(CarnetIntentionScannerUnAutre.shared)
                    }
                    .accessibilityIdentifier("deja.scanner")
                }
                .padding(.horizontal, Jetons.Espacements.space4)
                .padding(.bottom, Jetons.Espacements.space4)
            }
        }
    }

    private var carte: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space2) {
            HStack(spacing: 12) {
                VignetteProduit(chemin: deja.photo, palette: palette)
                VStack(alignment: .leading, spacing: 3) {
                    Text(verbatim: deja.nom)
                        .font(.headline)
                        .foregroundStyle(palette.encre)
                        .accessibilityIdentifier("deja.nom")
                    if let sousTitre = deja.sousTitre {
                        Text(verbatim: sousTitre)
                            .font(.subheadline)
                            .foregroundStyle(palette.encreDouce)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
            }
            // La note garde son libellé : le résultat de scan sert de légende (README, Principes).
            HStack(spacing: 6) {
                Image(systemName: deja.note?.symbole ?? "clock").accessibilityHidden(true)
                Text(verbatim: deja.libelleNote)
            }
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(deja.note == nil ? palette.encre : palette.encreSurCouleur)
            .padding(.horizontal, 12)
            .frame(minHeight: 36)
            .background(deja.note?.couleur(palette) ?? palette.surface, in: Capsule())
            .overlay {
                if deja.note == nil {
                    Capsule().strokeBorder(palette.encreDouce, style: StrokeStyle(lineWidth: 1.5, dash: [3, 3]))
                }
            }
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("deja.note")
            if !deja.avis.isEmpty {
                Text(verbatim: deja.avis)
                    .font(.subheadline)
                    .foregroundStyle(palette.encre)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(Jetons.Espacements.space4)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.bordure, lineWidth: 1))
    }
}

// MARK: - Erreur

/// ERR-01 : icône d'alerte `danger` sur pastille `danger-clair`, titre, phrase, « Réessayer » en couleur de section
/// et l'issue de secours sur fond `repos` (README, Danger, suppression et erreur).
private struct VueErreur: View {
    let erreur: EcranScanErreur
    let palette: Palette
    let envoyer: (CarnetIntention) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Jetons.Espacements.space3) {
            // Le titre est celui de l'erreur, sous l'icône.
            BarreScan(titre: nil, identifiant: "erreur.fermer", palette: palette, envoyer: envoyer)
            ScrollView {
                VStack(spacing: 12) {
                    Image(systemName: "exclamationmark.triangle")
                        .font(.title2)
                        .foregroundStyle(palette.danger)
                        .frame(width: 56, height: 56)
                        .background(palette.dangerClair, in: Circle())
                        .accessibilityHidden(true)
                    Text(verbatim: erreur.titre)
                        .font(.title2.bold())
                        .foregroundStyle(palette.encre)
                        .accessibilityAddTraits(.isHeader)
                        .accessibilityIdentifier("erreur.titre")
                    Text(verbatim: erreur.texte)
                        .font(.subheadline)
                        .foregroundStyle(palette.encre)
                        .fixedSize(horizontal: false, vertical: true)
                    BoutonPlein(libelle: "Réessayer", fond: palette.potiron, texte: palette.encreSurCouleur, palette: palette) {
                        envoyer(CarnetIntentionReessayer.shared)
                    }
                    .accessibilityIdentifier("erreur.reessayer")
                    BoutonPlein(libelle: "Saisir le produit à la main", fond: palette.repos, texte: palette.encre, palette: palette) {
                        envoyer(CarnetIntentionSaisirALaMain.shared)
                    }
                    .accessibilityIdentifier("erreur.saisir")
                }
                .multilineTextAlignment(.center)
                .padding(.horizontal, Jetons.Espacements.space4)
                .padding(.bottom, Jetons.Espacements.space4)
            }
        }
    }
}

// MARK: - Caméra

/// SCN-02 : la caméra arrière, EAN-13 et EAN-8 seulement (`AVCaptureMetadataOutput`, choix annoncé, docs/suivi.md,
/// tâche 29). Hors du build de test.
private struct ApercuCamera: UIViewRepresentable {
    let vus: (Set<String>) -> Void

    func makeCoordinator() -> LecteurCodes { LecteurCodes() }

    func makeUIView(context: Context) -> VueApercu {
        let vue = VueApercu()
        vue.apercu.videoGravity = .resizeAspectFill
        context.coordinator.vus = vus
        if context.coordinator.configurer() {
            vue.apercu.session = context.coordinator.session
            context.coordinator.demarrer()
        }
        return vue
    }

    func updateUIView(_ vue: VueApercu, context: Context) {
        context.coordinator.vus = vus
    }

    static func dismantleUIView(_ vue: VueApercu, coordinator: LecteurCodes) {
        coordinator.arreter()
    }
}

final class VueApercu: UIView {
    override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
    // swiftlint:disable:next force_cast
    var apercu: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
}

/// La session de capture, passée à la file qui la démarre et l'arrête : Apple déconseille de le faire sur le fil
/// principal (startRunning bloque).
private struct SessionPartagee: @unchecked Sendable {
    let session: AVCaptureSession
}

/// Livre les codes de chaque image. Une image sans code ne passe pas toujours par le délégué : 300 ms sans
/// lecture valent une image vide, pour que le présentateur voie le code sortir du cadre (SCN-03).
@MainActor
final class LecteurCodes: NSObject, AVCaptureMetadataOutputObjectsDelegate {
    let session = AVCaptureSession()
    var vus: (Set<String>) -> Void = { _ in }
    private let file = DispatchQueue(label: "app.veganbrain.camera")
    private var silence: Task<Void, Never>?

    func configurer() -> Bool {
        guard let appareil = AVCaptureDevice.default(for: .video),
              let entree = try? AVCaptureDeviceInput(device: appareil),
              session.canAddInput(entree) else { return false }
        session.addInput(entree)
        let sortie = AVCaptureMetadataOutput()
        guard session.canAddOutput(sortie) else { return false }
        session.addOutput(sortie)
        sortie.setMetadataObjectsDelegate(self, queue: .main)
        // Après l'ajout à la session : avant, les types ne sont pas encore disponibles.
        sortie.metadataObjectTypes = [.ean13, .ean8]
        return true
    }

    func demarrer() {
        let partagee = SessionPartagee(session: session)
        file.async { partagee.session.startRunning() }
    }

    func arreter() {
        silence?.cancel()
        let partagee = SessionPartagee(session: session)
        file.async { partagee.session.stopRunning() }
    }

    nonisolated func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        let codes = Set(metadataObjects.compactMap { ($0 as? AVMetadataMachineReadableCodeObject)?.stringValue })
        // Délégué appelé sur la file principale (setMetadataObjectsDelegate ci-dessus).
        MainActor.assumeIsolated { self.livrer(codes) }
    }

    private func livrer(_ codes: Set<String>) {
        vus(codes)
        silence?.cancel()
        guard !codes.isEmpty else { return }
        silence = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled else { return }
            self?.vus([])
        }
    }
}
