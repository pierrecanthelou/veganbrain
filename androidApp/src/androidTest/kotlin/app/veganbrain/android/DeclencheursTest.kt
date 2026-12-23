package app.veganbrain.android

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.veganbrain.presentation.Declencheurs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** SYN-11 (niveau N) : Android appelle bien ce qui lance la synchro. Ce qu'elle fait ensuite est vu par LiaisonTest. */
@RunWith(AndroidJUnit4::class)
class DeclencheursTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VeganBrainApp
    private val origine = app.declencheurs
    private val premiersPlans = AtomicInteger()
    private val tache = CountDownLatch(1)

    @Before
    fun remplacer() {
        val faux = object : Declencheurs {
            override fun premierPlan() { premiersPlans.incrementAndGet() }
            override fun reseauRevenu() = Unit
            override suspend fun tachePeriodique() = tache.countDown()
        }
        app.declencheurs = { faux }
    }

    @After
    fun retablir() {
        app.declencheurs = origine
    }

    @Test
    fun chaquePassageAuPremierPlan() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals("au lancement", 1, premiersPlans.get())
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertEquals("au retour", 2, premiersPlans.get())
        }
    }

    /** L'émulateur a un réseau : Android le signale dès l'inscription. Une vraie coupure n'est pas jouée ici. */
    @Test
    fun reseauDisponible() {
        val revenu = CountDownLatch(1)
        app.suivreLeReseau(revenu::countDown)
        assertTrue("aucun réseau signalé", revenu.await(10, TimeUnit.SECONDS))
    }

    @Test
    fun tachePeriodiqueProgrammee() {
        val taches = WorkManager.getInstance(app).getWorkInfosForUniqueWork("synchro").get(10, TimeUnit.SECONDS)
        val programmee = taches.single { !it.state.isFinished }
        assertEquals(TimeUnit.MINUTES.toMillis(15), programmee.periodicityInfo?.repeatIntervalMillis)
        assertEquals(NetworkType.CONNECTED, programmee.constraints.requiredNetworkType)
    }

    @Test
    fun laTacheLanceLaSynchro() {
        WorkManager.getInstance(app).enqueue(OneTimeWorkRequestBuilder<TacheSynchro>().build())
        assertTrue("la tâche n'a pas lancé la synchro", tache.await(20, TimeUnit.SECONDS))
    }
}
