package app.veganbrain.presentation

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.sql.BaseCarnet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** Ouvre la base du téléphone. Un seul présentateur par processus ; `portee` vit sur le fil principal. */
fun ouvrirCarnet(contexte: Context, portee: CoroutineScope): CarnetPresenter {
    val pilote = AndroidSqliteDriver(BaseCarnet.Schema, contexte.applicationContext, "carnet.db")
    return CarnetPresenter(Depot(pilote, Dispatchers.IO), portee)
}
