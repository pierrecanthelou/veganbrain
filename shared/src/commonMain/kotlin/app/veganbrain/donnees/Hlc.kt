package app.veganbrain.donnees

/**
 * Horloge logique hybride (SYN-05, SYN-07) : instant en millisecondes, compteur, identifiant d'appareil.
 * Forme écrite à largeur fixe (docs/contrat-synchro.md) : l'ordre des textes est celui des HLC.
 */
internal data class Hlc(val instant: Long, val compteur: Int, val appareil: String) {
    override fun toString(): String =
        "${instant.toString().padStart(CHIFFRES_INSTANT, '0')}-${compteur.toString().padStart(CHIFFRES_COMPTEUR, '0')}-$appareil"

    companion object {
        private const val CHIFFRES_INSTANT = 15
        private const val CHIFFRES_COMPTEUR = 5
        private const val COMPTEUR_MAX = 99_999
        private val forme = Regex("([0-9]{15})-([0-9]{5})-([A-Za-z0-9_-]{1,64})")

        /**
         * L'HLC d'une modification faite à `horloge` (déjà corrigée de l'écart au serveur), après `derniere`,
         * la plus grande posée ou reçue ici : elle la dépasse toujours, même si l'horloge a reculé.
         */
        fun suivante(derniere: Hlc?, horloge: Long, appareil: String): Hlc = when {
            derniere == null || horloge > derniere.instant -> Hlc(horloge, 0, appareil)
            derniere.compteur >= COMPTEUR_MAX -> Hlc(derniere.instant + 1, 0, appareil)
            else -> Hlc(derniere.instant, derniere.compteur + 1, appareil)
        }

        fun lire(texte: String): Hlc? = forme.matchEntire(texte)?.destructured?.let { (instant, compteur, appareil) ->
            Hlc(instant.toLong(), compteur.toInt(), appareil)
        }
    }
}
