package app.veganbrain.donnees

import app.veganbrain.domaine.Photo
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/**
 * Les photos en fichiers (kotlinx-io 0.9.3, tiré par Ktor), un par clé : celles en attente d'envoi et le cache des autres
 * (SYN-12). Le dossier ne doit pas être un cache que le système vide : une photo en attente n'existe nulle part ailleurs.
 */
internal class FichiersPhotos(private val dossier: String) {
    private val disque = SystemFileSystem

    fun chemin(photo: Photo): String = fichier(photo.cle).toString()

    fun existe(photo: Photo): Boolean = disque.exists(fichier(photo.cle))

    /** Écrit à côté puis renomme : un arrêt en cours d'écriture ne laisse pas une image tronquée sous une clé. */
    fun ecrire(photo: Photo, octets: ByteArray) {
        disque.createDirectories(Path(dossier))
        val provisoire = Path(dossier, nom(photo.cle) + PROVISOIRE)
        disque.sink(provisoire).buffered().use { it.write(octets) }
        disque.atomicMove(provisoire, fichier(photo.cle))
    }

    fun lire(photo: Photo): ByteArray? =
        if (existe(photo)) disque.source(fichier(photo.cle)).buffered().use { it.readByteArray() } else null

    /** Efface tout ce qui n'est pas dans `gardees`. Un échec laisse le fichier au prochain passage. */
    fun garder(gardees: Set<Photo>) {
        val noms = gardees.map { nom(it.cle) }.toSet()
        try {
            if (!disque.exists(Path(dossier))) return
            disque.list(Path(dossier)).filter { it.name !in noms }.forEach { disque.delete(it, mustExist = false) }
        } catch (_: IOException) {
            // Au prochain passage.
        }
    }

    private fun fichier(cle: String) = Path(dossier, nom(cle))

    private fun nom(cle: String) = cle.replace('/', '_') + ".jpg"

    private companion object {
        const val PROVISOIRE = ".partiel"
    }
}
