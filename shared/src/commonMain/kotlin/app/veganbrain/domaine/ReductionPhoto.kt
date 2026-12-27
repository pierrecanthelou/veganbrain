package app.veganbrain.domaine

import kotlin.math.max
import kotlin.math.roundToInt

data class Dimensions(val largeur: Int, val hauteur: Int)

/** Une image décodée par la plateforme, déjà tournée dans le bon sens. */
interface ImageOuverte {
    val dimensions: Dimensions

    /** JPEG aux dimensions données, qualité de 1 à 100. Nul si la plateforme échoue. */
    fun enJpeg(dimensions: Dimensions, qualite: Int): ByteArray?
}

/** Le décodeur de la plateforme. Nul si les octets ne sont pas une image qu'elle sait lire. */
fun interface LecteurImage {
    fun ouvrir(octets: ByteArray): ImageOuverte?
}

/**
 * Réduction d'une photo avant son envoi (SYN-12) : 1 600 px au plus sur le plus grand côté, sans agrandir, en JPEG de
 * qualité 85, puis 70, puis 50 au-delà de 2 000 000 octets (SYN-16) ; encore au-delà, le plus grand côté perd un quart,
 * à la qualité 50, autant de fois qu'il faut.
 */
object ReductionPhoto {
    const val COTE_MAX = 1_600
    const val TAILLE_MAX = 2_000_000
    private val QUALITES = listOf(85, 70, 50)

    fun reduire(image: ImageOuverte): ByteArray? {
        val origine = image.dimensions
        var cote = minOf(max(origine.largeur, origine.hauteur), COTE_MAX)
        for (qualite in QUALITES) {
            val jpeg = image.enJpeg(aux(origine, cote), qualite) ?: return null
            if (jpeg.size <= TAILLE_MAX) return jpeg
        }
        while (cote > 1) {
            cote = cote * 3 / 4
            val jpeg = image.enJpeg(aux(origine, cote), QUALITES.last()) ?: return null
            if (jpeg.size <= TAILLE_MAX) return jpeg
        }
        return null
    }

    private fun aux(origine: Dimensions, cote: Int): Dimensions {
        val plusGrand = max(origine.largeur, origine.hauteur)
        fun reduit(valeur: Int) = (valeur.toDouble() * cote / plusGrand).roundToInt().coerceAtLeast(1)
        return Dimensions(reduit(origine.largeur), reduit(origine.hauteur))
    }
}
