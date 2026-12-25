package app.veganbrain.presentation

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.veganbrain.donnees.CoffreIos
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.FauxOff
import app.veganbrain.donnees.FichiersPhotos
import app.veganbrain.donnees.LecteurImageIos
import app.veganbrain.donnees.OpenFoodFacts
import app.veganbrain.donnees.Photos
import app.veganbrain.donnees.Serveur
import app.veganbrain.donnees.SourceOff
import app.veganbrain.donnees.Telephone
import app.veganbrain.donnees.enOctets
import app.veganbrain.donnees.sql.BaseCarnet
import co.touchlab.sqliter.DatabaseFileContext
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.create

private const val BASE = "carnet.db"

/**
 * Ouvre la base du téléphone. À appeler une fois, sur le fil principal, pour la vie de l'app et avant la fin de son lancement.
 * `fauxOff` : le build de test (debug sur simulateur) interroge le faux serveur OFF au lieu du vrai (docs/criteres.md:34).
 */
fun ouvrirCarnet(fauxOff: Boolean): CarnetPresenter {
    val portee = MainScope()
    val depot = Depot(NativeSqliteDriver(BaseCarnet.Schema, BASE), Dispatchers.Default)
    exclureLaBaseDesSauvegardes()
    // Le numéro de build : lui seul change à chaque envoi, et lève un arrêt dû à une erreur de l'app (ERR-03).
    val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") as? String
    // OFF-02 : le nom de version, « VeganBrain/0.1 (contact) ». Un seul client pour le scan et le préremplissage
    // différé (SCN-14) : ils partagent la limite de 15 requêtes par minute.
    val nomDeVersion = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
    val off: SourceOff =
        if (fauxOff) FauxOff() else OpenFoodFacts(Darwin.create(), OpenFoodFacts.ADRESSE, nomDeVersion.orEmpty())
    val photos = Photos(depot, FichiersPhotos("${dossierDeLaBase()}/photos"), LecteurImageIos(), Dispatchers.Default)
    val telephone = Telephone(
        Darwin.create(), depot, CoffreIos(), Serveur.ADRESSE, version.orEmpty(), Dispatchers.Default, portee, off, photos,
    )
    return CarnetPresenter(depot, portee, telephone, off, photos).also { lancerLaSynchroSeule(it, portee) }
}

/** Une photo de Swift, pour `ChoisirPhoto`. */
fun octetsDe(donnees: NSData): ByteArray = donnees.enOctets()

/** Le JPEG d'une [PhotoNouvelle], pour l'aperçu. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
fun donneesDe(photo: PhotoNouvelle): NSData {
    val jpeg = photo.jpeg
    return if (jpeg.isEmpty()) NSData() else jpeg.usePinned { NSData.create(bytes = it.addressOf(0), length = jpeg.size.toULong()) }
}

/**
 * Restaurée sur un autre téléphone, la base y apporterait le même identifiant d'appareil (SYN-05). Le carnet revient
 * du serveur. Posé sur le dossier, qui ne sert qu'à la base et aux photos, et à chaque lancement : certaines opérations l'effacent
 * (https://developer.apple.com/documentation/foundation/urlresourcekey/isexcludedfrombackupkey).
 */
@OptIn(ExperimentalForeignApi::class)
private fun exclureLaBaseDesSauvegardes() {
    NSURL.fileURLWithPath(dossierDeLaBase(), isDirectory = true).setResourceValue(true, NSURLIsExcludedFromBackupKey, null)
}

private fun dossierDeLaBase(): String = DatabaseFileContext.databasePath(BASE, null).substringBeforeLast('/')
