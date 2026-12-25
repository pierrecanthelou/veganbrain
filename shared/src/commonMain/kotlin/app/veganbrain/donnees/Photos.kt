package app.veganbrain.donnees

import app.veganbrain.domaine.LecteurImage
import app.veganbrain.domaine.Photo
import app.veganbrain.domaine.ReductionPhoto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlin.coroutines.CoroutineContext

/** Les photos sur ce téléphone : leurs fichiers, et leur place dans la base (SYN-12). */
internal class Photos(
    private val depot: Depot,
    private val fichiers: FichiersPhotos,
    private val lecteur: LecteurImage,
    private val contexte: CoroutineContext,
) {
    // Un fichier est écrit avant sa ligne en base : sans verrou, le ménage passé entre les deux l'effacerait.
    private val verrou = Mutex()

    /** Change à chaque photo rangée : les écrans relisent alors les chemins. */
    val arrivees: StateFlow<Int> get() = _arrivees.asStateFlow()
    private val _arrivees = MutableStateFlow(0)

    /** Le chemin du fichier, absent tant que la photo n'est pas sur ce téléphone. */
    fun chemin(photo: Photo): String? = fichiers.chemin(photo).takeIf { fichiers.existe(photo) }

    /** Réduit une image en JPEG prêt à l'envoi. Nul si elle est illisible. */
    suspend fun preparer(brut: ByteArray): ByteArray? = withContext(contexte) {
        lecteur.ouvrir(brut)?.let(ReductionPhoto::reduire)
    }

    /**
     * Donne au produit une photo déjà réduite et la met en file. Faux si le produit n'est plus là, si l'image d'OFF
     * trouve une photo en place (FPR-09, SCN-14), ou si le téléphone n'a pas pu écrire le fichier.
     */
    suspend fun ajouter(fiche: String, jpeg: ByteArray, off: Boolean): Boolean = withContext(contexte) {
        verrou.withLock {
            val photo = Photo(fiche, depot.nouvelleHlc(), off)
            try {
                fichiers.ecrire(photo, jpeg)
            } catch (_: IOException) {
                return@withLock false
            }
            val gardee = depot.mettrePhotoEnFile(photo)
            faireLeMenage()
            if (gardee) _arrivees.update { it + 1 }
            gardee
        }
    }

    /** Range une photo reçue du serveur. */
    suspend fun ranger(photo: Photo, jpeg: ByteArray): Unit = withContext(contexte) {
        verrou.withLock { fichiers.ecrire(photo, jpeg) }
        _arrivees.update { it + 1 }
    }

    suspend fun lire(photo: Photo): ByteArray? = withContext(contexte) { fichiers.lire(photo) }

    /** Les photos des fiches que ce téléphone n'a pas encore. */
    suspend fun manquantes(): List<Photo> = withContext(contexte) { depot.photosDesFiches().filterNot(fichiers::existe) }

    /** Efface les fichiers qu'aucune fiche ne montre plus : photo remplacée, fiche supprimée (SUP-03). */
    suspend fun nettoyer(): Unit = withContext(contexte) { verrou.withLock { faireLeMenage() } }

    private suspend fun faireLeMenage() = fichiers.garder((depot.photosDesFiches() + depot.photosEnFile()).toSet())
}
