package app.veganbrain.domaine

/**
 * Comparaison de la recherche locale (CHR-04, docs/criteres.md:59), tâche 17 : casse et accents ignorés,
 * « œ » lu « oe » et « æ » lu « ae », saisie trouvée n'importe où dans le champ, apostrophe typographique
 * (U+2019) lue comme l'apostrophe droite.
 *
 * Les accents sont retirés en décomposant le texte (forme NFKD d'Unicode : [decomposer]) puis en ôtant les
 * marques non espaçantes (catégorie générale Mn d'Unicode : [retirerMarquesNonEspacantes]), comme la
 * transformation « NFD; [:Nonspacing Mark:] Remove; NFC » d'ICU
 * (https://unicode-org.github.io/icu/userguide/transforms/general/). Cela couvre le bloc U+0300 à U+036F,
 * où tombent tous les accents des lettres latines, mais aussi les autres blocs de diacritiques et les
 * voyelles de l'arabe ou de l'hébreu. Les marques espaçantes (Mc, voyelles des écritures indiennes) sont
 * des lettres et restent. Le retrait lit des points de code, pas des `Char` : une marque hors du plan
 * multilingue de base (codée en deux `Char`, paire de substituts) est retirée elle aussi. Les deux étapes sont
 * propres à chaque plateforme, car la catégorie d'un point de code n'existe pas en code commun
 * (`Char.category` ne lit qu'un `Char`).
 * La décomposition de compatibilité ramène aussi les espaces insécables à des espaces et « ﬁ » à « fi ».
 * « œ » et « æ » ne se décomposent pas : ce sont des lettres à part entière, remplacées ici. Restent tels
 * quels : « ß », « ø », « ł ».
 */
object Recherche {
    /** Forme comparable d'un texte : sans accents, en minuscules, ligatures et apostrophes ramenées. */
    fun normaliser(texte: String): String =
        retirerMarquesNonEspacantes(decomposer(texte))
            .lowercase()
            .replace("œ", "oe")
            .replace("æ", "ae")
            .replace('\u2019', '\'')

    /** Vrai si la saisie se trouve dans le champ, une fois les deux normalisés. Une saisie vide trouve tout. */
    fun correspond(champ: String, saisie: String): Boolean = normaliser(champ).contains(normaliser(saisie))
}

/** Forme NFKD (décomposition de compatibilité) d'Unicode. */
internal expect fun decomposer(texte: String): String

/** Texte privé de ses marques non espaçantes (catégorie générale Mn d'Unicode), lu par points de code. */
internal expect fun retirerMarquesNonEspacantes(texte: String): String
