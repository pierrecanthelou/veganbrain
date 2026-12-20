package app.veganbrain.presentation

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.veganbrain.donnees.Coffre
import app.veganbrain.donnees.CoffreAndroid
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.Serveur
import app.veganbrain.donnees.Telephone
import app.veganbrain.donnees.sql.BaseCarnet
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * Ouvre la base du téléphone. Un seul présentateur par processus ; `portee` vit sur le fil principal.
 * `fichier` nul : base en mémoire, vide, pour les tests d'écran.
 */
fun ouvrirCarnet(contexte: Context, portee: CoroutineScope, fichier: String? = "carnet.db"): CarnetPresenter {
    val app = contexte.applicationContext
    val depot = Depot(AndroidSqliteDriver(BaseCarnet.Schema, app, fichier), Dispatchers.IO)
    val coffre = if (fichier == null) CoffreEnMemoire() else CoffreAndroid(app)
    val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    val telephone = Telephone(OkHttp.create(), depot, coffre, Serveur.ADRESSE, version, Dispatchers.IO, portee)
    return CarnetPresenter(depot, portee, telephone)
}

private class CoffreEnMemoire : Coffre {
    private var secret: String? = null
    override fun lire() = secret
    override fun ranger(secret: String): Boolean {
        this.secret = secret
        return true
    }
}
