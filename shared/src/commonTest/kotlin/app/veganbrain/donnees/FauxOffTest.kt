package app.veganbrain.donnees

import app.veganbrain.domaine.CodeBarres
import app.veganbrain.domaine.ProduitOff
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FauxOffTest {
    @Test
    fun sesCodesPassentLaSaisieEtDonnentLesTroisIssues() = runTest {
        val off = FauxOff()
        listOf(FauxOff.TROUVE, FauxOff.INCONNU, FauxOff.SANS_REPONSE).forEach { assertTrue(CodeBarres.accepte(it), it) }
        assertEquals(ReponseOff.Trouve(ProduitOff("Tofu fumé d'essai", "Atelier d'essai", "Tofu")), off.lire(FauxOff.TROUVE))
        assertEquals(ReponseOff.Inconnu, off.lire(FauxOff.INCONNU))
        assertEquals(ReponseOff.SansReponse, off.lire(FauxOff.SANS_REPONSE))
        assertEquals(ReponseOff.Inconnu, off.lire("3017620422003"))
    }
}
