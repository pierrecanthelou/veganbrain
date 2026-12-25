package app.veganbrain.donnees

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.db.SqlDriver
import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Listes
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.Photo
import app.veganbrain.domaine.Produit
import app.veganbrain.domaine.Recette
import app.veganbrain.domaine.Source
import app.veganbrain.domaine.TypeSource
import app.veganbrain.donnees.sql.BaseCarnet
import app.veganbrain.donnees.sql.Outbox
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Ce qui arrête la synchro jusqu'à une action extérieure (ERR-03). */
internal enum class Arret { NonAutorise, ErreurApp }

/** `refusees`, `photosRefusees` : nom des fiches dont une modification, ou la photo, a été refusée par le serveur (ERR-03). */
internal data class EtatSynchro(
    val enAttente: Boolean,
    val arret: Arret?,
    val refusees: List<String>,
    val photosRefusees: List<String> = emptyList(),
)

/** Une entrée de la file de préremplissage (SCN-14) : le produit visé, son code, l'instant de son entrée. */
internal data class EntreePreremplissage(val produit: String, val code: String, val entree: Long)

/** Issue d'une interrogation d'OFF, comptée par OFF-04. */
internal enum class IssueOff { Trouve, Inconnu, SansReponse }

/** Les trois compteurs d'un mois (OFF-04). */
internal data class CompteursOff(val trouves: Long, val inconnus: Long, val sansReponse: Long)

/** Une ligne de la file d'envoi. */
internal data class LigneEnvoi(val id: String, val entite: String, val fiche: String, val hlc: String, val champs: JsonObject)

/**
 * Le carnet sur le téléphone. Toute écriture locale pose la modification et sa ligne d'outbox dans la même
 * transaction (SYN-02) ; la fusion est celle du Worker (docs/contrat-synchro.md, docs/cas-fusion.json).
 */
