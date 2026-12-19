package app.veganbrain.android

import android.app.Application
import app.veganbrain.presentation.CarnetPresenter
import app.veganbrain.presentation.OngletsPresenter
import app.veganbrain.presentation.ouvrirCarnet
import kotlinx.coroutines.MainScope

/**
 * Les présentateurs vivent autant que le processus : la fiche ouverte survit à une rotation, et la base n'est
 * ouverte qu'une fois. Une saisie non enregistrée est perdue si le système arrête le processus.
 */
class VeganBrainApp : Application() {
    val onglets = OngletsPresenter()
    val carnet: CarnetPresenter by lazy { ouvrirCarnet(this, MainScope()) }
}
