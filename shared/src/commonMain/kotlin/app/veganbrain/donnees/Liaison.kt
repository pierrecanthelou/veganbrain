package app.veganbrain.donnees

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.coroutines.CoroutineContext

/** Rangement chiffré d'un seul secret : Keychain sur iOS, clé d'Android Keystore sur Android (SYN-18). */
internal interface Coffre {
    /** Absent, ou illisible : le téléphone n'est alors pas relié. */
    fun lire(): String?

    /** Faux si le système a refusé le rangement. */
    fun ranger(secret: String): Boolean
}

internal enum class IssueLiaison { Reussie, CodeRefuse, Injoignable, NonRangee }

/** Le code de liaison, tel que le serveur l'attend : base 32 de Crockford, sans les lettres qui prêtent à confusion. */
internal object CodeLiaison {
    const val LONGUEUR = 8
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    /** Tiret et espaces ignorés, minuscules admises ; O se lit 0, I et L se lisent 1. `null` si ce n'est pas un code. */
    fun lire(saisie: String): String? = saisie.uppercase().filterNot { it == '-' || it.isWhitespace() }
        .map { if (it == 'O') '0' else if (it == 'I' || it == 'L') '1' else it }
        .joinToString("")
        .takeIf { code -> code.length == LONGUEUR && code.all { it in ALPHABET } }
}

@Serializable
private data class DemandeLiaison(val code: String, val appareil: String)

@Serializable
private data class ReponseLiaison(val jeton: String, val carnet: String)

/**
 * `appareil` : le Keychain survit à la suppression de l'app, pas la base. Un jeton gardé d'une installation
 * précédente ne va pas avec le nouvel identifiant, et le serveur refuserait chaque envoi (422).
 */
@Serializable
private data class SecretRange(val jeton: String, val carnet: String, val appareil: String)

/** Échange un code à usage unique contre le jeton de ce téléphone, et le garde dans le coffre (SYN-18). */
internal class Liaison(
    moteur: HttpClientEngine,
    private val depot: Depot,
    private val coffre: Coffre,
    private val adresse: String,
    private val contexte: CoroutineContext,
) {
    private val http = clientHttp(moteur)
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun acces(): Acces? {
        val secret = withContext(contexte) { coffre.lire() } ?: return null
        val range = try {
            json.decodeFromString<SecretRange>(secret)
        } catch (_: SerializationException) {
            return null
        }
        return Acces(adresse, range.jeton, range.carnet).takeIf { range.appareil == depot.identifiantDAppareil() }
    }

    suspend fun lier(code: String): IssueLiaison {
        val appareil = depot.identifiantDAppareil()
        val recu = try {
            val reponse = http.post("$adresse/appareils") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(DemandeLiaison(code, appareil)))
            }
            when (reponse.status.value) {
                200 -> json.decodeFromString<ReponseLiaison>(reponse.bodyAsText())
                403 -> return IssueLiaison.CodeRefuse
                else -> return IssueLiaison.Injoignable
            }
        } catch (_: IOException) {
            return IssueLiaison.Injoignable
        } catch (_: SerializationException) {
            return IssueLiaison.Injoignable // portail captif
        }
        val secret = json.encodeToString(SecretRange(recu.jeton, recu.carnet, appareil))
        if (!withContext(contexte) { coffre.ranger(secret) }) return IssueLiaison.NonRangee
        depot.reprendre() // un jeton révoqué avait arrêté la synchro (ERR-03)
        return IssueLiaison.Reussie
    }
}