internal class Depot(
    pilote: SqlDriver,
    private val contexte: CoroutineContext,
    private val maintenant: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val base = BaseCarnet(pilote)
    private val requetes = base.carnetQueries

    val produits: Flow<List<Produit>> = fiches(Entite.Produit) { id, creation, champs ->
        Produit(
            id = id,
            creation = creation,
            nom = champs.texte("nom"),
            marque = champs.texte("marque"),
            categorie = champs.texte("categorie"),
            note = champs.note(),
            avis = champs.texte("avis"),
            lieuAchat = champs.texte("lieu_achat"),
            codeBarres = champs.texte("code_barres"),
            donneesOff = (champs["off"] as? JsonPrimitive)?.booleanOrNull == true,
            photo = photoAffichee(champs),
        )
    }

    val recettes: Flow<List<Recette>> = fiches(Entite.Recette) { id, creation, champs ->
        Recette(
            id = id,
            creation = creation,
            nom = champs.texte("nom"),
            source = lireSource(champs["source"]),
            note = champs.note(),
            ajustements = champs.texte("ajustements"),
        )
    }

    val etatSynchro: Flow<EtatSynchro> = combine(
        requetes.nombreAEnvoyer().asFlow().mapToList(contexte),
        requetes.reglage(ARRET).asFlow().mapToList(contexte),
        requetes.refusees().asFlow().mapToList(contexte),
        requetes.fileDePhotos().asFlow().mapToList(contexte),
    ) { nombre, arret, refusees, photos ->
        EtatSynchro(
            enAttente = nombre.single() > 0,
            arret = arret.singleOrNull()?.let(::lireArret),
            // Une fois par fiche, par sa première ligne : celle d'une création porte le nom, même après suppression.
            refusees = refusees.distinctBy { it.fiche }.map { nomDe(it.fiche, it.entite, it.champs) }.distinct(),
            // Une création refusée a déjà son message, qui vaut pour toute la fiche.
            photosRefusees = photos.filter { it.refusee != 0L }
                .filter { photo -> refusees.none { it.fiche == photo.fiche && porteLaCreation(it.champs) } }
                .map { nomDe(it.fiche, Entite.Produit.code, "{}") }.distinct(),
        )
    }

    /**
     * Crée une fiche et renvoie son identifiant, tiré ici (SYN-01). `preremplir` : code d'un produit gardé sans réponse
     * d'OFF, qui entre dans la file de préremplissage dans la même transaction (SCN-14).
     */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun creer(entite: Entite, champs: Map<String, JsonElement>, preremplir: String? = null): String =
        withContext(contexte) {
            val id = Uuid.random().toString()
            base.transaction {
                ecrire(entite.code, id, champs + (CREATION to JsonPrimitive(true)))
                preremplir?.let { requetes.entrerEnPreremplissage(id, it, maintenant()) }
            }
            id
        }

    // --- Préremplissage (SCN-14) et compteurs (OFF-04) ---

    suspend fun fileDePreremplissage(): List<EntreePreremplissage> = withContext(contexte) {
        requetes.fileDePreremplissage().executeAsList().map { EntreePreremplissage(it.produit, it.code, it.entree) }
    }

    suspend fun sortirDuPreremplissage(produit: String): Unit = withContext(contexte) {
        requetes.sortirDuPreremplissage(produit)
    }

    /**
     * Écrit les valeurs d'OFF dans les seuls champs encore vides, avec `off` si l'une est écrite (FPR-13), en une
     * transaction : une saisie arrivée entre-temps n'est pas écrasée. Vrai si un champ a été écrit.
     */
    suspend fun completer(id: String, valeurs: Map<String, String>): Boolean = withContext(contexte) {
        base.transactionWithResult {
            if (!estPresente(id)) return@transactionWithResult false
            val enPlace = requetes.champsDeLaFiche(id).executeAsList().associate { it.champ to Json.parseToJsonElement(it.valeur) }
            val vides = valeurs.filter { (champ, valeur) -> valeur.isNotBlank() && enPlace.texte(champ).isBlank() }
            if (vides.isEmpty()) return@transactionWithResult false
            ecrire(entiteDe(id), id, vides.mapValues { JsonPrimitive(it.value) } + ("off" to JsonPrimitive(true)))
            true
        }
    }

    suspend fun compter(issue: IssueOff, mois: String): Unit = withContext(contexte) {
        when (issue) {
            IssueOff.Trouve -> requetes.compterTrouve(mois)
            IssueOff.Inconnu -> requetes.compterInconnu(mois)
            IssueOff.SansReponse -> requetes.compterSansReponse(mois)
        }
    }

    suspend fun compteurs(mois: String): CompteursOff = withContext(contexte) {
        requetes.compteurs(mois).executeAsOneOrNull()?.let { CompteursOff(it.trouves, it.inconnus, it.sans_reponse) }
            ?: CompteursOff(0, 0, 0)
    }

    /** Écrit les seuls champs donnés (FPR-08). Sans effet sur une fiche supprimée entre-temps (SYN-08). */
    suspend fun modifier(id: String, champs: Map<String, JsonElement>): Unit = withContext(contexte) {
        base.transaction { if (champs.isNotEmpty() && estPresente(id)) ecrire(entiteDe(id), id, champs) }
    }

    /** Pose la pierre tombale (SUP-05) : les autres champs de la fiche sont effacés. */
    suspend fun supprimer(id: String): Unit = withContext(contexte) {
        base.transaction { if (estPresente(id)) ecrire(entiteDe(id), id, mapOf(SUPPRIMEE to JsonPrimitive(true))) }
    }

    suspend fun champs(id: String): Map<String, JsonElement> = withContext(contexte) {
        requetes.champsDeLaFiche(id).executeAsList().associate { it.champ to Json.parseToJsonElement(it.valeur) }
    }

    /** L'identifiant de ce téléphone, tiré une fois : celui de ses HLC, que la liaison donne au serveur (SYN-18). */
    suspend fun identifiantDAppareil(): String = withContext(contexte) { base.transactionWithResult { appareil() } }

    // --- Photos (SYN-12) ---

    /** L'HLC d'une photo, prise avant sa ligne en base : elle nomme son fichier. */
    suspend fun nouvelleHlc(): String = withContext(contexte) { base.transactionWithResult { avancerHlc() } }

    /**
     * Met une photo en file, à la place de celle qui attendait. Faux si le produit n'est plus là, ou si l'image d'OFF
     * trouve une photo sur la fiche, même pas encore envoyée (SCN-14).
     */
    suspend fun mettrePhotoEnFile(photo: Photo): Boolean = withContext(contexte) {
        base.transactionWithResult {
            val fiche = photo.fiche
            if (!estPresente(fiche) || (photo.off && aUnePhoto(fiche))) return@transactionWithResult false
            val creationRefusee = requetes.refuseesDeLaFiche(fiche).executeAsList().any(::porteLaCreation)
            requetes.mettrePhotoEnFile(fiche, photo.cle, if (creationRefusee) 1 else 0)
            true
        }
    }

    suspend fun sansPhoto(fiche: String): Boolean = withContext(contexte) {
        base.transactionWithResult { estPresente(fiche) && !aUnePhoto(fiche) }
    }

    /** La prochaine photo à envoyer. La création de sa fiche part avant elle : sinon le serveur la refuserait. */
    suspend fun photoAEnvoyer(): Photo? = withContext(contexte) {
        requetes.fileDePhotos().executeAsList()
            .firstOrNull { it.refusee == 0L && requetes.lignesDeLaFiche(it.fiche).executeAsList().none(::porteLaCreation) }
            ?.let { Photo(it.cle) }
    }

    /** L'envoi a réussi : `enPlace` est la valeur que le serveur a gardée, cette photo ou une autre qui la bat. */
    suspend fun accuserPhoto(photo: Photo, enPlace: JsonObject, heure: Long): Unit = withContext(contexte) {
        base.transaction {
            requetes.retirerPhotoDeLaFile(photo.cle)
            lirePhoto(enPlace)?.let { poser(Entite.Produit.code, photo.fiche, PHOTO, enPlace, it.hlc) }
            noterHeure(heure)
        }
    }

    /** Refusée par le serveur : gardée, plus envoyée (ERR-03). */
    suspend fun mettrePhotoDeCote(photo: Photo): Unit = withContext(contexte) { requetes.mettrePhotoDeCote(photo.cle) }

    /** Son fichier a disparu du téléphone : il n'y a plus rien à envoyer. */
    suspend fun oublierPhoto(photo: Photo): Unit = withContext(contexte) { requetes.retirerPhotoDeLaFile(photo.cle) }

    /** Les photos que le serveur a posées sur les fiches. */
    suspend fun photosDesFiches(): List<Photo> = withContext(contexte) {
        requetes.photosDesFiches().executeAsList().mapNotNull { lirePhoto(Json.parseToJsonElement(it)) }
    }

    suspend fun photosEnFile(): List<Photo> = withContext(contexte) {
        requetes.fileDePhotos().executeAsList().map { Photo(it.cle) }
    }

    // --- Côté synchro ---

    suspend fun lot(): List<LigneEnvoi> = withContext(contexte) {
        requetes.aEnvoyer(LOT).executeAsList().map(::ligne)
    }

    suspend fun curseur(): Long = withContext(contexte) { lire(CURSEUR)?.toLong() ?: 0 }

    suspend fun accuser(ids: List<String>, heure: Long): Unit = withContext(contexte) {
        base.transaction {
            ids.forEach { requetes.retirerDeLaFile(it) }
            noterHeure(heure)
        }
    }

    /**
     * Garde une mutation refusée sans plus l'envoyer (ERR-03). Si c'est la création d'une fiche, toute la suite de
     * la fiche est mise de côté avec elle : le serveur ne connaît pas la fiche et refuserait chaque ligne.
     */
    suspend fun mettreDeCote(id: String): Unit = withContext(contexte) {
        base.transaction {
            val ligne = requetes.ligneDeLaFile(id).executeAsOneOrNull() ?: return@transaction
            if (porteLaCreation(ligne.champs)) {
                requetes.mettreLaFicheDeCote(ligne.fiche)
                requetes.mettreLaPhotoDeLaFicheDeCote(ligne.fiche)
            } else {
                requetes.mettreDeCote(id)
            }
        }
    }

    /** Applique une page du pull et avance le curseur, ensemble. */
    suspend fun recevoir(changements: List<Changement>, curseur: Long, heure: Long): Unit = withContext(contexte) {
        base.transaction {
            changements.forEach { c ->
                poser(c.entite, c.fiche, c.champ, c.valeur, c.hlc)
                if (c.hlc > (lire(HLC) ?: "") && Hlc.lire(c.hlc) != null) requetes.regler(HLC, c.hlc)
            }
            requetes.regler(CURSEUR, curseur.toString())
            noterHeure(heure)
        }
    }

    suspend fun arreter(arret: Arret, version: String): Unit = withContext(contexte) {
        requetes.regler(ARRET, "${arret.name}:$version")
    }

    /** L'arrêt en cours pour cette version de l'app : une erreur de l'app ne vaut que pour la sienne (ERR-03). */
    suspend fun arretPour(version: String): Arret? = withContext(contexte) {
        val ligne = lire(ARRET) ?: return@withContext null
        lireArret(ligne)?.takeIf { it == Arret.NonAutorise || ligne.substringAfter(':') == version }
    }

    suspend fun reprendre(): Unit = withContext(contexte) { requetes.oublier(ARRET) }

    // --- Dans une transaction ---

    private fun ecrire(entite: String, id: String, champs: Map<String, JsonElement>) {
        val hlc = avancerHlc()
        champs.forEach { (champ, valeur) -> poser(entite, id, champ, valeur, hlc) }
        val mutation = nouvelIdentifiant()
        requetes.ajouterALaFile(mutation, entite, id, hlc, JsonObject(champs).toString())
        if (requetes.refuseesDeLaFiche(id).executeAsList().any(::porteLaCreation)) requetes.mettreDeCote(mutation)
    }

    private fun avancerHlc(): String {
        val horloge = maintenant() + (lire(ECART)?.toLong() ?: 0)
        return Hlc.suivante(lire(HLC)?.let(Hlc::lire), horloge, appareil()).toString().also { requetes.regler(HLC, it) }
    }

    private fun aUnePhoto(fiche: String): Boolean =
        requetes.champEnPlace(fiche, PHOTO).executeAsOneOrNull() != null || requetes.photoEnFile(fiche).executeAsOneOrNull() != null

    private fun porteLaCreation(champs: String): Boolean = CREATION in Json.parseToJsonElement(champs).jsonObject

    /**
     * Fusion par champ : l'HLC la plus grande gagne (SYN-05, SYN-06). Une pierre tombale efface la fiche et
     * rien n'y revient (SYN-08). La date de création se pose une fois (LIS-06). La photo est arbitrée par le serveur :
     * sa valeur est prise telle quelle (docs/contrat-synchro.md).
     */
    private fun poser(entite: String, id: String, champ: String, valeur: JsonElement, hlc: String) {
        if (requetes.champEnPlace(id, SUPPRIMEE).executeAsOneOrNull() != null) return
        val enPlace = requetes.champEnPlace(id, champ).executeAsOneOrNull()
        if (enPlace != null && champ != PHOTO && (champ == CREATION || hlc <= enPlace)) return
        if (champ == SUPPRIMEE) {
            requetes.effacerChamps(id)
            requetes.oublierLaPhotoDeLaFiche(id)
        }
        requetes.creerFiche(id, entite)
        requetes.ecrireChamp(id, champ, valeur.toString(), hlc)
    }

    private fun estPresente(id: String): Boolean =
        requetes.entiteDeLaFiche(id).executeAsOneOrNull() != null &&
            requetes.champEnPlace(id, SUPPRIMEE).executeAsOneOrNull() == null

    private fun entiteDe(id: String): String = requetes.entiteDeLaFiche(id).executeAsOne()

    // L'écart est mesuré à la réception de la réponse : il garde la durée du trajet retour, négligée.
    private fun noterHeure(heure: Long) {
        requetes.regler(ECART, (heure - maintenant()).toString())
    }

    private fun appareil(): String = lire(APPAREIL) ?: nouvelIdentifiant().also { requetes.regler(APPAREIL, it) }

    @OptIn(ExperimentalUuidApi::class)
    private fun nouvelIdentifiant(): String = Uuid.random().toString()

    private fun lire(cle: String): String? = requetes.reglage(cle).executeAsOneOrNull()

    // --- Lecture ---

    private fun <T> fiches(entite: Entite, lire: (String, String, Map<String, JsonElement>) -> T): Flow<List<T>> =
        requetes.champsDesFiches(entite.code, entite.code).asFlow().mapToList(contexte).map { lignes ->
            lignes.groupBy { it.fiche }.map { (id, champs) ->
                lire(
                    id,
                    champs.first { it.champ == CREATION }.hlc,
                    champs.associate { it.champ to Json.parseToJsonElement(it.valeur) },
                )
            }
        }

    /** Celle que le serveur gardera : une photo en attente s'affiche tout de suite, sauf une image d'OFF déjà battue. */
    private fun photoAffichee(champs: Map<String, JsonElement>): Photo? {
        val recue = lirePhoto(champs[PHOTO])
        val locale = lirePhoto(champs[PHOTO_LOCALE]) ?: return recue
        return if (recue == null || locale.bat(recue)) locale else recue
    }

    private fun ligne(l: Outbox) = LigneEnvoi(l.id, l.entite, l.fiche, l.hlc, Json.parseToJsonElement(l.champs).jsonObject)

    private fun nomDe(fiche: String, entite: String, champs: String): String {
        val enPlace = requetes.champsDeLaFiche(fiche).executeAsList().firstOrNull { it.champ == "nom" }?.valeur
        val nom = enPlace?.let { mapOf("nom" to Json.parseToJsonElement(it)) } ?: Json.parseToJsonElement(champs).jsonObject
        return nom.texte("nom").ifBlank { if (entite == Entite.Recette.code) "Recette sans nom" else Listes.A_COMPLETER }
    }

    private fun lireArret(ligne: String): Arret? = Arret.entries.find { it.name == ligne.substringBefore(':') }

    private companion object {
        const val CREATION = "creation"
        const val SUPPRIMEE = "supprimee"
        const val PHOTO = "photo"

        // Pas un champ de la fiche : la photo en attente d'envoi, jointe par la requête `champsDesFiches`.
        const val PHOTO_LOCALE = "photo_locale"

        // Clés de la table `reglage`.
        const val HLC = "hlc"
        const val ECART = "ecart"
        const val APPAREIL = "appareil"
        const val CURSEUR = "curseur"
        const val ARRET = "arret"

        // Borne du serveur : 100 mutations et 500 champs (docs/contrat-synchro.md). Une mutation de l'app porte au
        // plus 9 champs depuis la tranche 2 (création d'un produit scanné) : 50 mutations restent sous les 500 champs.
        const val LOT = 50L
    }
}

