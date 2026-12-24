package app.veganbrain.donnees

import app.veganbrain.domaine.ProduitOff
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * OFF-01, OFF-02, SCN-03 (délai de 5 s), SCN-07, SCN-08 et ERR-02. Réponses de la forme observée le 2026-12-24 sur
 * world.openfoodfacts.net (docs/suivi.md, tâche 29) ; produits fictifs.
 */
class OpenFoodFactsClientTest {
    private val recues = mutableListOf<HttpRequestData>()

    private fun TestScope.client(
        version: String = "1.0.0",
        repondre: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): OpenFoodFacts {
        val config = MockEngineConfig().apply { dispatcher = StandardTestDispatcher(testScheduler) }
        config.addHandler { requete ->
            recues += requete
            repondre(requete)
        }
        return OpenFoodFacts(MockEngine(config), "https://off.exemple.invalid", version, "contact@exemple.invalid") { currentTime }
    }

    private fun MockRequestHandleScope.json(corps: String, statut: HttpStatusCode = HttpStatusCode.OK) =
        respond(corps, statut, headersOf("Content-Type", "application/json"))

    private val trouve = """{"code":"2000000000008","errors":[],"product":{"product_name":"Tofu","product_name_fr":"Tofu fumé",""" +
        """"brands":"Les Prés Verts","categories_tags_fr":["Tofu"]},"result":{"id":"product_found"},"status":"success","warnings":[]}"""

    private val inconnu = """{"code":"2000000000008","errors":[],"result":{"id":"product_not_found"},"status":"failure","warnings":[]}"""

    @Test
    fun produitTrouve() = runTest {
        val off = client { json(trouve) }
        assertEquals(ReponseOff.Trouve(ProduitOff("Tofu fumé", "Les Prés Verts", "Tofu")), off.lire("2000000000008"))
    }

    @Test
    fun requeteEtUserAgent() = runTest {
        val off = client { json(trouve) }
        off.lire("2000000000008")
        val requete = recues.single()
        assertEquals("/api/v3/product/2000000000008.json", requete.url.encodedPath, "OFF-01")
        assertEquals("off.exemple.invalid", requete.url.host)
        val champs = requete.url.parameters["fields"].orEmpty().split(',').toSet()
        assertEquals(setOf("product_name", "product_name_fr", "brands", "categories_tags_fr"), champs, "OFF-01 : champs utiles")
        assertEquals("VeganBrain/1.0.0 (contact@exemple.invalid)", requete.headers["User-Agent"], "OFF-02")
    }

    @Test
    fun produitInconnu() = runTest {
        assertEquals(ReponseOff.Inconnu, client { json(inconnu, HttpStatusCode.NotFound) }.lire("2000000000008"))
    }

    @Test
    fun unAutre404NEstPasUnProduitInconnu() = runTest {
        assertEquals(ReponseOff.SansReponse, client { json("""{"status":"failure"}""", HttpStatusCode.NotFound) }.lire("2000000000008"))
        assertEquals(ReponseOff.SansReponse, client { respond("Not Found", HttpStatusCode.NotFound) }.lire("2000000000008"))
    }

    @Test
    fun indisponibleCommeHorsReseau() = runTest {
        listOf(HttpStatusCode.InternalServerError, HttpStatusCode.ServiceUnavailable, HttpStatusCode.TooManyRequests).forEach { statut ->
            assertEquals(ReponseOff.SansReponse, client { json("{}", statut) }.lire("2000000000008"), "ERR-02 : $statut")
        }
        assertEquals(ReponseOff.SansReponse, client { throw IOException("pas de réseau") }.lire("2000000000008"))
        assertEquals(ReponseOff.SansReponse, client { json("pas du json") }.lire("2000000000008"))
        assertEquals(ReponseOff.SansReponse, client { json("""{"status":"success"}""") }.lire("2000000000008"), "succès sans produit")
    }

    @Test
    fun sansReponseEnCinqSecondes() = runTest {
        val lente = client {
            delay(6_000)
            json(trouve)
        }
        val debut = currentTime
        assertEquals(ReponseOff.SansReponse, lente.lire("2000000000008"), "SCN-03 : 6 s")
        assertEquals(5_000, currentTime - debut, "abandon à 5 s")
        val rapide = client {
            delay(1_000)
            json(trouve)
        }
        assertTrue(rapide.lire("2000000000008") is ReponseOff.Trouve, "SCN-03 : 1 s")
    }

    @Test
    fun quinzeRequetesParMinuteAuPlus() = runTest {
        val off = client { json(trouve) }
        repeat(15) { assertTrue(off.lire("2000000000008") is ReponseOff.Trouve, "requête ${it + 1}") }
        assertEquals(ReponseOff.SansReponse, off.lire("2000000000008"), "ERR-02 : 16e requête de la minute")
        assertEquals(15, recues.size, "la 16e ne part pas")
        delay(60_000)
        assertTrue(off.lire("2000000000008") is ReponseOff.Trouve, "une minute après la première")
    }
}
