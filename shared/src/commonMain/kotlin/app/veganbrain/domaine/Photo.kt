package app.veganbrain.domaine

/**
 * La photo d'un produit, désignée par sa clé : `<fiche>/<hlc>`, ou `<fiche>/<hlc>/off` si elle vient d'Open Food Facts
 * (docs/contrat-synchro.md). Fixée à la prise de vue, la clé sert dans R2 comme sur le téléphone.
 */
data class Photo(val cle: String) {
    constructor(fiche: String, hlc: String, off: Boolean) : this("$fiche/$hlc" + if (off) FIN_OFF else "")

    val fiche: String get() = cle.substringBefore('/')
    val hlc: String get() = cle.substringAfter('/').removeSuffix(FIN_OFF)

    /** Image d'OFF, montrée avec sa mention (FPR-09). */
    val off: Boolean get() = cle.endsWith(FIN_OFF)

    /** L'arbitrage du serveur : une photo prise ou choisie bat l'image d'OFF ; à origine égale, l'HLC décide. */
    fun bat(autre: Photo): Boolean = if (off != autre.off) autre.off else hlc > autre.hlc

    private companion object {
        const val FIN_OFF = "/off"
    }
}
