package app.veganbrain.domaine

import java.text.Normalizer

// java.text.Normalizer, forme NFKD (décomposition de compatibilité) : https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/text/Normalizer.html
internal actual fun decomposer(texte: String): String = Normalizer.normalize(texte, Normalizer.Form.NFKD)

// Parcours par points de code : une paire de substituts est lue comme un seul caractère, dont
// Character.getType(int) donne la catégorie générale, plan de base ou non
// (https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/lang/Character.html).
internal actual fun retirerMarquesNonEspacantes(texte: String): String {
    val sortie = StringBuilder(texte.length)
    var i = 0
    while (i < texte.length) {
        val point = Character.codePointAt(texte, i)
        if (Character.getType(point) != Character.NON_SPACING_MARK.toInt()) sortie.appendCodePoint(point)
        i += Character.charCount(point)
    }
    return sortie.toString()
}
