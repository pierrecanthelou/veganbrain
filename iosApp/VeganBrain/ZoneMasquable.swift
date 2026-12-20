import SwiftUI
import UIKit

/// Contenu SwiftUI posé dans une vue UIKit, qui sort tout entier de l'arbre d'accessibilité quand `masquee`.
///
/// `.accessibilityHidden` de SwiftUI ne suffit pas : sous une fiche ou une boîte, XCUITest trouvait encore
/// tout ce qui est hors d'un `ScrollView`, que le masquage soit posé sur le conteneur (runs 50527752146 et
/// 50606581943) ou sur chaque bouton (run 50641358447, iOS 26.5). Le contenu des `ScrollView`, des vues UIKit,
/// sortait bien de l'arbre : cette zone donne la même frontière aux boutons.
struct ZoneMasquable<Contenu: View>: UIViewControllerRepresentable {
    let masquee: Bool
    @ViewBuilder let contenu: () -> Contenu

    func makeUIViewController(context: Context) -> CadreMasquable { CadreMasquable() }

    func updateUIViewController(_ cadre: CadreMasquable, context: Context) {
        // Taille de texte transmise à la main : la hauteur est mesurée avec elle dès ce rendu (A11-06).
        cadre.hote.rootView = AnyView(contenu().environment(\.dynamicTypeSize, context.environment.dynamicTypeSize))
        cadre.view.accessibilityElementsHidden = masquee
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiViewController cadre: CadreMasquable, context: Context) -> CGSize? {
        cadre.hote.sizeThatFits(in: proposal.replacingUnspecifiedDimensions(by: UIView.layoutFittingExpandedSize))
    }
}

/// Le masquage est posé sur la vue de ce cadre, et non sur celle de SwiftUI, qui gère sa propre accessibilité.
final class CadreMasquable: UIViewController {
    let hote = UIHostingController(rootView: AnyView(EmptyView()))

    override func viewDidLoad() {
        super.viewDidLoad()
        hote.safeAreaRegions = [] // marges et clavier : déjà comptés par l'écran qui contient la zone
        hote.view.backgroundColor = .clear
        addChild(hote)
        hote.view.frame = view.bounds
        hote.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(hote.view)
        hote.didMove(toParent: self)
    }
}
