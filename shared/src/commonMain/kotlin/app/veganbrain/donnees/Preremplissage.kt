package app.veganbrain.donnees

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock

/**
 * Préremplissage différé (part de SCN-14 sur un seul téléphone, docs/suivi.md, tâche 29) : après chaque réception de la
 * synchro, OFF est interrogé pour les produits gardés sans réponse. Seuls les champs encore vides sont remplis ; l'entrée
 * sort de la file quand OFF répond, trouvé ou inconnu. Elle sort sans requête si le produit est supprimé, si son nom, sa
 * marque et sa catégorie sont remplis, ou 7 jours après son entrée. L'issue compte dans le mois où OFF répond (OFF-04).
 * Le marquage des valeurs venues d'OFF côté serveur, qui les fait céder devant une saisie de l'autre téléphone, attend
 * la tranche 6.
 */
internal class Preremplissage(
    private val depot: Depot,
    private val off: SourceOff,
    private val maintenant: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val mois: (Long) -> String = ::moisLocal,
    private val apresEcriture: () -> Unit = {},
) {
    private val verrou = Mutex()

    suspend fun essayer(): Unit = verrou.withLock {
        depot.fileDePreremplissage().forEach { entree ->
            val champs = depot.champs(entree.produit)
            val supprime = SUPPRIMEE in champs || CREATION !in champs
            val complet = CHAMPS.all { ((champs[it] as? JsonPrimitive)?.content ?: "").isNotBlank() }
            if (supprime || complet || maintenant() - entree.entree >= SEPT_JOURS) {
                depot.sortirDuPreremplissage(entree.produit)
                return@forEach
            }
            when (val reponse = off.lire(entree.code)) {
                is ReponseOff.Trouve -> {
                    val p = reponse.produit
                    val ecrit = depot.completer(entree.produit, mapOf("nom" to p.nom, "marque" to p.marque, "categorie" to p.categorie))
                    depot.sortirDuPreremplissage(entree.produit)
                    depot.compter(IssueOff.Trouve, mois(maintenant()))
                    if (ecrit) apresEcriture()
                }
                ReponseOff.Inconnu -> {
                    depot.sortirDuPreremplissage(entree.produit)
                    depot.compter(IssueOff.Inconnu, mois(maintenant()))
                }
                ReponseOff.SansReponse -> Unit
            }
        }
    }

    private companion object {
        const val SUPPRIMEE = "supprimee"
        const val CREATION = "creation"
        val CHAMPS = listOf("nom", "marque", "categorie")
        const val SEPT_JOURS = 7L * 24 * 60 * 60 * 1000
    }
}
