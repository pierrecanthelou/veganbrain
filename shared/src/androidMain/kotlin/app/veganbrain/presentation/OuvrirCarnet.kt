package app.veganbrain.presentation

import android.content.Context
import android.os.Build
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.veganbrain.donnees.Coffre
import app.veganbrain.donnees.CoffreAndroid
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.OpenFoodFacts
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
    // Le numéro de build : lui seul change à chaque envoi, et lève un arrêt dû à une erreur de l'app (ERR-03).
    val paquet = app.packageManager.getPackageInfo(app.packageName, 0)
    val version = if (Build.VERSION.SDK_INT >= 28) paquet.longVersionCode else @Suppress("DEPRECATION") paquet.versionCode.toLong()
    // OFF-02 : le nom de version, « VeganBrain/0.1 (contact) ». Un seul client pour le scan et le préremplissage
    // différé (SCN-14) : ils partagent la limite de 15 requêtes par minute.
    val off = OpenFoodFacts(OkHttp.create(), OpenFoodFacts.ADRESSE, paquet.versionName.orEmpty())
    val telephone = Telephone(OkHttp.create(), depot, coffre, Serveur.ADRESSE, version.toString(), Dispatchers.IO, portee, off)
    return CarnetPresenter(depot, portee, telephone, off)
}

private class CoffreEnMemoire : Coffre {
    private var secret: String? = null
    override fun lire() = secret
    override fun ranger(secret: String): Boolean {
        this.secret = secret
        return true
    }
}
