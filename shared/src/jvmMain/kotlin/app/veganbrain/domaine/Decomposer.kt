package app.veganbrain.domaine

import java.text.Normalizer

// java.text.Normalizer, forme NFD : https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/text/Normalizer.html
internal actual fun decomposer(texte: String): String = Normalizer.normalize(texte, Normalizer.Form.NFD)
