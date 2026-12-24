package app.veganbrain.domaine

/**
 * Clé de contrôle des codes saisis à la main (SCN-16, docs/criteres.md:84), tâche 17.
 *
 * Algorithme : GS1 General Specifications, Release 26.0 (janvier 2026), §7.9.1 « Standard check digit
 * calculations for GS1 data structures », table 7-8 (page 544). En partant du chiffre voisin de la clé et
 * en allant vers la gauche, chaque chiffre est multiplié par 3 puis 1 en alternance ; la clé est ce qu'il
 * faut ajouter à la somme pour atteindre le multiple de dix égal ou supérieur.
 *
 * Seuls comptent les chiffres ASCII de 0 à 9 : `Char.isDigit()` accepte aussi d'autres écritures.
 * Trois refus distincts tranchés à la tâche 24 (SCN-16) : longueur, clé, code fait de zéros, écrits avec la tranche
 * du scan (tâche 29). Le sens du préfixe 2 reste non vérifié.
 */
object CodeBarres {
    private val longueurs = setOf(8, 13)

    /** Clé GS1 des chiffres donnés, sans leur clé. */
    fun cle(chiffres: String): Int {
        require(chiffres.isNotEmpty() && chiffres.all { it in '0'..'9' }) { "chiffres de 0 à 9 attendus" }
        var somme = 0
        chiffres.reversed().forEachIndexed { rang, chiffre ->
            val poids = if (rang % 2 == 0) 3 else 1
            somme += (chiffre - '0') * poids
        }
        return (10 - somme % 10) % 10
    }

    /** Vrai si le code a 8 ou 13 chiffres et que le dernier est la clé GS1 des autres (EAN-8, EAN-13). */
    fun cleJuste(code: String): Boolean {
        if (code.length !in longueurs || !code.all { it in '0'..'9' }) return false
        return cle(code.dropLast(1)) == code.last() - '0'
    }

    /**
     * Message du refus d'une saisie (SCN-16), un seul à la fois : la longueur, puis le code tout à zéro, puis la clé.
     * Null si le code est accepté, ou si le champ est vide (grisé, sans message).
     */
    fun refus(code: String): String? = when {
        code.isEmpty() -> null
        code.length !in longueurs -> "Un code-barres a 8 ou 13 chiffres."
        code.all { it == '0' } -> "Un code-barres ne peut pas être fait que de zéros."
        !cleJuste(code) -> "Code non valide : vérifiez les chiffres."
        else -> null
    }

    /** Vrai si la saisie peut être validée (SCN-16). */
    fun accepte(code: String): Boolean = code.isNotEmpty() && refus(code) == null
}
