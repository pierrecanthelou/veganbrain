package app.veganbrain.domaine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SYN-12 : réduction avant l'envoi, avec un encodeur simulé. Les exemples sont ceux de la ligne. */
class ReductionPhotoTest {
    private class Essai(val dimensions: Dimensions, val qualite: Int)

    private val essais = mutableListOf<Essai>()

    private fun reduire(largeur: Int, hauteur: Int, taille: (Essai) -> Int?): ByteArray? =
        ReductionPhoto.reduire(
            object : ImageOuverte {
                override val dimensions = Dimensions(largeur, hauteur)

                override fun enJpeg(dimensions: Dimensions, qualite: Int): ByteArray? =
                    taille(Essai(dimensions, qualite).also { essais += it })?.let(::ByteArray)
            },
        )

    private fun dernier() = essais.last().let { Triple(it.dimensions.largeur, it.dimensions.hauteur, it.qualite) }

    @Test
    fun uneGrandePhotoPasseA1600() {
        assertEquals(500_000, reduire(4_000, 3_000) { 500_000 }?.size)
        assertEquals(Triple(1_600, 1_200, 85), dernier())
        reduire(3_000, 4_000) { 500_000 }
        assertEquals(Triple(1_200, 1_600, 85), dernier(), "en hauteur aussi")
    }

    @Test
    fun unePetiteImageNEstPasAgrandie() {
        reduire(400, 400) { 50_000 }
        assertEquals(Triple(400, 400, 85), dernier())
    }

    @Test
    fun laQualiteBaisseAvantLaTaille() {
        val jpeg = reduire(4_000, 3_000) { mapOf(85 to 2_400_000, 70 to 2_100_000, 50 to 1_900_000)[it.qualite] }
        assertEquals(1_900_000, jpeg?.size)
        assertEquals(Triple(1_600, 1_200, 50), dernier())
        assertEquals(listOf(85, 70, 50), essais.map { it.qualite })
    }

    @Test
    fun puisLePlusGrandCotePerdUnQuart() {
        reduire(4_000, 3_000) { if (it.dimensions.largeur > 1_200) 2_000_001 else 2_000_000 }
        assertEquals(Triple(1_200, 900, 50), dernier())
    }

    @Test
    fun uneImageTresEtroiteGardeUnPixel() {
        reduire(10_000, 2) { 1_000 }
        assertEquals(Triple(1_600, 1, 85), dernier())
    }

    @Test
    fun laBoucleSArreteToujours() {
        assertNull(reduire(4_000, 3_000) { 3_000_000 })
        assertTrue(essais.size < 40)
        assertNull(reduire(4_000, 3_000) { null }, "la plateforme n'encode pas")
    }
}
