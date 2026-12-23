package app.veganbrain.android

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.veganbrain.android.theme.Theme
import app.veganbrain.android.theme.compose
import app.veganbrain.design.Jetons
import app.veganbrain.presentation.CarnetIntention
import app.veganbrain.presentation.FeuilleLiaison

/** « Relier ce téléphone » (SYN-18), non dessiné dans les maquettes : le cadre et le champ des fiches. */
@Composable
fun FeuilleRelier(feuille: FeuilleLiaison, envoyer: (CarnetIntention) -> Unit) {
    val palette = Theme.palette
    CadreFeuille(
        titre = feuille.titre,
        prefixe = "liaison",
        fermer = { envoyer(CarnetIntention.FermerLiaison) },
        bas = { modifier ->
            Bouton(
                feuille.bouton,
                fond = palette.menthe.compose,
                texte = palette.encreSurCouleur,
                actif = feuille.valide,
                modifier = modifier.testTag("liaison.valider"),
            ) { envoyer(CarnetIntention.Relier) }
        },
    ) {
        Text(feuille.texte, style = Jetons.Textes.corps.compose, color = palette.encre.compose)
        Champ(
            Unit, R.string.code, R.string.aide_code, feuille.saisie, "liaison.code",
            clavier = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        ) { envoyer(CarnetIntention.ChangerCode(it)) }
        // Annoncé sans déplacer le focus (A11-12).
        feuille.message?.let {
            Text(
                it,
                Modifier.testTag("liaison.message").semantics { liveRegion = LiveRegionMode.Polite },
                style = Jetons.Textes.corps.compose,
                color = palette.danger.compose,
            )
        }
    }
}
