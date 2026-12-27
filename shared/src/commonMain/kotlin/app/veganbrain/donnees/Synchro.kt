package app.veganbrain.donnees

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Adresse du serveur, jeton de ce téléphone et carnet, obtenus par [Liaison]. */
internal data class Acces(val adresse: String, val jeton: String, val carnet: String)

/** Fin d'une synchro. Seul `Passagere` se rejoue (ERR-04) ; `Arretee` attend une action extérieure (ERR-03). */
internal sealed interface Issue {
    data object Reussie : Issue
    data object Passagere : Issue
    data object Arretee : Issue
    data object SansAcces : Issue
}

@Serializable
internal data class Changement(
    val seq: Long,
    val entite: String,
    val fiche: String,
    val champ: String,
    val valeur: JsonElement,
    val hlc: String,
)

@Serializable
private data class MutationEnvoyee(
    val id: String,
    val carnet: String,
    val entite: String,
    val fiche: String,
    val hlc: String,
    val champs: JsonObject,
)

@Serializable
private data class Envoi(val mutations: List<MutationEnvoyee>)

@Serializable
private data class Accuse(val acceptees: List<String>, val heure: Long)

@Serializable
private data class Refus(val refusee: String)

@Serializable
private data class AccusePhoto(val photo: JsonObject, val heure: Long)

@Serializable
private data class Page(val changements: List<Changement>, val curseur: Long, val reste: Boolean, val heure: Long)

internal fun clientHttp(moteur: HttpClientEngine) = HttpClient(moteur) {
    expectSuccess = false
    followRedirects = false // ni jeton ni code de liaison ne suivent une redirection
    install(HttpTimeout) { requestTimeoutMillis = 30_000 }
}

/**
 * Envoie la file puis reçoit les changements (SYN-11), selon docs/contrat-synchro.md. Les photos partent après les fiches,
 * que le serveur doit connaître ; celles des autres téléphones arrivent après les changements qui les désignent (SYN-12).
 */