private fun Map<String, JsonElement>.texte(champ: String): String = (this[champ] as? JsonPrimitive)?.contentOrNull ?: ""

private fun Map<String, JsonElement>.note(): Note? = texte("note").let { code -> Note.entries.find { it.code == code } }

internal fun Source.enJson(): JsonObject = JsonObject(
    buildMap {
        put("type", JsonPrimitive(type.code))
        val champs = when (type) {
            TypeSource.Insta -> listOf("lien" to lien)
            TypeSource.Livre -> listOf("livre" to livre, "page" to page)
            TypeSource.Adaptee -> listOf("origine" to origine)
        }
        champs.forEach { (nom, texte) -> if (texte.isNotEmpty()) put(nom, JsonPrimitive(texte)) }
    },
)

private fun lirePhoto(valeur: JsonElement?): Photo? =
    (valeur as? JsonObject)?.texte("cle")?.takeIf { it.isNotEmpty() }?.let(::Photo)

private fun lireSource(valeur: JsonElement?): Source? {
    val bloc = valeur as? JsonObject ?: return null
    val type = TypeSource.entries.find { it.code == bloc.texte("type") } ?: return null
    return Source(type, bloc.texte("lien"), bloc.texte("livre"), bloc.texte("page"), bloc.texte("origine"))
}
