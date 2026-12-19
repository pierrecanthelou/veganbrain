package app.veganbrain.domaine

/** Limite de saisie des champs texte (FPR-06, RCT-02), comptée en points de code comme le serveur (SYN-17). */
object TexteSaisi {
    const val PLAFOND = 10_000

    /** Le texte coupé à 10 000 points de code, sans jamais séparer une paire de substituts. */
    fun limiter(texte: String): String {
        if (texte.length <= PLAFOND) return texte
        var fin = 0
        var points = 0
        while (fin < texte.length && points < PLAFOND) {
            val paire = texte[fin].isHighSurrogate() && fin + 1 < texte.length && texte[fin + 1].isLowSurrogate()
            fin += if (paire) 2 else 1
            points += 1
        }
        return texte.substring(0, fin)
    }
}
