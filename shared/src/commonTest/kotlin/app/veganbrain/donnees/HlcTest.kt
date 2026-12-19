package app.veganbrain.donnees

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SYN-07 (docs/criteres.md) : l'HLC d'un appareil ne recule jamais. Forme : docs/contrat-synchro.md. */
class HlcTest {
    @Test
    fun formeDuContrat() {
        val hlc = Hlc(1_797_148_800_000, 1, "appareil-a")
        assertEquals("001797148800000-00001-appareil-a", hlc.toString())
        assertEquals(hlc, Hlc.lire("001797148800000-00001-appareil-a"))
        listOf("", "1-1-a", "001797148800000-00001-", "00179714880000x-00001-a", "001797148800000_00001-a").forEach {
            assertNull(Hlc.lire(it), it)
        }
    }

    @Test
    fun suitLHorlogePuisLeCompteur() {
        val premiere = Hlc.suivante(null, 1000, "a")
        assertEquals(Hlc(1000, 0, "a"), premiere)
        assertEquals(Hlc(1000, 1, "a"), Hlc.suivante(premiere, 1000, "a"))
        assertEquals(Hlc(1001, 0, "a"), Hlc.suivante(Hlc(1000, 7, "a"), 1001, "a"))
    }

    @Test
    fun horlogeReculeeDUneHeure() {
        val avant = Hlc(3_600_000, 4, "a")
        val apres = Hlc.suivante(avant, 0, "a")
        assertEquals(Hlc(3_600_000, 5, "a"), apres)
        assertTrue(apres.toString() > avant.toString())
    }

    @Test
    fun depasseUneHlcRecueDUnAutreAppareil() {
        val recue = Hlc(5000, 2, "z")
        assertTrue(Hlc.suivante(recue, 3000, "a").toString() > recue.toString())
    }

    @Test
    fun compteurPlein() {
        assertEquals(Hlc(1001, 0, "a"), Hlc.suivante(Hlc(1000, 99_999, "a"), 1000, "a"))
    }
}
