package app.veganbrain.domaine

/**
 * Comparaison de la recherche locale (CHR-04, docs/criteres.md:59), tâche 17 : casse et accents ignorés,
 * « œ » lu « oe » et « æ » lu « ae », saisie trouvée n'importe où dans le champ, apostrophe typographique
 * (U+2019) lue comme l'apostrophe droite.
 *
 * Les accents sont retirés en décomposant le texte (forme NFKD d'Unicode, propre à chaque plateforme :
 * [decomposer]) puis en ôtant les diacritiques combinants (U+0300 à U+036F). La décomposition de
 * compatibilité ramène aussi les espaces insécables à des espaces et « ﬁ » à « fi ». « œ » et « æ » ne
 * se décomposent pas : ce sont des lettres à part entière, remplacées ici. Restent tels quels : « ß »,
 * « ø », « ł ».
 */
object Recherche {
    private val diacritiques = '\u0300'..'\u036F'

    /** Forme comparable d'un texte : sans accents, en minuscules, ligatures et apostrophes ramenées. */
    fun normaliser(texte: String): String =
        decomposer(texte)
            .filterNot { it in diacritiques }
            .lowercase()
            .replace("œ", "oe")
            .replace("æ", "ae")
            .replace('\u2019', '\'')

    /** Vrai si la saisie se trouve dans le champ, une fois les deux normalisés. Une saisie vide trouve tout. */
    fun correspond(champ: String, saisie: String): Boolean = normaliser(champ).contains(normaliser(saisie))
}

/** Forme NFKD (décomposition de compatibilité) d'Unicode. */
internal expect fun decomposer(texte: String): String
