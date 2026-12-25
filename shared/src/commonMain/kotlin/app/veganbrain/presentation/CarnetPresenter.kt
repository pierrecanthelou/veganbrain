package app.veganbrain.presentation

import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.FiltreDeLecture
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
import app.veganbrain.donnees.IssueOff
import app.veganbrain.donnees.Photos
import app.veganbrain.donnees.ReponseOff
import app.veganbrain.donnees.SourceOff
import app.veganbrain.donnees.Telephone
import app.veganbrain.donnees.enJson
import app.veganbrain.donnees.moisLocal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock

/**
 * Listes, fiche ouverte et boîtes de confirmation, communes aux deux plateformes. Les vues affichent
 * [etat] et envoient des intentions, depuis le fil principal.
 */
class CarnetPresenter internal constructor(
    private val depot: Depot,
    private val portee: CoroutineScope,
    private val telephone: Telephone? = null,
    private val off: SourceOff? = null,
    private val photos: Photos? = null,
    private val mois: (Long) -> String = ::moisLocal,
    private val maintenant: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : Declencheurs {
    private val _etat = MutableStateFlow(CarnetEtat())
    val etat: StateFlow<CarnetEtat> = _etat.asStateFlow()

    private var produits = emptyList<Produit>()
    private var recettes = emptyList<Recette>()
    private var filtre = FiltreDeLecture()

    // Numéro de la dernière requête à OFF : seule sa réponse est appliquée (revue Codex T1-R1).
    private var requete = 0

    // La photo attendue sur la fiche ouverte : la dernière choisie.
    private var choixPhoto: String? = null

    // L'image d'OFF de la fiche ouverte, qui peut arriver après « Ajouter au carnet ».
    private var imageOff: Deferred<ByteArray?>? = null

    private var messagesSynchro = emptyList<String>()
    private var photoNonEnregistree: String? = null

    init {
        portee.launch {
            depot.produits.collect { lus ->
                produits = lus
                montrerLesProduits()
            }
        }
        // Une photo reçue change un fichier, pas la base : les chemins se relisent.
        if (photos != null) portee.launch { photos.arrivees.collect { if (_etat.value.produits != null) montrerLesProduits() } }
        portee.launch {
            depot.recettes.collect { lues ->
                recettes = lues
                _etat.update { etat -> etat.copy(recettes = Listes.recettes(lues).map(::ligne)) }
            }
        }
        portee.launch {
            depot.etatSynchro.collect { synchro ->
                val aRelier = telephone != null && (synchro.arret == Arret.NonAutorise || !telephone.estRelie())
                messagesSynchro = messages(synchro)
                _etat.update { it.copy(nonSynchronise = synchro.enAttente, messages = tousLesMessages(), aRelier = aRelier) }
            }
        }
    }

    private fun montrerLesProduits() = _etat.update { etat ->
        etat.copy(
            produits = Listes.produits(produits).map(::ligne),
            scan = actualiser(etat.scan),
            feuille = etat.feuille?.let { feuille ->
                feuille.copy(photo = produits.find { it.id == feuille.id }?.let(::photoDe) ?: feuille.photo)
            },
        )
    }

    private fun photoDe(produit: Produit): PhotoFiche? = produit.photo?.let { PhotoFiche(it, photos?.chemin(it)) }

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
            is CarnetIntention.ChangerCategorie -> saisir { it.copy(categorie = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChangerLieuAchat -> saisir { it.copy(lieuAchat = TexteSaisi.limiter(intention.texte)) }
            CarnetIntention.OuvrirScan -> {
                filtre = FiltreDeLecture()
                _etat.update { it.copy(scan = EcranScan.Camera()) }
            }
            is CarnetIntention.CodesVus -> codesVus(intention.codes)
            CarnetIntention.SaisirCodeBarres -> changerCamera { if (it.attente) it else it.copy(saisie = SaisieCode()) }
            is CarnetIntention.ChangerCodeBarres -> changerCamera { camera ->
                camera.saisie?.let { camera.copy(saisie = SaisieCode(intention.texte.filter { it in '0'..'9' }.take(CODE_BARRES_MAX))) } ?: camera
            }
            CarnetIntention.ValiderCodeBarres -> validerCodeBarres()
            CarnetIntention.FermerSaisieCode -> changerCamera { it.copy(saisie = null) }
            CarnetIntention.SaisirNomALaMain -> if ((_etat.value.scan as? EcranScan.Camera)?.attente == false) {
                ouvrir(Entite.Produit, null, Saisie(), retour = Retour.Scan)
            }
            CarnetIntention.FermerScan -> if (_etat.value.feuille == null) _etat.update { it.copy(scan = null) }
            CarnetIntention.ScannerUnAutre, CarnetIntention.Reessayer -> revenirSurLeScan()
            CarnetIntention.VoirLaFiche -> voirLaFiche()
            CarnetIntention.SaisirALaMain -> (_etat.value.scan as? EcranScan.Erreur)?.let { erreur ->
                _etat.update { it.copy(scan = EcranScan.Camera()) }
                ouvrir(Entite.Produit, null, Saisie(), codeBarres = erreur.code, retour = Retour.Scan)
            }
            is CarnetIntention.Ouvrir -> saisieDe(intention)?.let { ouvrir(intention.entite, intention.id, it) }
            is CarnetIntention.ChangerNom -> saisir { it.copy(nom = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChangerMarque -> saisir { it.copy(marque = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChangerAvis -> saisir { it.copy(avis = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChangerAjustements -> saisir { it.copy(ajustements = TexteSaisi.limiter(intention.texte)) }
            is CarnetIntention.ChoisirNote ->
                saisir { it.copy(note = if (it.note == intention.note) null else intention.note) }
            is CarnetIntention.ChoisirSource -> choisirSource(intention)
            is CarnetIntention.AttendrePhoto -> attendrePhoto(intention.choix)
            is CarnetIntention.ChoisirPhoto -> choisirPhoto(intention.choix, intention.octets)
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

    private fun ouvrir(
        entite: Entite,
        id: String?,
        saisie: Saisie,
        codeBarres: String? = null,
        origine: Origine = Origine.Main,
        retour: Retour = Retour.Liste,
    ) {
        val produit = id?.let { produits.find { p -> p.id == it } }
        val feuille = Feuille(
            entite = entite,
            id = id,
            ouverture = saisie,
            saisie = saisie,
            codeBarres = produit?.codeBarres?.ifEmpty { null } ?: codeBarres,
            origine = origine,
            donneesOff = produit?.donneesOff == true,
            photo = produit?.let(::photoDe),
            retour = retour,
        )
        choixPhoto = null
        imageOff = null
        photoNonEnregistree = null
        _etat.update { it.copy(feuille = feuille, messages = tousLesMessages()) }
    }

    // --- Photo ---

    private fun attendrePhoto(choix: String) {
        val feuille = _etat.value.feuille ?: return
        if (photos == null || feuille.entite != Entite.Produit || feuille.ecritureEnCours) return
        choixPhoto = choix
        changerFeuille { it.copy(photoEnCours = true, messagePhoto = null) }
    }

    private fun choisirPhoto(choix: String, octets: ByteArray) {
        if (photos == null || choix != choixPhoto) return
        portee.launch {
            val jpeg = photos.preparer(octets)
            if (choix != choixPhoto) return@launch
            choixPhoto = null
            changerFeuille {
                if (jpeg == null) {
                    it.copy(photoEnCours = false, messagePhoto = PHOTO_ILLISIBLE)
                } else {
                    it.copy(photoEnCours = false, photoNouvelle = PhotoNouvelle(choix, jpeg, off = false))
                }
            }
        }
    }

    /** FPR-09 : la fiche s'ouvre sans attendre l'image, qui ne remplace jamais une photo prise ou choisie. */
    private fun chargerImageOff(adresse: String) {
        if (photos == null || off == null || adresse.isEmpty()) return
        val image = portee.async { off.image(adresse)?.let { photos.preparer(it) } }
        imageOff = image
        portee.launch {
            val jpeg = image.await() ?: return@launch
            if (imageOff !== image) return@launch
            changerFeuille {
                if (it.photoNouvelle == null) it.copy(photoNouvelle = PhotoNouvelle(adresse, jpeg, off = true)) else it
            }
        }
    }

    /** Après la fiche : la photo se range et part ensuite. L'image d'OFF encore attendue s'ajoute à son arrivée. */
    private suspend fun enregistrerPhoto(id: String, feuille: Feuille, attendue: Deferred<ByteArray?>?) {
        if (photos == null) return
        val nouvelle = feuille.photoNouvelle
        if (nouvelle != null) {
            if (!photos.ajouter(id, nouvelle.jpeg, nouvelle.off) && !nouvelle.off) {
                val nom = feuille.saisie.nom.ifBlank { Listes.A_COMPLETER }
                photoNonEnregistree = "La photo de « $nom » n'a pas pu être enregistrée sur ce téléphone."
                _etat.update { it.copy(messages = tousLesMessages()) }
            }
        } else if (attendue != null) {
            portee.launch {
                val jpeg = attendue.await() ?: return@launch
                if (photos.ajouter(id, jpeg, off = true)) telephone?.apresEcriture()
            }
        }
    }

    private fun tousLesMessages() = listOfNotNull(photoNonEnregistree) + messagesSynchro

    // --- Scan ---

    private fun codesVus(codes: Set<String>) {
        val etat = _etat.value
        val camera = etat.scan as? EcranScan.Camera ?: return
        if (camera.attente || camera.saisie != null || etat.feuille != null) return
        filtre.images(codes, maintenant())?.let(::identifier)
    }

    private fun validerCodeBarres() {
        val saisie = (_etat.value.scan as? EcranScan.Camera)?.saisie ?: return
        if (!saisie.valide) return
        filtre.saisi(saisie.texte)
        changerCamera { it.copy(saisie = null) }
        identifier(saisie.texte)
    }

    /** SCN-04 à SCN-10 : le carnet d'abord, sur le téléphone ; sinon Open Food Facts. */
    private fun identifier(code: String) {
        val connu = produits.filter { it.codeBarres == code }.minByOrNull { it.creation }
        if (connu != null) {
            _etat.update { it.copy(scan = dejaDansLeCarnet(connu)) }
            return
        }
        changerCamera { it.copy(attente = true) }
        val numero = ++requete
        portee.launch {
            val reponse = off?.lire(code) ?: ReponseOff.SansReponse
            // OFF-04 : chaque scan d'un code inconnu du carnet compte son issue, même si l'écran a changé entre-temps.
            val issue = when (reponse) {
                is ReponseOff.Trouve -> IssueOff.Trouve
                ReponseOff.Inconnu -> IssueOff.Inconnu
                ReponseOff.SansReponse -> IssueOff.SansReponse
            }
            depot.compter(issue, mois(maintenant()))
            // Scan fermé pendant l'attente, ou rouvert pour une autre requête, ou fiche déjà ouverte : la réponse
            // n'ouvre rien (revue Codex T1-R1 et T4-R1).
            val etat = _etat.value
            if (numero != requete || (etat.scan as? EcranScan.Camera)?.attente != true || etat.feuille != null) return@launch
            when (reponse) {
                is ReponseOff.Trouve -> {
                    changerCamera { it.copy(attente = false) }
                    val p = reponse.produit
                    ouvrir(Entite.Produit, null, Saisie(nom = p.nom, marque = p.marque, categorie = p.categorie),
                        codeBarres = code, origine = Origine.OffTrouve, retour = Retour.Scan)
                    chargerImageOff(p.image)
                }
                ReponseOff.Inconnu -> _etat.update { it.copy(scan = EcranScan.Erreur(code)) }
                ReponseOff.SansReponse -> {
                    changerCamera { it.copy(attente = false) }
                    ouvrir(Entite.Produit, null, Saisie(), codeBarres = code, origine = Origine.OffSansReponse, retour = Retour.Scan)
                }
            }
        }
    }

    private fun revenirSurLeScan() {
        val scan = _etat.value.scan
        if (scan !is EcranScan.DejaDansLeCarnet && scan !is EcranScan.Erreur) return
        filtre.retourSurLeScan()
        _etat.update { it.copy(scan = EcranScan.Camera()) }
    }

    private fun voirLaFiche() {
        val deja = _etat.value.scan as? EcranScan.DejaDansLeCarnet ?: return
        val saisie = saisieDe(CarnetIntention.Ouvrir(Entite.Produit, deja.id)) ?: return
        ouvrir(Entite.Produit, deja.id, saisie, retour = Retour.DejaDansLeCarnet)
    }

    /** « Déjà dans le carnet » suit la fiche affichée ; un produit supprimé entre-temps ramène à la liste. */
    private fun actualiser(scan: EcranScan?): EcranScan? = when (scan) {
        is EcranScan.DejaDansLeCarnet -> produits.find { it.id == scan.id }?.let(::dejaDansLeCarnet)
        else -> scan
    }

    private fun dejaDansLeCarnet(produit: Produit) = EcranScan.DejaDansLeCarnet(
        id = produit.id,
        nom = produit.nom.ifBlank { Listes.A_COMPLETER },
        sousTitre = Listes.marqueEtCategorie(produit),
        note = produit.note,
        avis = produit.avis,
        photo = photoDe(produit)?.chemin,
    )

    private fun changerCamera(changement: (EcranScan.Camera) -> EcranScan.Camera) =
        _etat.update { etat -> (etat.scan as? EcranScan.Camera)?.let { etat.copy(scan = changement(it)) } ?: etat }

    private fun saisieDe(cible: CarnetIntention.Ouvrir): Saisie? = when (cible.entite) {
        Entite.Produit -> produits.find { it.id == cible.id }?.let {
            Saisie(nom = it.nom, marque = it.marque, categorie = it.categorie, avis = it.avis, lieuAchat = it.lieuAchat, note = it.note)
        }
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
        // SCN-14 : le produit gardé sans réponse d'OFF entre dans la file de préremplissage.
        val preremplir = feuille.codeBarres?.takeIf { feuille.id == null && feuille.origine == Origine.OffSansReponse }
        val attendue = imageOff
        ecrirePuisFermer {
            val id = feuille.id?.also { depot.modifier(it, champs) } ?: depot.creer(feuille.entite, champs, preremplir)
            enregistrerPhoto(id, feuille, attendue)
        }
    }

    private fun fermer() {
        val feuille = _etat.value.feuille ?: return
        if (feuille.ecritureEnCours) return
        if (feuille.modifiee) changerFeuille { it.copy(boite = ABANDON) } else quitter(feuille)
    }

    /** FPR-12 : la fiche fermée sans enregistrer laisse voir l'écran d'où elle a été ouverte. */
    private fun quitter(feuille: Feuille) {
        if (feuille.retour == Retour.Scan) filtre.retourSurLeScan()
        imageOff?.cancel()
        imageOff = null
        _etat.update { it.copy(feuille = null) }
    }

    private fun confirmer() {
        val feuille = _etat.value.feuille ?: return
        val id = feuille.id
        when (feuille.boite?.type) {
            TypeBoite.Abandon -> quitter(feuille)
            TypeBoite.Suppression -> if (id != null && !feuille.ecritureEnCours) ecrirePuisFermer { depot.supprimer(id) }
            null -> Unit
        }
    }

    // « Ajouter au carnet » ramène à la liste des produits (FPR-08), même depuis le scan.
    private fun ecrirePuisFermer(ecriture: suspend () -> Unit) {
        val nouvelle = _etat.value.feuille?.id == null
        changerFeuille { it.copy(ecritureEnCours = true) }
        portee.launch {
            ecriture()
            telephone?.apresEcriture()
            _etat.update { it.copy(feuille = null, scan = if (nouvelle) null else it.scan) }
        }
    }

    private fun saisir(changement: (Saisie) -> Saisie) = changerFeuille { it.copy(saisie = changement(it.saisie)) }

    private fun changerFeuille(changement: (Feuille) -> Feuille) =
        _etat.update { etat -> etat.copy(feuille = etat.feuille?.let(changement)) }

    /**
     * FPR-08 : seulement ce qui diffère de l'ouverture, pour ne pas écraser un champ reçu entre-temps. Une fiche nouvelle
     * écrit tout ce qui n'est pas vide, préremplissage compris, avec le code-barres qu'elle garde.
     */
    private fun champsModifies(feuille: Feuille): Map<String, JsonElement> = buildMap {
        val avant = if (feuille.id == null) Saisie() else feuille.ouverture
        val apres = feuille.saisie
        fun texte(champ: String, lire: (Saisie) -> String) {
            if (lire(avant) != lire(apres)) put(champ, JsonPrimitive(lire(apres)))
        }
        texte("nom") { it.nom }
        when (feuille.entite) {
            Entite.Produit -> {
                texte("marque") { it.marque }
                texte("categorie") { it.categorie }
                texte("avis") { it.avis }
                texte("lieu_achat") { it.lieuAchat }
                if (feuille.id == null) {
                    feuille.codeBarres?.let { put("code_barres", JsonPrimitive(it)) }
                    if (feuille.origine == Origine.OffTrouve) put("off", JsonPrimitive(true))
                }
            }
            Entite.Recette -> {
                texte("ajustements") { it.ajustements }
                if (avant.source != apres.source) apres.source?.let { put("source", it.enJson()) }
            }
        }
        if (avant.note != apres.note) put("note", apres.note?.let { JsonPrimitive(it.code) } ?: JsonNull)
    }

    private fun ligne(produit: Produit) =
        LigneListe(produit.id, produit.nom.ifBlank { Listes.A_COMPLETER }, Listes.sousTitre(produit), produit.note, null,
            photo = photoDe(produit)?.chemin)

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
        synchro.photosRefusees.forEach {
            add("La photo de « $it » a été refusée par le serveur. Elle reste sur ce téléphone, mais ne sera pas envoyée.")
        }
    }

    private companion object {
        // Huit signes, et de la place pour un tiret et des espaces.
        const val CODE_MAX = 16

        // Un chiffre de plus que l'EAN-13, pour que le message de longueur s'affiche (SCN-16).
        const val CODE_BARRES_MAX = 14

        val ABANDON = Boite(
            type = TypeBoite.Abandon,
            titre = "Abandonner les modifications ?",
            nom = null,
            texte = "Ce que vous avez changé sur cette fiche ne sera pas enregistré.",
            annuler = "Continuer",
            confirmer = "Abandonner",
        )

        const val PHOTO_ILLISIBLE = "Cette image n'a pas pu être lue. Choisissez-en une autre."

        // Le texte du produit est celui de SUP-03. Celui de la recette reste provisoire : les liens viennent à la tranche 4.
        fun boiteSuppression(feuille: Feuille) = Boite(
            type = TypeBoite.Suppression,
            titre = when (feuille.entite) {
                Entite.Produit -> "Supprimer ce produit ?"
                Entite.Recette -> "Supprimer cette recette ?"
            },
            nom = feuille.ouverture.nom.ifBlank { Listes.A_COMPLETER },
            texte = when (feuille.entite) {
                Entite.Produit -> "Sa note, votre avis et sa photo seront effacés du carnet. Il sera aussi retiré des " +
                    "recettes qui l'utilisent. Cette action est définitive."
                Entite.Recette ->
                    "Sa source, vos ajustements et sa note seront effacés du carnet. Cette action est définitive."
            },
            annuler = "Annuler",
            confirmer = "Supprimer",
        )
    }
}
