package app.veganbrain.presentation

import app.veganbrain.domaine.CodeBarres
import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Listes
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.Photo
import app.veganbrain.domaine.Source
import app.veganbrain.domaine.TypeSource
import app.veganbrain.donnees.CodeLiaison

/**
 * Une ligne de liste (LIS-01, LIS-05). `source` n'est là que pour une recette, `photo` que pour un produit : le chemin de
 * son fichier, absent tant qu'elle n'est pas sur ce téléphone.
 */
data class LigneListe(
    val id: String,
    val nom: String,
    val sousTitre: String?,
    val note: Note?,
    val source: TypeSource?,
    val photo: String? = null,
) {
    /** Nom accessible de la pastille (LIS-02, LIS-03). */
    val libelleNote: String get() = note?.libelle ?: Listes.A_NOTER
}

/** Ce que porte le formulaire, commun aux deux fiches ; chacune n'utilise que ses champs. */
data class Saisie(
    val nom: String = "",
    val marque: String = "",
    val categorie: String = "",
    val avis: String = "",
    val lieuAchat: String = "",
    val ajustements: String = "",
    val source: Source? = null,
    val note: Note? = null,
)

enum class TypeBoite { Abandon, Suppression }

/** Boîte de confirmation posée sur la fiche (FPR-11, SUP-03). `nom` : l'élément visé, pour une suppression. */
data class Boite(
    val type: TypeBoite,
    val titre: String,
    val nom: String?,
    val texte: String,
    val annuler: String,
    val confirmer: String,
)

/** D'où vient une fiche nouvelle de produit : créée à la main, ou scannée, trouvée par OFF ou sans réponse d'OFF. */
enum class Origine { Main, OffTrouve, OffSansReponse }

/** L'écran que la fiche retrouve en se fermant (FPR-12). */
enum class Retour { Liste, Scan, DejaDansLeCarnet }

/** La photo enregistrée d'un produit. `chemin` : son fichier, absent tant qu'elle n'est pas sur ce téléphone. */
data class PhotoFiche(val photo: Photo, val chemin: String?)

/**
 * Une photo pas encore enregistrée, déjà réduite : prise ou choisie, ou venue d'Open Food Facts (`off`). `cle` change
 * avec l'image.
 */
class PhotoNouvelle(val cle: String, val jpeg: ByteArray, val off: Boolean)

/**
 * La fiche ouverte, ou une fiche nouvelle si `id` est absent. `codeBarres` : celui du produit, ou celui que garde une
 * fiche nouvelle venue du scan (SCN-07, SCN-09, ERR-01). `donneesOff` : produit déjà prérempli par OFF (FPR-13).
 * `photoNouvelle` passe devant `photo`. `photoEnCours` : une photo prise ou choisie est en cours de réduction.
 */
