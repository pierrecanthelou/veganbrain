package app.veganbrain.domaine

/**
 * Codes lus par le scanner (SCN-03). Après une lecture, le code est ignoré tant qu'il reste dans le cadre ; il redevient
 * lisible 2 s après en être sorti. Un autre code est lu tout de suite. De retour sur le scan, un code déjà lu est tenu
 * pour présent jusqu'à ce que le scanner le voie sortir. Le scanner donne, à chaque image, les codes qu'elle montre.
 */
class FiltreDeLecture {
    /** Codes déjà lus, avec l'instant de leur sortie du cadre, nul tant qu'ils y sont. */
    private val lus = mutableMapOf<String, Long?>()

    /** Le code à lire dans cette image, ou null. Un seul par image. */
    fun images(codes: Set<String>, maintenant: Long): String? {
        lus.keys.filter { it !in codes }.forEach { code ->
            val sortie = lus[code]
            when {
                sortie == null -> lus[code] = maintenant
                maintenant - sortie >= DELAI -> lus.remove(code)
            }
        }
        var lu: String? = null
        codes.forEach { code ->
            val sortie = lus[code]
            val nouveau = code !in lus || (sortie != null && maintenant - sortie >= DELAI)
            if (nouveau && lu == null) {
                lu = code
                lus[code] = null
            } else if (code in lus) {
                lus[code] = null
            }
        }
        return lu
    }

    /** Un code saisi à la main (SCN-16) est ignoré au retour sur le scan comme un code lu. */
    fun saisi(code: String) {
        lus[code] = null
    }

    /** L'écran suivant a caché le scan : chaque code déjà lu doit de nouveau sortir du cadre. */
    fun retourSurLeScan() {
        lus.keys.toList().forEach { lus[it] = null }
    }

    private companion object {
        const val DELAI = 2_000L
    }
}
