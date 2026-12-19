package app.veganbrain.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import app.veganbrain.presentation.OngletsPresenter
import app.veganbrain.presentation.ouvrirCarnet

/** L'app sur un carnet vide, en mémoire : un test ne voit ni les données du téléphone ni celles d'un autre. */
@Composable
fun AppDeTest() {
    val contexte = LocalContext.current
    val portee = rememberCoroutineScope()
    AppVegan(remember { OngletsPresenter() }, remember { ouvrirCarnet(contexte, portee, fichier = null) })
}

/**
 * Remplace le texte d'un champ sans ouvrir le clavier. Avec `performTextInput`, le clavier revenait à la
 * fermeture d'une boîte et déplaçait « Ajouter au carnet » pendant le toucher, perdu une fois sur quelques-unes
 * (2026-12-19). La frappe au clavier est jouée par spikes/maestro/flows/coeur.yaml.
 */
fun SemanticsNodeInteraction.saisir(texte: String) {
    performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(texte)) }
}
