package app.veganbrain.presentation

/** Ce qui lance la synchro (SYN-11). Chaque plateforme appelle ces fonctions ; seules les deux premières sont garanties. */
interface Declencheurs {
    fun premierPlan()
    fun reseauRevenu()

    /** Rend la main une fois l'essai fini. */
    suspend fun tachePeriodique()
}
