package app.veganbrain.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import app.veganbrain.android.theme.Theme
import app.veganbrain.android.theme.ThemeVegan
import app.veganbrain.android.theme.compose
import app.veganbrain.presentation.CarnetIntention
import app.veganbrain.presentation.CarnetPresenter
import app.veganbrain.presentation.OngletsIntention
import app.veganbrain.presentation.OngletsPresenter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as VeganBrainApp
        setContent {
            AppVegan(app.onglets, app.carnet)
        }
    }

    override fun onStart() {
        super.onStart()
        (application as VeganBrainApp).declencheurs().premierPlan()
    }
}

/** Racine de l'app, thème compris : c'est elle que vérifient les tests d'écran. */
@Composable
fun AppVegan(onglets: OngletsPresenter, carnet: CarnetPresenter) {
    ThemeVegan {
        EcranPrincipal(onglets, carnet)
    }
}

@Composable
private fun EcranPrincipal(onglets: OngletsPresenter, carnet: CarnetPresenter) {
    val etatOnglets by onglets.etat.collectAsState()
    val etat by carnet.etat.collectAsState()
    val feuille = etat.feuille
    val liaison = etat.liaison

    // Expose les `testTag` en `resource-id`, que lisent Maestro (sélecteur `id:`) et UiAutomator :
    // https://docs.maestro.dev/reference/selectors/core-selectors (« Android Compose »), spikes/maestro/README.md.
    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        Scaffold(
            // Sous une feuille ouverte, la liste reste visible mais sort de l'arbre d'accessibilité.
            modifier = if (feuille == null && liaison == null) Modifier else Modifier.clearAndSetSemantics {},
            // `fond` est le repli du dégradé fond-haut → fond-bas et des halos (README, Couleurs), pas encore dessinés.
            containerColor = Theme.palette.fond.compose,
            bottomBar = {
                BarreOnglets(
                    etat = etatOnglets,
                    choisir = { onglets.envoyer(OngletsIntention.Choisir(it)) },
                    ajouter = { carnet.envoyer(CarnetIntention.Ajouter(it)) },
                )
            },
        ) { marges ->
            Box(Modifier.fillMaxSize().padding(marges)) {
                EcranListe(etat, etatOnglets.courant) { carnet.envoyer(it) }
            }
        }
        if (feuille != null) FeuilleFiche(feuille, carnet::envoyer)
        if (liaison != null) FeuilleRelier(liaison, carnet::envoyer)
    }
}
