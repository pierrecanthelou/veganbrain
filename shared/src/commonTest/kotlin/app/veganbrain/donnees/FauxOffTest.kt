package app.veganbrain.donnees

import app.veganbrain.domaine.CodeBarres
import app.veganbrain.domaine.ProduitOff
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FauxOffTest {
    @Test
    fun sesCodesPassentLaSaisieEtDonnentLesTroisIssues() = runTest {
        val off = FauxOff()
        listOf(FauxOff.TROUVE, FauxOff.INCONNU, FauxOff.SANS_REPONSE).forEach { assertTrue(CodeBarres.accepte(it), it) }
        val trouve = ProduitOff("Tofu fumé d'essai", "Atelier d'essai", "Tofu", FauxOff.IMAGE)
        assertEquals(ReponseOff.Trouve(trouve), off.lire(FauxOff.TROUVE))
        assertEquals(0xD8.toByte(), off.image(FauxOff.IMAGE)?.get(1), "un JPEG")
        assertNull(off.image("ailleurs"))
        assertEquals(ReponseOff.Inconnu, off.lire(FauxOff.INCONNU))
        assertEquals(ReponseOff.SansReponse, off.lire(FauxOff.SANS_REPONSE))
        assertEquals(ReponseOff.Inconnu, off.lire("3017620422003"))
    }
}
