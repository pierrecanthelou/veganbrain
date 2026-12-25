package app.veganbrain.donnees

import app.veganbrain.domaine.ProduitOff
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock

/** Réponse d'Open Food Facts pour un code : trouvé (SCN-07), inconnu (SCN-08), ou sans réponse (SCN-09, ERR-02). */
sealed interface ReponseOff {
    data class Trouve(val produit: ProduitOff) : ReponseOff
    data object Inconnu : ReponseOff
    data object SansReponse : ReponseOff
}

/** Ce que le scan demande à Open Food Facts ; le build de test y branche un faux serveur (docs/criteres.md:34). */
interface SourceOff {
    suspend fun lire(code: String): ReponseOff

    /** L'image à cette adresse, celle de [ProduitOff.image] ; nulle si elle ne vient pas. */
    suspend fun image(adresse: String): ByteArray? = null
}

/**
 * Lecture d'un produit par son code (OFF-01), `GET /api/v3/product/{code}.json` avec les seuls champs utiles, sous
 * le User-Agent « VeganBrain/version (contact) » (OFF-02). Forme des réponses observée le 2026-12-24 (docs/suivi.md,
 * tâche 29) : 200 et `"status":"success"` pour un produit trouvé, 404 et `"result":{"id":"product_not_found"}` pour
 * un produit inconnu. Tout le reste, et l'absence de réponse en 5 s (SCN-03), vaut « sans réponse » (ERR-02).
 * OFF limite la lecture à 15 requêtes par minute (docs/cadrage.md:261) : la 16e de la minute ne part pas.
 */
internal class OpenFoodFacts(
    moteur: HttpClientEngine,
    private val adresse: String,
    version: String,
    contact: String = ContactOff.ADRESSE,
    private val maintenant: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : SourceOff {
    private val client = clientHttp(moteur)
    private val userAgent = "VeganBrain/$version ($contact)"
    private val envois = ArrayDeque<Long>()
    private val verrou = Mutex()

    override suspend fun lire(code: String): ReponseOff {
        if (!reserver()) return ReponseOff.SansReponse
        return try {
            withTimeoutOrNull(DELAI) { interroger(code) } ?: ReponseOff.SansReponse
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ReponseOff.SansReponse
        }
    }

    /** Seulement chez OFF, en https. Hors de la limite de 15 par minute, qui porte sur la lecture d'un produit. */
    override suspend fun image(adresse: String): ByteArray? {
        val url = parseUrl(adresse) ?: return null
        if (url.protocol != URLProtocol.HTTPS || !(url.host == DOMAINE || url.host.endsWith(".$DOMAINE"))) return null
        return try {
            withTimeoutOrNull(DELAI) {
                val reponse = client.get(url) { header(HttpHeaders.UserAgent, userAgent) }
                if (reponse.status == HttpStatusCode.OK) reponse.bodyAsBytes() else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun interroger(code: String): ReponseOff {
        val reponse = client.get("$adresse/api/v3/product/$code.json") {
            parameter("fields", ProduitOff.CHAMPS.joinToString(","))
            header(HttpHeaders.UserAgent, userAgent)
        }
        val corps = Json.parseToJsonElement(reponse.bodyAsText()).jsonObject
        return when {
            reponse.status == HttpStatusCode.OK && corps.texte("status")?.startsWith("success") == true ->
                (corps["product"] as? JsonObject)?.let { ReponseOff.Trouve(ProduitOff.lire(it)) } ?: ReponseOff.SansReponse
            reponse.status == HttpStatusCode.NotFound &&
                (corps["result"] as? JsonObject)?.texte("id") == "product_not_found" -> ReponseOff.Inconnu
            else -> ReponseOff.SansReponse
        }
    }

    /** Vrai si une requête peut partir : moins de 15 dans la minute qui précède. */
    private suspend fun reserver(): Boolean = verrou.withLock {
        val instant = maintenant()
        while (envois.isNotEmpty() && instant - envois.first() >= MINUTE) envois.removeFirst()
        if (envois.size >= PAR_MINUTE) return@withLock false
        envois.addLast(instant)
        true
    }

    private fun JsonObject.texte(champ: String): String? = (this[champ] as? JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        const val ADRESSE = "https://world.openfoodfacts.org"
        private const val DOMAINE = "openfoodfacts.org"
        private const val DELAI = 5_000L
        private const val MINUTE = 60_000L
        private const val PAR_MINUTE = 15
    }
}
