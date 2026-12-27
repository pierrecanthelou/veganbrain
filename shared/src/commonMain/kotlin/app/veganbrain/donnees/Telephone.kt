package app.veganbrain.donnees

import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.CoroutineContext

/**
 * Ce téléphone face au serveur : sa liaison (SYN-18), et la synchro avec ce qui la lance (SYN-11, ERR-04). Après chaque
 * réception de la synchro, le préremplissage différé interroge OFF (SCN-14).
 */
internal class Telephone(
    moteur: HttpClientEngine,
    depot: Depot,
    coffre: Coffre,
    adresse: String,
    version: String,
    contexte: CoroutineContext,
    portee: CoroutineScope,
    off: SourceOff? = null,
    photos: Photos? = null,
) {
    private val liaison = Liaison(moteur, depot, coffre, adresse, contexte)
    private val synchro = Synchro(moteur, depot, version, photos, liaison::acces)
    private val reprise = Reprise(portee, ::synchroniserPuisPreremplir)
    private val preremplissage = off?.let { Preremplissage(depot, it, photos, apresEcriture = reprise::apresEcriture) }

    suspend fun estRelie(): Boolean = liaison.acces() != null

    suspend fun lier(code: String): IssueLiaison =
        liaison.lier(code).also { if (it == IssueLiaison.Reussie) reprise.toutDeSuite() }

    fun toutDeSuite() = reprise.toutDeSuite()

    fun apresEcriture() = reprise.apresEcriture()

    /** Un seul essai, pour la tâche périodique : le système la relance lui-même. */
    suspend fun synchroniser() {
        synchroniserPuisPreremplir()
    }

    private suspend fun synchroniserPuisPreremplir(): Issue =
        synchro.synchroniser().also { if (it == Issue.Reussie) preremplissage?.essayer() }
}
