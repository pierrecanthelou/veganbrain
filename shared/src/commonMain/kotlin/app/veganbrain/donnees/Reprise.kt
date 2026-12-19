package app.veganbrain.donnees

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Quand relancer la synchro (ERR-04) : après un échec passager, 30 s, doublé à chaque échec, 15 min au plus,
 * remis à zéro au premier succès.
 */
internal class Reprise(portee: CoroutineScope, private val synchroniser: suspend () -> Issue) {
    private val immediates = Channel<Unit>(Channel.CONFLATED)
    private val ecritures = Channel<Unit>(Channel.CONFLATED)

    init {
        portee.launch {
            var delai = PREMIER_DELAI_MS
            attendreUneDemande()
            while (true) {
                if (synchroniser() == Issue.Passagere) {
                    withTimeoutOrNull(delai) { immediates.receive() }
                    delai = (delai * 2).coerceAtMost(DELAI_MAX_MS)
                } else {
                    delai = PREMIER_DELAI_MS
                    attendreUneDemande()
                }
            }
        }
    }

    /** Retour au premier plan ou du réseau : sans attendre la fin du délai (SYN-11, ERR-04). */
    fun toutDeSuite() {
        immediates.trySend(Unit)
    }

    /** Après une écriture locale. N'abrège pas le délai qui suit un échec (choix annoncé). */
    fun apresEcriture() {
        ecritures.trySend(Unit)
    }

    private suspend fun attendreUneDemande() = select {
        immediates.onReceive {}
        ecritures.onReceive {}
    }

    private companion object {
        const val PREMIER_DELAI_MS = 30_000L
        const val DELAI_MAX_MS = 900_000L
    }
}
