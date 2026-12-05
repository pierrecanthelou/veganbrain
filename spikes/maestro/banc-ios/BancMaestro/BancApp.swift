import AVFoundation
import SwiftUI
import UIKit
import UserNotifications

// Banc iOS du spike Maestro (tâche 14) : mêmes boutons et mêmes textes que le banc Android
// (spikes/maestro/banc/), pour que les flux de spikes/maestro/flows/banc-ios/ lisent chaque résultat.

@main
struct BancApp: App {
    @UIApplicationDelegateAdaptor(Delegue.self) private var delegue

    var body: some Scene {
        WindowGroup {
            EcranBanc(etat: delegue.etat)
        }
    }
}

/// Textes affichés, partagés entre le délégué (notification touchée) et l'écran.
final class EtatBanc: ObservableObject {
    @Published var notifications = "Notifications : pas demandées"
    @Published var notification = ""
    @Published var ouverture = ""
    @Published var reseau = ""
}

/// Délégué de l'app : il reçoit le toucher d'une notification, même quand l'app était en arrière-plan.
final class Delegue: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    let etat = EtatBanc()

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        // Sonde de scripts/ci/maestro-ios.sh, lancée par `simctl launch --stdout=…` avant un essai :
        // l'état des deux autorisations sur une ligne, puis l'app se ferme. Lire cet état ne fait
        // apparaître aucune boîte.
        if ProcessInfo.processInfo.arguments.contains("--etat-autorisations") {
            UNUserNotificationCenter.current().getNotificationSettings { reglages in
                let camera = AVCaptureDevice.authorizationStatus(for: .video)
                print("etat notifications=\(nomNotifications(reglages.authorizationStatus)) camera=\(nomCamera(camera))")
                fflush(stdout)
                exit(0)
            }
        }
        return true
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let origine = response.notification.request.content.userInfo["origine"] as? String ?? "?"
        DispatchQueue.main.async {
            self.etat.ouverture = "Ouvert depuis la notification (\(origine))"
            completionHandler()
        }
    }

    // App au premier plan : la bannière s'affiche quand même.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list])
    }
}

/// Noms des états d'autorisation écrits par la sonde, ceux de l'API.
private func nomNotifications(_ statut: UNAuthorizationStatus) -> String {
    switch statut {
    case .notDetermined: return "notDetermined"
    case .denied: return "denied"
    case .authorized: return "authorized"
    case .provisional: return "provisional"
    case .ephemeral: return "ephemeral"
    @unknown default: return "inconnu-\(statut.rawValue)"
    }
}

private func nomCamera(_ statut: AVAuthorizationStatus) -> String {
    switch statut {
    case .notDetermined: return "notDetermined"
    case .restricted: return "restricted"
    case .denied: return "denied"
    case .authorized: return "authorized"
    @unknown default: return "inconnu-\(statut.rawValue)"
    }
}

/// Caméra : accès demandé, puis, s'il y a un appareil, une session qui compte les images reçues.
final class Camera: NSObject, ObservableObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    @Published var acces = "Caméra : pas demandée"
    @Published var appareil = ""
    @Published var selecteur = ""
    @Published var images = ""

    private let session = AVCaptureSession()
    private let file = DispatchQueue(label: "app.veganbrain.banc.camera")
    private var compte = 0 // lu et écrit sur `file` seulement

    func ouvrir() {
        // Le sélecteur d'image système (UIImagePickerController) dit s'il a une source caméra.
        let source = UIImagePickerController.isSourceTypeAvailable(.camera) ? "oui" : "non"
        selecteur = "Source caméra du sélecteur : \(source)"
        AVCaptureDevice.requestAccess(for: .video) { accordee in
            DispatchQueue.main.async {
                guard accordee else {
                    self.acces = "Caméra refusée"
                    return
                }
                self.acces = "Caméra accordée"
                self.demarrer()
            }
        }
    }

    private func demarrer() {
        guard let peripherique = AVCaptureDevice.default(for: .video) else {
            appareil = "Appareil : aucun"
            return
        }
        do {
            let entree = try AVCaptureDeviceInput(device: peripherique)
            let sortie = AVCaptureVideoDataOutput()
            sortie.setSampleBufferDelegate(self, queue: file)
            session.beginConfiguration()
            if session.canAddInput(entree) { session.addInput(entree) }
            if session.canAddOutput(sortie) { session.addOutput(sortie) }
            session.commitConfiguration()
            appareil = "Appareil : \(peripherique.localizedName)"
            images = "Images reçues : 0"
            file.async { self.session.startRunning() }
        } catch {
            appareil = "Appareil : erreur \(error.localizedDescription)"
        }
    }

    func captureOutput(
        _ output: AVCaptureOutput,
        didOutput sampleBuffer: CMSampleBuffer,
        from connection: AVCaptureConnection
    ) {
        compte += 1
        let n = compte
        if n == 1 || n % 10 == 0 {
            DispatchQueue.main.async { self.images = "Images reçues : \(n)" }
        }
    }
}

struct EcranBanc: View {
    @ObservedObject var etat: EtatBanc
    @StateObject private var camera = Camera()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Banc Maestro iOS").font(.title2)

                Button("Demander notifications") { demanderNotifications() }
                Text(etat.notifications)
                Button("Poster notification") { posterNotification() }
                Text(etat.notification)
                Text(etat.ouverture)

                Button("Ouvrir caméra") { camera.ouvrir() }
                Text(camera.acces)
                Text(camera.appareil)
                Text(camera.selecteur)
                Text(camera.images)

                Button("Sonder le réseau") { sonderReseau() }
                Text(etat.reseau)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding()
        }
    }

    private func demanderNotifications() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { accordees, _ in
            DispatchQueue.main.async {
                etat.notifications = accordees ? "Notifications accordées" : "Notifications refusées"
            }
        }
    }

    /// Notification programmée à 10 s, le temps pour le flux de passer l'app en arrière-plan.
    private func posterNotification() {
        let centre = UNUserNotificationCenter.current()
        centre.getNotificationSettings { reglages in
            guard reglages.authorizationStatus == .authorized else {
                DispatchQueue.main.async { etat.notification = "Notifications non accordées" }
                return
            }
            let contenu = UNMutableNotificationContent()
            contenu.title = "Rappel du banc"
            contenu.body = "Touchez pour rouvrir le banc"
            contenu.userInfo = ["origine": "rappel"]
            let declencheur = UNTimeIntervalNotificationTrigger(timeInterval: 10, repeats: false)
            let requete = UNNotificationRequest(identifier: "rappel-banc", content: contenu, trigger: declencheur)
            centre.add(requete) { erreur in
                DispatchQueue.main.async {
                    if let erreur {
                        etat.notification = "Notification en erreur : \(erreur.localizedDescription)"
                    } else {
                        etat.notification = "Notification programmée"
                    }
                }
            }
        }
    }

    /// Sonde du réseau, pour voir si `setAirplaneMode` coupe quelque chose sur simulateur.
    private func sonderReseau() {
        etat.reseau = "Réseau : sonde en cours"
        var requete = URLRequest(url: URL(string: "https://www.apple.com/library/test/success.html")!)
        requete.timeoutInterval = 10
        URLSession.shared.dataTask(with: requete) { _, reponse, erreur in
            let texte: String
            if let http = reponse as? HTTPURLResponse {
                texte = "Réseau : joignable (HTTP \(http.statusCode))"
            } else {
                texte = "Réseau : injoignable (\(erreur?.localizedDescription ?? "sans erreur"))"
            }
            DispatchQueue.main.async { etat.reseau = texte }
        }.resume()
    }
}
