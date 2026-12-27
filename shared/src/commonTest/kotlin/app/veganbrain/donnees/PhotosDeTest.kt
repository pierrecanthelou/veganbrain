package app.veganbrain.donnees

import app.veganbrain.domaine.Dimensions
import app.veganbrain.domaine.ImageOuverte
import app.veganbrain.domaine.LecteurImage
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Un dossier neuf par test, sous le dossier temporaire de la machine. */
@OptIn(ExperimentalUuidApi::class)
internal fun dossierDeTest(): String = Path(SystemTemporaryDirectory, "photos-test-${Uuid.random()}").toString()

internal fun jpegDeTest(marque: Int = 0): ByteArray = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), marque.toByte())

/** Lit tout ce qui n'est pas vide, et rend l'image telle quelle. */
internal val lecteurDeTest = LecteurImage { octets ->
    if (octets.isEmpty()) {
        null
    } else {
        object : ImageOuverte {
            override val dimensions = Dimensions(400, 400)

            override fun enJpeg(dimensions: Dimensions, qualite: Int) = octets
        }
    }
}

internal fun TestScope.photosDeTest(depot: Depot, dossier: String = dossierDeTest()) =
    Photos(depot, FichiersPhotos(dossier), lecteurDeTest, StandardTestDispatcher(testScheduler))
