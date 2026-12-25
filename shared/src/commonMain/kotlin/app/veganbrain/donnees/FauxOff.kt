package app.veganbrain.donnees

import app.veganbrain.domaine.ProduitOff
import kotlinx.coroutines.delay

/**
 * Faux serveur Open Food Facts du build de test (docs/criteres.md:34, choix annoncé) : l'app de debug sur simulateur
 * le branche à la place du client réel, pour le scan et pour le préremplissage différé. Trois codes fixés, tous à usage
 * interne (préfixe 2, jamais attribué à un produit du commerce) : trouvé (SCN-07), sans réponse (SCN-09) ; tout autre
 * code est inconnu (SCN-08). La réponse arrive après 300 ms, le temps de voir l'indicateur d'attente (SCN-03).
 */
class FauxOff : SourceOff {
    override suspend fun lire(code: String): ReponseOff {
        delay(ATTENTE_MS)
        return when (code) {
            TROUVE -> ReponseOff.Trouve(ProduitOff("Tofu fumé d'essai", "Atelier d'essai", "Tofu"))
            SANS_REPONSE -> ReponseOff.SansReponse
            else -> ReponseOff.Inconnu
        }
    }

    companion object {
        const val TROUVE = "2000000000008"
        const val INCONNU = "2000000000015"
        const val SANS_REPONSE = "2000000000022"
        const val ATTENTE_MS = 300L
    }
}