data class Feuille(
    val entite: Entite,
    val id: String?,
    val ouverture: Saisie,
    val saisie: Saisie,
    val boite: Boite? = null,
    val codeBarres: String? = null,
    val origine: Origine = Origine.Main,
    val donneesOff: Boolean = false,
    val photo: PhotoFiche? = null,
    val photoNouvelle: PhotoNouvelle? = null,
    val photoEnCours: Boolean = false,
    /** L'image prise ou choisie n'a pas pu être lue. */
    val messagePhoto: String? = null,
    internal val retour: Retour = Retour.Liste,
    internal val ecritureEnCours: Boolean = false,
) {
    val titre: String
        get() = when (entite) {
            Entite.Produit -> when {
                id != null -> "Fiche produit"
                origine == Origine.Main -> "Nouveau produit"
                else -> "Produit scanné"
            }
            Entite.Recette -> if (id == null) "Nouvelle recette" else "Fiche recette"
        }

    /** Encart du produit scanné (SCN-07, SCN-09). */
    val encart: String?
        get() = when (origine) {
            Origine.OffTrouve -> "Trouvé dans Open Food Facts, vérifiez"
            Origine.OffSansReponse -> "Open Food Facts n'a pas pu être consulté. Le nom, la marque et la catégorie seront " +
                "complétés au retour du réseau, si le code y est connu. Vous pouvez aussi les saisir."
            Origine.Main -> null
        }

    /** FPR-13 : seulement sur un produit prérempli par OFF, vers sa page française. */
    val lienOdbl: String?
        get() = codeBarres?.takeIf { origine == Origine.OffTrouve || donneesOff }
            ?.let { "https://fr.openfoodfacts.org/produit/$it" }

    val libelleOdbl: String get() = "Données Open Food Facts, ODbL"

    val bouton: String get() = if (id == null) "Ajouter au carnet" else "Enregistrer"

    /** SUP-06 : une fiche nouvelle n'a pas de « Supprimer ». */
    val peutSupprimer: Boolean get() = id != null

    val aUnePhoto: Boolean get() = photo != null || photoNouvelle != null

    /** FPR-09 : suit l'image d'Open Food Facts tant qu'elle reste. */
    val mentionPhoto: String?
        get() = "Photo Open Food Facts, CC BY-SA".takeIf { photoNouvelle?.off ?: photo?.photo?.off ?: false }

    /** FPR-11 : l'image d'OFF fait partie du préremplissage, une photo prise ou choisie est une modification. */
    val modifiee: Boolean get() = saisie != ouverture || photoEnCours || photoNouvelle?.off == false

    /** FPR-06 (un produit déjà sans nom à l'ouverture s'enregistre ainsi) et RCT-02. */
    val valide: Boolean
        get() = !photoEnCours && when (entite) {
            Entite.Produit -> saisie.nom.isNotBlank() || origine == Origine.OffSansReponse ||
                (id != null && ouverture.nom.isBlank())
            Entite.Recette -> saisie.nom.isNotBlank() && saisie.source != null && saisie.note != null
        }
}

/** « Relier ce téléphone » (SYN-18) : un code à taper, puis un message si la liaison échoue. */
data class FeuilleLiaison(val saisie: String = "", val message: String? = null, val enCours: Boolean = false) {
    val titre: String get() = LIER
    val texte: String
        get() = "Un code relie ce téléphone au carnet partagé. Il se crée sur l'ordinateur qui gère le carnet, " +
            "vaut 10 minutes et ne sert qu'une fois."
    val bouton: String get() = if (enCours) "Liaison en cours" else "Relier"
    val valide: Boolean get() = !enCours && CodeLiaison.lire(saisie) != null

    companion object {
        const val LIER = "Relier ce téléphone"
    }
}

/** Saisie du code-barres (SCN-16) : un seul message à la fois, bouton grisé tant que le code n'est pas accepté. */
data class SaisieCode(val texte: String = "") {
    val message: String? get() = CodeBarres.refus(texte)
    val valide: Boolean get() = CodeBarres.accepte(texte)
}

/** Les écrans du scan, posés sur la liste des produits ; une fiche ouverte depuis l'un d'eux se pose au-dessus. */
sealed interface EcranScan {
    /** « Identifier un produit » : `attente` pendant l'interrogation d'OFF (SCN-03), `saisie` ouverte par SCN-16. */
    data class Camera(val attente: Boolean = false, val saisie: SaisieCode? = null) : EcranScan

    /** « Déjà dans le carnet » (SCN-04, SCN-06). */
    data class DejaDansLeCarnet(
        val id: String,
        val nom: String,
        val sousTitre: String?,
        val note: Note?,
        val avis: String,
        val photo: String? = null,
    ) : EcranScan {
        val libelleNote: String get() = note?.libelle ?: Listes.A_NOTER
    }

    /** Code inconnu d'OFF (SCN-08, ERR-01). */
    data class Erreur(val code: String) : EcranScan {
        val titre: String get() = "Le produit n'a pas pu être identifié"
        val texte: String
            get() = "Ce code-barres n'est pas connu d'Open Food Facts. Saisissez le produit à la main : le code sera gardé."
    }
}

