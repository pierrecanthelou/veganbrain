package app.veganbrain.presentation

import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Listes
import app.veganbrain.domaine.Produit
import app.veganbrain.domaine.Recette
import app.veganbrain.domaine.Source
import app.veganbrain.domaine.TexteSaisi
import app.veganbrain.donnees.Arret
import app.veganbrain.donnees.CodeLiaison
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.EtatSynchro
import app.veganbrain.donnees.IssueLiaison
import app.veganbrain.donnees.Telephone
import app.veganbrain.donnees.enJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Listes, fiche ouverte et boîtes de confirmation, communes aux deux plateformes. Les vues affichent
 * [etat] et envoient des intentions, depuis le fil principal.
 */
class CarnetPresenter internal constructor(
    private val depot: Depot,
    private val portee: CoroutineScope,
    private val telephone: Telephone? = null,
) : Declencheurs {
    private val _etat = MutableStateFlow(CarnetEtat())
    val etat: StateFlow<CarnetEtat> = _etat.asStateFlow()

    private var produits = emptyList<Produit>()
    private var recettes = emptyList<Recette>()

    init {
        portee.launch {
            depot.produits.collect { lus ->
                produits = lus
                _etat.update { etat -> etat.copy(produits = Listes.produits(lus).map(::ligne)) }
            }
        }
        portee.launch {
            depot.recettes.collect { lues ->
                recettes = lues
                _etat.update { etat -> etat.copy(recettes = Listes.recettes(lues).map(::ligne)) }
            }
        }
        portee.launch {
            depot.etatSynchro.collect { synchro ->
                val aRelier = telephone != null && (synchro.arret == Arret.NonAutorise || !telephone.estRelie())
                _etat.update {
                    it.copy(nonSynchronise = synchro.enAttente, messages = messages(synchro), aRelier = aRelier)
                }
            }
        }
    }

    override fun premierPlan() {
        telephone?.toutDeSuite()
    }

    override fun reseauRevenu() {
        telephone?.toutDeSuite()
    }

    override suspend fun tachePeriodique() {
        telephone?.synchroniser()
    }

    fun envoyer(intention: CarnetIntention) {
        when (intention) {
            is CarnetIntention.Ajouter -> ouvrir(intention.entite, null, Saisie())
            is CarnetIntention.Ouvrir -> saisieDe(intention)?.let { ouvrir(intention.entite, intention.id, it) }
            is CarnetIntention.ChangerNom -> saisir { it.copy(nom = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChangerMarque -> saisir { it.copy(marque = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChangerAvis -> saisir { it.copy(avis = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChangerAjustements -> saisir { it.copy(ajustements = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChoisirNote ->
                saisir { it.copy(note = if (it.note == intention.note) null else intention.note) }
            is CarnetIntention.ChoisirSource -> choisirSource(intention)
            CarnetIntention.Valider -> valider()
            CarnetIntention.Fermer -> fermer()
            CarnetIntention.Supprimer -> changerFeuille { if (it.peutSupprimer) it.copy(boite = boiteSuppression(it)) else it }
            CarnetIntention.FermerBoite -> changerFeuille { it.copy(boite = null) }
            CarnetIntention.Confirmer -> confirmer()
            CarnetIntention.OuvrirLiaison -> _etat.update { it.copy(liaison = FeuilleLiaison()) }
            is CarnetIntention.ChangerCode -> changerLiaison {
                if (it.enCours) it else FeuilleLiaison(intention.texte.take(CODE_MAX))
            }
            CarnetIntention.Relier -> relier()
            CarnetIntention.FermerLiaison -> _etat.update { if (it.liaison?.enCours == true) it else it.copy(liaison = null) }
        }
    }

    private fun relier() {
        val feuille = _etat.value.liaison ?: return
        val code = CodeLiaison.lire(feuille.saisie) ?: return
        if (telephone == null || feuille.enCours) return
        changerLiaison { it.copy(message = null, enCours = true) }
        portee.launch {
            val message = when (telephone.lier(code)) {
                IssueLiaison.Reussie -> {
                    _etat.update { it.copy(liaison = null, aRelier = false) }
                    return@launch
                }
                IssueLiaison.CodeRefuse -> "Ce code n'est pas valable : il a pu expirer ou déjà servir. Demandez-en un nouveau."
                IssueLiaison.Injoignable -> "Le serveur n'a pas répondu. Vérifiez la connexion, puis réessayez."
                IssueLiaison.NonRangee -> "Ce téléphone n'a pas pu garder son accès. Demandez un nouveau code, puis réessayez."
            }
            changerLiaison { it.copy(message = message, enCours = false) }
        }
    }

    private fun changerLiaison(changement: (FeuilleLiaison) -> FeuilleLiaison) =
        _etat.update { etat -> etat.copy(liaison = etat.liaison?.let(changement)) }

    private fun ouvrir(entite: Entite, id: String?, saisie: Saisie) =
        _etat.update { it.copy(feuille = Feuille(entite, id, ouverture = saisie, saisie = saisie)) }

    private fun saisieDe(cible: CarnetIntention.Ouvrir): Saisie? = when (cible.entite) {
        Entite.Produit -> produits.find { it.id == cible.id }
            ?.let { Saisie(nom = it.nom, marque = it.marque, avis = it.avis, note = it.note) }
        Entite.Recette -> recettes.find { it.id == cible.id }
            ?.let { Saisie(nom = it.nom, ajustements = it.ajustements, source = it.source, note = it.note) }
    }

    // Le bloc d'origine revient tel quel si l'on rechoisit son type (RCT-03).
    private fun choisirSource(choix: CarnetIntention.ChoisirSource) = changerFeuille { feuille ->
        val source = listOfNotNull(feuille.saisie.source, feuille.ouverture.source).find { it.type == choix.type }
            ?: Source(choix.type)
        feuille.copy(saisie = feuille.saisie.copy(source = source))
    }

    private fun valider() {
        val feuille = _etat.value.feuille ?: return
        if (!feuille.valide || feuille.ecritureEnCours) return
        val champs = champsModifies(feuille)
        ecrirePuisFermer {
            if (feuille.id == null) depot.creer(feuille.entite, champs) else depot.modifier(feuille.id, champs)
        }
    }

    private fun fermer() {
        val feuille = _etat.value.feuille ?: return
        if (feuille.ecritureEnCours) return
        if (feuille.modifiee) changerFeuille { it.copy(boite = ABANDON) } else _etat.update { it.copy(feuille = null) }
    }

    private fun confirmer() {
        val feuille = _etat.value.feuille ?: return
        val id = feuille.id
        when (feuille.boite?.type) {
            TypeBoite.Abandon -> _etat.update { it.copy(feuille = null) }
            TypeBoite.Suppression -> if (id != null && !feuille.ecritureEnCours) ecrirePuisFermer { depot.supprimer(id) }
            null -> Unit
        }
    }

    private fun ecrirePuisFermer(ecriture: suspend () -> Unit) {
        changerFeuille { it.copy(ecritureEnCours = true) }
        portee.launch {
            ecriture()
            telephone?.apresEcriture()
            _etat.update { it.copy(feuille = null) }
        }
    }

    private fun saisir(changement: (Saisie) -> Saisie) = changerFeuille { it.copy(saisie = changement(it.saisie)) }

    private fun changerFeuille(changement: (Feuille) -> Feuille) =
        _etat.update { etat -> etat.copy(feuille = etat.feuille?.let(changement)) }

    /** FPR-08 : seulement ce qui diffère de l'ouverture, pour ne pas écraser un champ reçu entre-temps. */
    private fun champsModifies(feuille: Feuille): Map<String, JsonElement> = buildMap {
        val avant = feuille.ouverture
        val apres = feuille.saisie
        fun texte(champ: String, lire: (Saisie) -> String) {
            if (lire(avant) != lire(apres)) put(champ, JsonPrimitive(lire(apres)))
        }
        texte("nom") { it.nom }
        when (feuille.entite) {
            Entite.Produit -> {
                texte("marque") { it.marque }
                texte("avis") { it.avis }
            }
            Entite.Recette -> {
                texte("ajustements") { it.ajustements }
                if (avant.source != apres.source) apres.source?.let { put("source", it.enJson()) }
            }
        }
        if (avant.note != apres.note) put("note", apres.note?.let { JsonPrimitive(it.code) } ?: JsonNull)
    }

    private fun ligne(produit: Produit) =
        LigneListe(produit.id, produit.nom.ifBlank { Listes.A_COMPLETER }, Listes.sousTitre(produit), produit.note, null)

    private fun ligne(recette: Recette) =
        LigneListe(recette.id, recette.nom, recette.source?.let(Listes::sousTitre), recette.note, recette.source?.type)

    private fun messages(synchro: EtatSynchro): List<String> = buildList {
        when (synchro.arret) {
            Arret.NonAutorise ->
                add("Ce téléphone n'est plus autorisé à synchroniser le carnet. Vos modifications restent sur le téléphone.")
            Arret.ErreurApp -> add(
                "La synchro est arrêtée par une erreur de l'app. Vos modifications restent sur le téléphone ; " +
                    "elle reprendra avec la prochaine version de l'app.",
            )
            null -> Unit
        }
        synchro.refusees.forEach {
            add("Une modification de « $it » a été refusée par le serveur. Elle reste sur ce téléphone, mais ne sera pas envoyée.")
        }
    }

    private companion object {
        // Huit signes, et de la place pour un tiret et des espaces.
        const val CODE_MAX = 16

        val ABANDON = Boite(
            type = TypeBoite.Abandon,
            titre = "Abandonner les modifications ?",
            nom = null,
            texte = "Ce que vous avez changé sur cette fiche ne sera pas enregistré.",
            annuler = "Continuer",
            confirmer = "Abandonner",
        )

        // Provisoire : ni photo ni liens avant les tranches 3 et 4 (docs/suivi.md, tâche 28).
        fun boiteSuppression(feuille: Feuille) = Boite(
            type = TypeBoite.Suppression,
            titre = when (feuille.entite) {
                Entite.Produit -> "Supprimer ce produit ?"
                Entite.Recette -> "Supprimer cette recette ?"
            },
            nom = feuille.ouverture.nom.ifBlank { Listes.A_COMPLETER },
            texte = when (feuille.entite) {
                Entite.Produit -> "Sa note et votre avis seront effacés du carnet. Cette action est définitive."
                Entite.Recette ->
                    "Sa source, vos ajustements et sa note seront effacés du carnet. Cette action est définitive."
            },
            annuler = "Annuler",
            confirmer = "Supprimer",
        )
    }
}