internal class Synchro(
    moteur: HttpClientEngine,
    private val depot: Depot,
    private val version: String,
    private val photos: Photos? = null,
    private val acces: suspend () -> Acces?,
) {
    private class Fin(val issue: Issue) : Exception()

    private val http = clientHttp(moteur)
    private val json = Json { ignoreUnknownKeys = true }
    private val verrou = Mutex()

    suspend fun synchroniser(): Issue = verrou.withLock {
        val acces = acces() ?: return Issue.SansAcces
        if (depot.arretPour(version) != null) return Issue.Arretee
        depot.reprendre()
        val issue = try {
            envoyer(acces)
            photos?.let { envoyerPhotos(acces, it) }
            recevoir(acces)
            photos?.let { recevoirPhotos(acces, it) }
            Issue.Reussie
        } catch (fin: Fin) {
            fin.issue
        } catch (_: IOException) {
            Issue.Passagere // pas de réseau, délai dépassé
        } catch (_: SerializationException) {
            Issue.Passagere // réponse 200 illisible : portail captif, réponse coupée
        }
        photos?.nettoyer()
        issue
    }

    private suspend fun envoyer(acces: Acces) {
        while (true) {
            val lot = depot.lot()
            if (lot.isEmpty()) return
            val envoi = Envoi(lot.map { MutationEnvoyee(it.id, acces.carnet, it.entite, it.fiche, it.hlc, it.champs) })
            val reponse = http.post("${acces.adresse}/sync/push") {
                header(HttpHeaders.Authorization, "Bearer ${acces.jeton}")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(envoi))
            }
            val corps = reponse.bodyAsText()
            if (reponse.status.value == REFUS) {
                val refusee = json.decodeFromString<Refus>(corps).refusee
                if (lot.none { it.id == refusee }) arreter(Arret.ErreurApp)
                depot.mettreDeCote(refusee)
                continue
            }
            exigerSucces(reponse, corps)
            val accuse = json.decodeFromString<Accuse>(corps)
            val acceptees = lot.map { it.id }.filter { it in accuse.acceptees }
            if (acceptees.isEmpty()) throw Fin(Issue.Passagere)
            depot.accuser(acceptees, accuse.heure)
        }
    }

    private suspend fun envoyerPhotos(acces: Acces, photos: Photos) {
        while (true) {
            val photo = depot.photoAEnvoyer() ?: return
            val jpeg = photos.lire(photo)
            if (jpeg == null) {
                depot.oublierPhoto(photo)
                continue
            }
            val reponse = http.put("${acces.adresse}/photos/${photo.cle}") {
                header(HttpHeaders.Authorization, "Bearer ${acces.jeton}")
                contentType(ContentType.Image.JPEG)
                timeout { requestTimeoutMillis = DELAI_PHOTO }
                setBody(jpeg)
            }
            val corps = reponse.bodyAsText()
            if (reponse.status.value == REFUS) {
                if (json.decodeFromString<Refus>(corps).refusee != photo.fiche) arreter(Arret.ErreurApp)
                depot.mettrePhotoDeCote(photo)
                continue
            }
            exigerSucces(reponse, corps)
            val accuse = json.decodeFromString<AccusePhoto>(corps)
            depot.accuserPhoto(photo, accuse.photo, accuse.heure)
        }
    }

    private suspend fun recevoirPhotos(acces: Acces, photos: Photos) {
        photos.manquantes().forEach { photo ->
            val reponse = http.get("${acces.adresse}/photos/${photo.cle}") {
                header(HttpHeaders.Authorization, "Bearer ${acces.jeton}")
                timeout { requestTimeoutMillis = DELAI_PHOTO }
            }
            // Remplacée ou supprimée entre-temps : le prochain pull le dira.
            if (reponse.status.value == ABSENTE) return@forEach
            if (reponse.status.value != 200) exigerSucces(reponse, reponse.bodyAsText())
            val jpeg = reponse.bodyAsBytes()
            if (!estJpeg(jpeg)) throw Fin(Issue.Passagere) // portail captif
            photos.ranger(photo, jpeg)
        }
    }

    private fun estJpeg(octets: ByteArray) =
        octets.size > 3 && octets[0] == 0xFF.toByte() && octets[1] == 0xD8.toByte() && octets[2] == 0xFF.toByte()

    private suspend fun recevoir(acces: Acces) {
        while (true) {
            val depuis = depot.curseur()
            val reponse = http.get("${acces.adresse}/sync/pull") {
                header(HttpHeaders.Authorization, "Bearer ${acces.jeton}")
                parameter("since", depuis)
                parameter("limit", PAGE)
            }
            val corps = reponse.bodyAsText()
            exigerSucces(reponse, corps)
            val page = json.decodeFromString<Page>(corps)
            if (page.reste && page.curseur <= depuis) throw Fin(Issue.Passagere)
            depot.recevoir(page.changements, page.curseur, page.heure)
            if (!page.reste) return
        }
    }

    /** ERR-03 : seules les erreurs passagères se rejouent ; 401 et 403 arrêtent, comme tout autre refus 4xx. */
    private suspend fun exigerSucces(reponse: HttpResponse, corps: String) {
        when (val code = reponse.status.value) {
            200 -> return
            429, in 500..599, in 300..399 -> throw Fin(Issue.Passagere)
            else -> when {
                PLAFOND_DE_DEPENSE.containsMatchIn(corps) -> throw Fin(Issue.Passagere)
                code == 401 || code == 403 -> arreter(Arret.NonAutorise)
                else -> arreter(Arret.ErreurApp)
            }
        }
    }

    private suspend fun arreter(arret: Arret): Nothing {
        depot.arreter(arret, version)
        throw Fin(Issue.Arretee)
    }

    private companion object {
        const val PAGE = 100
        const val REFUS = 422
        const val ABSENTE = 404

        // 2 Mo au plus (SYN-16) : 120 s laissent passer une connexion lente, à 17 ko/s.
        const val DELAI_PHOTO = 120_000L

        // Page d'erreur de Cloudflare, pas une réponse du Worker. Le statut HTTP de l'erreur 1103 n'est pas
        // vérifié : on lit donc son code dans la page, hors du JSON du Worker.
        val PLAFOND_DE_DEPENSE = Regex("error(?: code:)? 1103", RegexOption.IGNORE_CASE)
    }
}