/** `produits` et `recettes` sont absentes tant que la base n'a pas été lue. */
data class CarnetEtat(
    val produits: List<LigneListe>? = null,
    val recettes: List<LigneListe>? = null,
    val feuille: Feuille? = null,
    val nonSynchronise: Boolean = false,
    val messages: List<String> = emptyList(),
    /** Ce téléphone n'a pas d'accès au serveur, ou n'en a plus : la liste propose de le relier. */
    val aRelier: Boolean = false,
    val liaison: FeuilleLiaison? = null,
    val scan: EcranScan? = null,
) {
    val libelleRelier: String get() = FeuilleLiaison.LIER

    /** LIS-11. */
    fun texteVide(entite: Entite): String = when (entite) {
        Entite.Produit -> "Aucun produit dans le carnet. Scannez un code-barres pour ajouter le premier."
        Entite.Recette -> "Aucune recette dans le carnet. Touchez « + » pour ajouter la première."
    }
}

sealed interface CarnetIntention {
    data class Ajouter(val entite: Entite) : CarnetIntention
    data class Ouvrir(val entite: Entite, val id: String) : CarnetIntention
    data class ChangerNom(val texte: String) : CarnetIntention
    data class ChangerMarque(val texte: String) : CarnetIntention
    data class ChangerCategorie(val texte: String) : CarnetIntention
    data class ChangerLieuAchat(val texte: String) : CarnetIntention
    data class ChangerAvis(val texte: String) : CarnetIntention
    data class ChangerAjustements(val texte: String) : CarnetIntention
    data class ChoisirNote(val note: Note) : CarnetIntention
    data class ChoisirSource(val type: TypeSource) : CarnetIntention

    /**
     * Une photo vient d'être prise ou choisie, et le téléphone la charge : la fiche attend [ChoisirPhoto] pour
     * s'enregistrer. `choix` désigne cette photo, différent à chaque fois.
     */
    data class AttendrePhoto(val choix: String) : CarnetIntention

    /**
     * La photo attendue, telle que le téléphone la donne, vide s'il n'a pas pu la charger (FPR-10). Ignorée si une
     * autre a été choisie depuis, ou si la fiche s'est fermée.
     */
    class ChoisirPhoto(val choix: String, val octets: ByteArray) : CarnetIntention
    data object Valider : CarnetIntention

    /** « Fermer », geste retour d'Android ou feuille glissée vers le bas. */
    data object Fermer : CarnetIntention
    data object Supprimer : CarnetIntention

    /** Bouton de gauche de la boîte : « Continuer » ou « Annuler ». */
    data object FermerBoite : CarnetIntention

    /** Bouton de droite de la boîte : « Abandonner » ou « Supprimer ». */
    data object Confirmer : CarnetIntention

    data object OuvrirLiaison : CarnetIntention
    data class ChangerCode(val texte: String) : CarnetIntention
    data object Relier : CarnetIntention
    data object FermerLiaison : CarnetIntention

    /** Le « + » des produits et le bouton de scan de l'en-tête (LIS-09). */
    data object OuvrirScan : CarnetIntention

    /** Les codes EAN-13 et EAN-8 que montre une image de la caméra, ou le scanner simulé (SCN-02, SCN-03). */
    data class CodesVus(val codes: Set<String>) : CarnetIntention
    data object SaisirCodeBarres : CarnetIntention
    data class ChangerCodeBarres(val texte: String) : CarnetIntention
    data object ValiderCodeBarres : CarnetIntention
    data object FermerSaisieCode : CarnetIntention

    /** « Saisir le nom à la main » du scan (SCN-11). */
    data object SaisirNomALaMain : CarnetIntention

    /** « Fermer » du scan, de « Déjà dans le carnet » et de l'écran Erreur : retour à la liste. */
    data object FermerScan : CarnetIntention
    data object ScannerUnAutre : CarnetIntention
    data object VoirLaFiche : CarnetIntention
    data object Reessayer : CarnetIntention

    /** « Saisir le produit à la main » de l'écran Erreur : création qui garde le code (ERR-01). */
    data object SaisirALaMain : CarnetIntention
}
