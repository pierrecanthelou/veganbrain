package app.veganbrain.domaine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * SCN-03 : après une lecture, le scan ignore ce code tant qu'il reste dans le cadre ; il redevient lisible 2 s
 * après sa sortie du cadre. Un autre code est lu tout de suite. Le scanner donne, à chaque image, les codes vus.
 */
class FiltreDeLectureTest {
    private val a = "2000000000008"
    private val b = "20000004"

    @Test
    fun unCodeEstLuUneFoisTantQuIlResteDansLeCadre() {
        val filtre = FiltreDeLecture()
        assertEquals(a, filtre.images(setOf(a), 0))
        assertNull(filtre.images(setOf(a), 100))
        assertNull(filtre.images(setOf(a), 60_000), "toujours dans le cadre une minute plus tard")
    }

    @Test
    fun ilRedevientLisibleDeuxSecondesApresSaSortie() {
        val filtre = FiltreDeLecture()
        filtre.images(setOf(a), 0)
        assertNull(filtre.images(emptySet(), 1_000), "sorti du cadre à 1 s")
        assertNull(filtre.images(setOf(a), 2_999), "remontré 1,999 s après sa sortie")
        assertNull(filtre.images(emptySet(), 3_000), "ressorti à 3 s")
        assertEquals(a, filtre.images(setOf(a), 5_000), "remontré 2 s après sa dernière sortie")
    }

    @Test
    fun unAutreCodeEstLuToutDeSuite() {
        val filtre = FiltreDeLecture()
        filtre.images(setOf(a), 0)
        assertEquals(b, filtre.images(setOf(a, b), 10))
        assertNull(filtre.images(setOf(a, b), 20))
    }

    @Test
    fun auRetourSurLeScanLeCodePrecedentResteIgnore() {
        val filtre = FiltreDeLecture()
        filtre.images(setOf(a), 0)
        // L'écran suivant cache le scan : aucune image pendant ce temps.
        filtre.retourSurLeScan()
        assertNull(filtre.images(setOf(a), 30_000), "code A toujours dans le cadre au retour")
        assertNull(filtre.images(emptySet(), 31_000))
        assertEquals(a, filtre.images(setOf(a), 33_000), "sorti depuis 2 s puis remontré")
    }

    @Test
    fun unCodeSaisiALaMainCompteCommeLu() {
        val filtre = FiltreDeLecture()
        filtre.saisi(a)
        filtre.retourSurLeScan()
        assertNull(filtre.images(setOf(a), 0), "le code saisi, montré au retour, est ignoré comme un code lu")
    }
}
