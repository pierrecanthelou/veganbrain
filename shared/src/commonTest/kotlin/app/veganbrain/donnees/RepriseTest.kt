package app.veganbrain.donnees

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** ERR-04 (docs/criteres.md) : 30 s, doublé à chaque échec, plafonné à 15 min, remis à zéro au succès. */
@OptIn(ExperimentalCoroutinesApi::class)
class RepriseTest {
    private var issue: Issue = Issue.Passagere
    private val essais = mutableListOf<Long>()

    private fun TestScope.demarrer() = Reprise(backgroundScope) {
        essais += currentTime / 1000
        issue
    }.also { it.toutDeSuite(); runCurrent() }

    @Test
    fun delaiCroissantPuisPlafonne() = runTest {
        demarrer()
        advanceTimeBy(3_700_000)
        assertEquals(listOf(0L, 30, 90, 210, 450, 930, 1830, 2730, 3630), essais)
    }

    @Test
    fun unSuccesRemetLeDelaiAZero() = runTest {
        val reprise = demarrer()
        advanceTimeBy(91_000)
        assertEquals(listOf(0L, 30, 90), essais)
        issue = Issue.Reussie
        reprise.toutDeSuite()
        advanceTimeBy(3_600_000)
        assertEquals(4, essais.size)
        issue = Issue.Passagere
        reprise.toutDeSuite()
        advanceTimeBy(31_000)
        assertEquals(30, essais[5] - essais[4])
    }

    @Test
    fun lePremierPlanNAttendPasLaFinDuDelai() = runTest {
        val reprise = demarrer()
        advanceTimeBy(1_000_000)
        val avant = essais.size
        reprise.toutDeSuite()
        runCurrent()
        assertEquals(avant + 1, essais.size)
    }

    /** Choix annoncé : une écriture locale lance la synchro, mais n'abrège pas un délai après un échec. */
    @Test
    fun uneEcritureLanceLaSynchroSansAbregerLeDelai() = runTest {
        val reprise = demarrer()
        reprise.apresEcriture()
        advanceTimeBy(29_000)
        assertEquals(1, essais.size)
        issue = Issue.Reussie
        advanceTimeBy(10_000)
        assertEquals(3, essais.size, "l'essai prévu, puis celui de l'écriture gardée")
        reprise.apresEcriture()
        runCurrent()
        assertEquals(4, essais.size)
    }
}
