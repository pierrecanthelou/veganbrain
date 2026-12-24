package app.veganbrain.donnees

import app.veganbrain.domaine.Entite
import app.veganbrain.presentation.CarnetIntention
import app.veganbrain.presentation.CarnetPresenter
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SYN-18, côté téléphone : le code, le rangement du jeton, et ce qui lance la synchro (SYN-11). Code et jeton fictifs. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiaisonTest {
    private class CoffreDeTest(var secret: String? = null, var ouvert: Boolean = true) : Coffre {
        override fun lire() = secret
        override fun ranger(secret: String): Boolean = ouvert.also { if (it) this.secret = secret }
    }

    private class Requete(val chemin: String, val jeton: String?, val corps: String)

    private val recues = mutableListOf<Requete>()
    private val coffre = CoffreDeTest()
    private lateinit var depot: Depot
    private lateinit var presenter: CarnetPresenter
    private var repondreALaLiaison: MockRequestHandleScope.() -> HttpResponseData =
        { respond("""{"jeton":"jeton-de-test","carnet":"commun"}""") }
    private var statutSynchro = HttpStatusCode.OK

    private val etat get() = presenter.etat.value
    private val chemins get() = recues.map { it.chemin }

    private fun essai(corps: suspend TestScope.() -> Unit) = runTest {
        depot = Depot(piloteDeTest(), StandardTestDispatcher(testScheduler))
        presenter = ouvrir()
        laisserFaire()
        corps()
    }

    private fun TestScope.ouvrir(): CarnetPresenter {
        val contexte = StandardTestDispatcher(testScheduler)
        val config = MockEngineConfig().apply { dispatcher = contexte }
        config.addHandler { requete ->
            val corps = requete.body.toByteArray().decodeToString()
            recues += Requete(requete.url.encodedPath, requete.headers["Authorization"], corps)
            when (requete.url.encodedPath) {
                "/api/v3/product/2000000000008.json" -> respond(
                    """{"code":"2000000000008","product":{"product_name_fr":"Steak de seitan grillé"},""" +
                        """"result":{"id":"product_found"},"status":"success"}""",
                )
                "/appareils" -> repondreALaLiaison()
                "/sync/push" -> {
                    val ids = Json.parseToJsonElement(corps).jsonObject.getValue("mutations").jsonArray
                        .map { it.jsonObject.getValue("id") }
                    respond("""{"acceptees":$ids,"heure":0}""", statutSynchro)
                }
                else -> respond("""{"changements":[],"curseur":0,"reste":false,"heure":0}""", statutSynchro)
            }
        }
        val moteur = MockEngine(config)
        val off = OpenFoodFacts(moteur, "https://off.exemple.invalid", "1", "contact@exemple.invalid")
        val telephone = Telephone(moteur, depot, coffre, "https://api.veganbrain.invalid", "1", contexte, backgroundScope, off)
        return CarnetPresenter(depot, backgroundScope, telephone)
    }

    // Le présentateur et la synchro vivent dans `backgroundScope`, que advanceUntilIdle ne suit pas seul. Une seconde :
    // assez pour tout ce qui est en cours, trop peu pour le premier délai de reprise (30 s, ERR-04).
    private fun TestScope.laisserFaire() = advanceTimeBy(1_000)

    private fun TestScope.faire(vararg intentions: CarnetIntention) {
        intentions.forEach(presenter::envoyer)
        laisserFaire()
    }

    private fun TestScope.ajouter(nom: String) =
        faire(CarnetIntention.Ajouter(Entite.Produit), CarnetIntention.ChangerNom(nom), CarnetIntention.Valider)

    private fun TestScope.relier(code: String = "7k3p-m9xd") =
        faire(CarnetIntention.OuvrirLiaison, CarnetIntention.ChangerCode(code), CarnetIntention.Relier)

    @Test
    fun leCodeSeLitCommeOnLeTape() {
        assertEquals("7K3PM9XD", CodeLiaison.lire(" 7k3p-m9xd "))
        assertEquals("01100000", CodeLiaison.lire("oil00000"))
        listOf("", "7K3PM9X", "7K3PM9XDD", "7K3PM9XU", "7K3PM9X!").forEach { assertNull(CodeLiaison.lire(it), it) }
    }

    @Test
    fun relierEnvoieLaFileEtGardeLeJeton() = essai {
        ajouter("Tofu fumé")
        assertTrue(etat.aRelier)
        assertEquals(emptyList(), chemins, "sans liaison, rien ne part")
        relier()
        assertNull(etat.liaison, "la feuille se ferme")
        assertFalse(etat.aRelier)
        assertFalse(etat.nonSynchronise)
        assertEquals(listOf("/appareils", "/sync/push", "/sync/pull"), chemins)
        assertNull(recues.first().jeton)
        assertEquals(listOf("Bearer jeton-de-test"), recues.drop(1).map { it.jeton }.distinct())

        // Le serveur enregistre l'identifiant qui finit les HLC déjà posées (contrat-synchro.md).
        val demande = Json.parseToJsonElement(recues[0].corps).jsonObject
        assertEquals(setOf("code", "appareil"), demande.keys)
        assertEquals("7K3PM9XD", demande.getValue("code").jsonPrimitive.content)
        val mutation = Json.parseToJsonElement(recues[1].corps).jsonObject.getValue("mutations").jsonArray.single().jsonObject
        assertEquals("commun", mutation.getValue("carnet").jsonPrimitive.content)
        assertTrue(mutation.getValue("hlc").jsonPrimitive.content.endsWith("-" + demande.getValue("appareil").jsonPrimitive.content))
    }

    /** SCN-14 : l'essai de préremplissage part après une réception de la synchro, pas avant. */
    @Test
    fun lePreremplissagePartApresUneReceptionDeLaSynchro() = essai {
        val id = depot.creer(Entite.Produit, mapOf("code_barres" to JsonPrimitive("2000000000008")), preremplir = "2000000000008")
        presenter.premierPlan()
        laisserFaire()
        assertEquals(emptyList(), chemins, "sans liaison, ni synchro ni OFF")
        relier()
        assertEquals(listOf("/appareils", "/sync/push", "/sync/pull", "/api/v3/product/2000000000008.json"), chemins.take(4))
        assertEquals(JsonPrimitive("Steak de seitan grillé"), depot.champs(id)["nom"])
        assertTrue(depot.fileDePreremplissage().isEmpty())
        assertEquals("/sync/push", chemins.getOrNull(4), "le nom prérempli part au serveur")
    }

    /** SYN-11 : premier plan et retour du réseau, un push puis un pull ; après une écriture aussi. */
    @Test
    fun ceQuiLanceLaSynchro() = essai {
        relier()
        val lancements = listOf<suspend TestScope.() -> Unit>(
            { presenter.premierPlan() },
            { presenter.reseauRevenu() },
            { presenter.tachePeriodique() },
        )
        lancements.forEachIndexed { i, lancer ->
            statutSynchro = HttpStatusCode.ServiceUnavailable
            ajouter("Produit $i")
            statutSynchro = HttpStatusCode.OK
            recues.clear()
            lancer()
            laisserFaire()
            assertEquals(listOf("/sync/push", "/sync/pull"), chemins.take(2), "SYN-11 : lancement $i")
            assertFalse(etat.nonSynchronise)
        }
        // La tâche périodique n'a pas levé le délai de reprise ouvert par la dernière panne (ERR-04).
        presenter.premierPlan()
        laisserFaire()
        recues.clear()
        ajouter("Encore un")
        assertEquals(listOf("/sync/push", "/sync/pull"), chemins, "après une écriture")
    }

    @Test
    fun lAccesSurvitAUnRedemarrage() = essai {
        relier()
        presenter = ouvrir()
        laisserFaire()
        assertFalse(etat.aRelier)
    }

    /** Le Keychain garde le jeton quand l'app est supprimée ; la base et son identifiant, eux, sont neufs. */
    @Test
    fun unJetonDUneInstallationPrecedenteNeSertPas() = essai {
        relier()
        depot = Depot(piloteDeTest(), StandardTestDispatcher(testScheduler))
        presenter = ouvrir()
        recues.clear()
        ajouter("Tofu fumé")
        presenter.premierPlan()
        laisserFaire()
        assertTrue(etat.aRelier)
        assertEquals(emptyList(), chemins)
    }

    @Test
    fun unSecretIllisibleDemandeDeRelier() = essai {
        coffre.secret = "illisible"
        presenter = ouvrir()
        laisserFaire()
        assertTrue(etat.aRelier)
    }

    @Test
    fun lesEchecsLaissentLaFeuilleOuverteAvecUnMessage() = essai {
        val echecs = listOf<Pair<MockRequestHandleScope.() -> HttpResponseData, String>>(
            Pair({ respond("", HttpStatusCode.Forbidden) }, "Ce code n'est pas valable"),
            Pair({ respond("", HttpStatusCode.InternalServerError) }, "Le serveur n'a pas répondu"),
            Pair({ respond("<html>portail captif</html>") }, "Le serveur n'a pas répondu"),
            Pair({ throw IOException("pas de réseau") }, "Le serveur n'a pas répondu"),
        )
        echecs.forEach { (reponse, debut) ->
            repondreALaLiaison = reponse
            relier()
            val feuille = assertNotNull(etat.liaison)
            assertTrue(feuille.message.orEmpty().startsWith(debut), feuille.message)
            assertTrue(feuille.valide, "on peut réessayer")
            assertTrue(etat.aRelier)
            assertNull(coffre.secret)
            faire(CarnetIntention.FermerLiaison)
            assertNull(etat.liaison)
        }
        repondreALaLiaison = { respond("""{"jeton":"jeton-de-test","carnet":"commun"}""") }
        coffre.ouvert = false
        relier()
        assertTrue(etat.liaison?.message.orEmpty().startsWith("Ce téléphone n'a pas pu garder son accès"))
    }

    @Test
    fun unCodeIncompletNePartPas() = essai {
        relier("7K3P")
        assertFalse(assertNotNull(etat.liaison).valide)
        assertEquals(emptyList(), chemins)
    }

    /** ERR-03 : jeton révoqué, la synchro s'arrête ; relier de nouveau la relance, file intacte. */
    @Test
    fun relierDeNouveauApresUneRevocation() = essai {
        relier()
        statutSynchro = HttpStatusCode.Unauthorized
        ajouter("Tofu fumé")
        assertTrue(etat.aRelier)
        assertEquals(Arret.NonAutorise, depot.etatSynchro.first().arret)
        statutSynchro = HttpStatusCode.OK
        relier()
        assertFalse(etat.aRelier)
        assertEquals(emptyList(), etat.messages)
        assertFalse(etat.nonSynchronise)
    }
}
