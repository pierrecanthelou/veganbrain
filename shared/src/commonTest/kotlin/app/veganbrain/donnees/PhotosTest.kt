package app.veganbrain.donnees

import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Photo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Part téléphone de SYN-12, FPR-09, SCN-14 (photo) et SUP-03, sur une base et un dossier vrais. */
class PhotosTest {
    private val pilote = piloteDeTest()
    private val dossier = dossierDeTest()

    private fun TestScope.depot() = Depot(pilote, StandardTestDispatcher(testScheduler))

    private suspend fun Depot.produit(nom: String = "Tofu fumé") = creer(Entite.Produit, mapOf("nom" to JsonPrimitive(nom)))

    private suspend fun Depot.toutEnvoyer() = accuser(lot().map { it.id }, 0)

    private suspend fun Depot.photo() = produits.first().single().photo

    private fun valeur(photo: Photo) =
        JsonObject(mapOf("cle" to JsonPrimitive(photo.cle)) + if (photo.off) mapOf("off" to JsonPrimitive(true)) else emptyMap())

    private suspend fun Depot.recevoirPhoto(photo: Photo) =
        recevoir(listOf(Changement(1, "produit", photo.fiche, "photo", valeur(photo), photo.hlc)), 1, 0)

    @Test
    fun laCleDitLaFicheLHlcEtLOrigine() {
        val prise = Photo("fiche", "hlc-1", off = false)
        val off = Photo("fiche", "hlc-2", off = true)
        assertEquals("fiche/hlc-1", prise.cle)
        assertEquals("fiche/hlc-2/off", off.cle)
        assertEquals(listOf("fiche", "hlc-2"), listOf(off.fiche, off.hlc))
        assertTrue(prise.bat(off), "FPR-09 : une photo prise bat l'image d'OFF, même plus récente")
        assertFalse(off.bat(prise))
        assertTrue(Photo("fiche", "hlc-3", off = false).bat(prise))
    }

    /** SYN-12 : « Photo hors réseau → fiche affiche la photo locale ». */
    @Test
    fun unePhotoSAfficheAvantSonEnvoi() = runTest {
        val depot = depot()
        val photos = photosDeTest(depot, dossier)
        val id = depot.produit()
        depot.toutEnvoyer()
        assertFalse(depot.etatSynchro.first().enAttente)

        assertTrue(photos.ajouter(id, jpegDeTest(1), off = false))

        val photo = assertNotNull(depot.photo())
        assertFalse(photo.off)
        assertNotNull(photos.chemin(photo))
        assertContentEquals(jpegDeTest(1), photos.lire(photo))
        assertTrue(depot.etatSynchro.first().enAttente, "ERR-03 : la photo compte dans « Non synchronisé »")
        assertEquals(1, photos.arrivees.value)
    }

    @Test
    fun uneNouvellePhotoRemplaceCelleQuiAttendait() = runTest {
        val depot = depot()
        val photos = photosDeTest(depot, dossier)
        val id = depot.produit()
        photos.ajouter(id, jpegDeTest(1), off = false)
        val premiere = depot.photo()!!
        photos.ajouter(id, jpegDeTest(2), off = false)
        assertContentEquals(jpegDeTest(2), photos.lire(depot.photo()!!))
        assertNull(photos.chemin(premiere), "le fichier remplacé est effacé")
        assertEquals(1, depot.photosEnFile().size)
    }

    /** SCN-14 : une photo prise, même pas encore envoyée, n'est pas remplacée par l'image d'OFF ; l'inverse l'est. */
    @Test
    fun lImageDOffNeRemplaceRien() = runTest {
        val depot = depot()
        val photos = photosDeTest(depot, dossier)
        val id = depot.produit()
        assertTrue(depot.sansPhoto(id))
        assertTrue(photos.ajouter(id, jpegDeTest(1), off = true))
        assertEquals(true, depot.photo()?.off, "FPR-09 : la mention suit l'image")
        assertFalse(depot.sansPhoto(id))
        assertTrue(photos.ajouter(id, jpegDeTest(2), off = false), "« Changer la photo »")
        assertEquals(false, depot.photo()?.off, "la mention disparaît")
        assertFalse(photos.ajouter(id, jpegDeTest(3), off = true))
        assertContentEquals(jpegDeTest(2), photos.lire(depot.photo()!!))
    }

    /** Le serveur gardera la photo prise : la fiche ne montre pas entre-temps l'image d'OFF qu'il vient d'envoyer. */
    @Test
    fun laPhotoEnAttenteEtLaPhotoRecueSontArbitreesCommeSurLeServeur() = runTest {
        val depot = depot()
        val photos = photosDeTest(depot, dossier)
        val id = depot.produit()
        photos.ajouter(id, jpegDeTest(1), off = false)
        val prise = depot.photo()!!
        depot.recevoirPhoto(Photo(id, Hlc(9_000_000_000_000, 0, "b").toString(), off = true))
        assertEquals(prise, depot.photo())
        val plusRecente = Photo(id, Hlc(9_000_000_000_000, 1, "b").toString(), off = false)
        depot.recevoirPhoto(plusRecente)
        assertEquals(plusRecente, depot.photo())
    }

    /** La valeur du serveur est prise telle quelle : une photo prise remplace une image d'OFF à l'HLC plus grande. */
    @Test
    fun laPhotoDuServeurEstPriseTelleQuelle() = runTest {
        val depot = depot()
        val id = depot.produit()
        depot.recevoirPhoto(Photo(id, Hlc(2_000, 0, "b").toString(), off = true))
        val prise = Photo(id, Hlc(1_000, 0, "b").toString(), off = false)
        depot.recevoirPhoto(prise)
        assertEquals(prise, depot.photo())
    }

    /** SUP-03 : la photo en cache et celle en attente disparaissent avec la fiche. */
    @Test
    fun laSuppressionEffaceLesFichiers() = runTest {
        val depot = depot()
        val photos = photosDeTest(depot, dossier)
        val id = depot.produit()
        photos.ajouter(id, jpegDeTest(), off = false)
        val photo = depot.photo()!!
        depot.supprimer(id)
        photos.nettoyer()
        assertNull(photos.chemin(photo))
        assertTrue(depot.photosEnFile().isEmpty())
        assertFalse(photos.ajouter(id, jpegDeTest(), off = false), "SYN-08 : rien ne revient")
        assertNull(photos.chemin(photo))
    }

    /** ERR-03 : création refusée, la suite de la fiche est mise de côté avec elle, et un seul message le dit. */
    @Test
    fun creationRefuseePhotoMiseDeCote() = runTest {
        val depot = depot()
        val photos = photosDeTest(depot, dossier)
        val id = depot.produit()
        photos.ajouter(id, jpegDeTest(1), off = false)
        assertNull(depot.photoAEnvoyer(), "la création part avant la photo")
        depot.mettreDeCote(depot.lot().single().id)
        assertNull(depot.photoAEnvoyer())
        assertFalse(depot.etatSynchro.first().enAttente, "mise de côté, elle n'attend plus")
        photos.ajouter(id, jpegDeTest(2), off = false)
        assertNull(depot.photoAEnvoyer(), "écrite plus tard aussi")
        val etat = depot.etatSynchro.first()
        assertEquals(listOf("Tofu fumé"), etat.refusees)
        assertTrue(etat.photosRefusees.isEmpty())
        assertNotNull(photos.chemin(depot.photo()!!), "elle reste sur ce téléphone")
    }

    @Test
    fun uneImageIllisibleNeDonneRien() = runTest {
        assertNull(photosDeTest(depot(), dossier).preparer(ByteArray(0)))
    }
}
