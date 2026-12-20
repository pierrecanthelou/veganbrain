package app.veganbrain.presentation

import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Listes
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.Source
import app.veganbrain.domaine.TypeSource
import app.veganbrain.donnees.CodeLiaison

/** Une ligne de liste (LIS-01, LIS-05). `source` n'est là que pour une recette. */
data class LigneListe(
    val id: String,
    val nom: String,
    val sousTitre: String?,
    val note: Note?,
    val source: TypeSource?,
) {
    /** Nom accessible de la pastille (LIS-02, LIS-03). */
    val libelleNote: String get() = note?.libelle ?: Listes.A_NOTER
}

/** Ce que porte le formulaire, commun aux deux fiches ; chacune n'utilise que ses champs. */
data class Saisie(
    val nom: String = "",
    val marque: String = "",
    val avis: String = "",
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

/** La fiche ouverte, ou une fiche nouvelle si `id` est absent. */
data class Feuille(
    val entite: Entite,
    val id: String?,
    val ouverture: Saisie,
    val saisie: Saisie,
    val boite: Boite? = null,
    internal val ecritureEnCours: Boolean = false,
) {
    val titre: String
        get() = when (entite) {
            Entite.Produit -> if (id == null) "Nouveau produit" else "Fiche produit"
            Entite.Recette -> if (id == null) "Nouvelle recette" else "Fiche recette"
        }

    val bouton: String get() = if (id == null) "Ajouter au carnet" else "Enregistrer"

    /** SUP-06 : une fiche nouvelle n'a pas de « Supprimer ». */
    val peutSupprimer: Boolean get() = id != null

    val modifiee: Boolean get() = saisie != ouverture

    /** FPR-06 (un produit déjà sans nom à l'ouverture s'enregistre ainsi) et RCT-02. */
    val valide: Boolean
        get() = when (entite) {
            Entite.Produit -> saisie.nom.isNotBlank() || (id != null && ouverture.nom.isBlank())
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
) {
    val libelleRelier: String get() = FeuilleLiaison.LIER

    /** LIS-11. Provisoire pour les produits : le scan arrive à la tranche 2 (docs/suivi.md, tâche 28). */
    fun texteVide(entite: Entite): String = when (entite) {
        Entite.Produit -> "Aucun produit dans le carnet. Touchez « + » pour ajouter le premier."
        Entite.Recette -> "Aucune recette dans le carnet. Touchez « + » pour ajouter la première."
    }
}

sealed interface CarnetIntention {
    data class Ajouter(val entite: Entite) : CarnetIntention
    data class Ouvrir(val entite: Entite, val id: String) : CarnetIntention
    data class ChangerNom(val texte: String) : CarnetIntention
    data class ChangerMarque(val texte: String) : CarnetIntention
    data class ChangerAvis(val texte: String) : CarnetIntention
    data class ChangerAjustements(val texte: String) : CarnetIntention
    data class ChoisirNote(val note: Note) : CarnetIntention
    data class ChoisirSource(val type: TypeSource) : CarnetIntention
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
}
