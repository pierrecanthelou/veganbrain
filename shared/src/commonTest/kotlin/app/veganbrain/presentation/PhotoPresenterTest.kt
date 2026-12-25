package app.veganbrain.presentation

import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.ProduitOff
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.Photos
import app.veganbrain.donnees.ReponseOff
import app.veganbrain.donnees.SourceOff
import app.veganbrain.donnees.dossierDeTest
import app.veganbrain.donnees.jpegDeTest
import app.veganbrain.donnees.photosDeTest
import app.veganbrain.donnees.piloteDeTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Photos dans la fiche et la liste, tranche 3 (docs/suivi.md, tâche 30) : LIS-01, FPR-09 à FPR-11. */
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoPresenterTest {
    private lateinit var depot: Depot
    private lateinit var photos: Photos
    private lateinit var presenter: CarnetPresenter
    private var attenteImage = 0L
    private var imageOff: ByteArray? = jpegDeTest(OFF)

    private fun essai(dossier: String = dossierDeTest(), corps: suspend TestScope.() -> Unit) = runTest {
        var horloge = 1_797_148_800_000L
        depot = Depot(piloteDeTest(), StandardTestDispatcher(testScheduler)) { horloge++ }
        photos = photosDeTest(depot, dossier)
        val off = object : SourceOff {
            override suspend fun lire(code: String) = ReponseOff.Trouve(ProduitOff("Tofu fumé", "Atelier", "Tofu", "adresse"))

            override suspend fun image(adresse: String): ByteArray? {
                delay(attenteImage)
                return imageOff
            }
        }
        presenter = CarnetPresenter(depot, backgroundScope, off = off, photos = photos) { testScheduler.currentTime }
        laisserFaire()
        corps()
    }

    private fun TestScope.laisserFaire(ms: Long = 1) {
        testScheduler.advanceUntilIdle()
        testScheduler.advanceTimeBy(ms)
        testScheduler.runCurrent()
    }

    private val etat get() = presenter.etat.value
    private val feuille get() = assertNotNull(etat.feuille, "feuille ouverte")

    private fun TestScope.faire(vararg intentions: CarnetIntention) {
        intentions.forEach(presenter::envoyer)
        laisserFaire()
    }

    private fun TestScope.choisir(octets: ByteArray) = faire(CarnetIntention.AttendrePhoto("a"), CarnetIntention.ChoisirPhoto("a", octets))

    private fun TestScope.nouveau(nom: String = "Tofu fumé") =
        faire(CarnetIntention.Ajouter(Entite.Produit), CarnetIntention.ChangerNom(nom))

    private fun TestScope.scanner() = faire(CarnetIntention.OuvrirScan, CarnetIntention.CodesVus(setOf("2000000000008")))

    private fun TestScope.ouvrirLePremier() = faire(CarnetIntention.Ouvrir(Entite.Produit, etat.produits!!.first().id))

    private suspend fun photoDuCarnet(): ByteArray? = depot.produits.first().first().photo?.let { photos.lire(it) }

    @Test
    fun fpr10LaPhotoChoisieSeVoitPuisSEnregistre() = essai {
        nouveau()
        assertFalse(feuille.aUnePhoto)
        choisir(jpegDeTest(1))
        assertTrue(feuille.aUnePhoto)
        assertContentEquals(jpegDeTest(1), feuille.photoNouvelle?.jpeg)
        assertNull(feuille.mentionPhoto, "FPR-09 : pas de mention sur votre photo")
        faire(CarnetIntention.Valider)
        assertNull(etat.feuille)
        val chemin = assertNotNull(etat.produits!!.single().photo, "LIS-01 : la photo dans la liste")
        assertTrue(SystemFileSystem.exists(Path(chemin)))
        assertContentEquals(jpegDeTest(1), photoDuCarnet())

        ouvrirLePremier()
        assertEquals(chemin, feuille.photo?.chemin)
        choisir(jpegDeTest(2))
        faire(CarnetIntention.Valider)
        assertContentEquals(jpegDeTest(2), photoDuCarnet(), "FPR-10 : remplacée")
    }

    @Test
    fun fpr10UneImageIllisibleGardeLAncienne() = essai {
        nouveau()
        choisir(jpegDeTest(1))
        choisir(ByteArray(0))
        assertEquals("Cette image n'a pas pu être lue. Choisissez-en une autre.", feuille.messagePhoto)
        assertContentEquals(jpegDeTest(1), feuille.photoNouvelle?.jpeg)
        assertTrue(feuille.valide)
        choisir(jpegDeTest(2))
        assertNull(feuille.messagePhoto)
    }

    @Test
    fun laFicheAttendLaPhotoPourSEnregistrer() = essai {
        nouveau()
        faire(CarnetIntention.AttendrePhoto("a"))
        assertFalse(feuille.valide)
        faire(CarnetIntention.Fermer)
        assertEquals(TypeBoite.Abandon, feuille.boite?.type, "FPR-11")
        faire(CarnetIntention.FermerBoite, CarnetIntention.ChoisirPhoto("a", jpegDeTest(1)))
        assertTrue(feuille.valide)
    }

    @Test
    fun laDerniereChoisieGagneMemeSiLaPremiereArriveApres() = essai {
        nouveau()
        faire(CarnetIntention.AttendrePhoto("a"), CarnetIntention.AttendrePhoto("b"))
        faire(CarnetIntention.ChoisirPhoto("a", jpegDeTest(1)))
        assertFalse(feuille.valide, "la seconde est encore attendue")
        faire(CarnetIntention.ChoisirPhoto("b", jpegDeTest(2)))
        assertContentEquals(jpegDeTest(2), feuille.photoNouvelle?.jpeg)
        assertTrue(feuille.valide)
        faire(CarnetIntention.ChoisirPhoto("a", jpegDeTest(1)))
        assertContentEquals(jpegDeTest(2), feuille.photoNouvelle?.jpeg)
    }

    @Test
    fun unePhotoTardiveNArrivePasSurUneAutreFiche() = essai {
        nouveau()
        faire(CarnetIntention.AttendrePhoto("a"), CarnetIntention.Fermer, CarnetIntention.Confirmer)
        nouveau("Seitan")
        faire(CarnetIntention.ChoisirPhoto("a", jpegDeTest(1)))
        assertFalse(feuille.aUnePhoto)
        // Même chose quand la réduction finit après la fermeture.
        listOf(
            CarnetIntention.AttendrePhoto("a"), CarnetIntention.ChoisirPhoto("a", jpegDeTest(1)), CarnetIntention.Fermer,
            CarnetIntention.Confirmer, CarnetIntention.Ajouter(Entite.Produit),
        ).forEach(presenter::envoyer)
        laisserFaire()
        assertFalse(feuille.aUnePhoto)
    }

    @Test
    fun fpr11UnePhotoChoisieEstUneModification() = essai {
        nouveau()
        faire(CarnetIntention.Valider)
        ouvrirLePremier()
        assertFalse(feuille.modifiee)
        choisir(jpegDeTest(1))
        faire(CarnetIntention.Fermer)
        assertEquals(TypeBoite.Abandon, feuille.boite?.type)
        faire(CarnetIntention.Confirmer)
        assertNull(photoDuCarnet(), "abandonnée, la photo n'est pas enregistrée")
    }

    @Test
    fun fpr09LImageDOffAccompagneLePreremplissage() = essai {
        scanner()
        assertContentEquals(jpegDeTest(OFF), feuille.photoNouvelle?.jpeg)
        assertEquals("Photo Open Food Facts, CC BY-SA", feuille.mentionPhoto)
        assertFalse(feuille.modifiee, "FPR-11 : le préremplissage n'est pas une modification")
        faire(CarnetIntention.Valider)
        ouvrirLePremier()
        assertEquals("Photo Open Food Facts, CC BY-SA", feuille.mentionPhoto)
        choisir(jpegDeTest(1))
        assertNull(feuille.mentionPhoto, "FPR-09 : la mention disparaît avec l'image")
    }

    @Test
    fun fpr09LImageDOffNeRemplacePasVotrePhoto() = essai {
        attenteImage = 1_000
        scanner()
        assertFalse(feuille.aUnePhoto, "la fiche s'ouvre sans attendre l'image")
        choisir(jpegDeTest(1))
        laisserFaire(2_000)
        assertContentEquals(jpegDeTest(1), feuille.photoNouvelle?.jpeg)
        faire(CarnetIntention.Valider)
        laisserFaire(2_000)
        assertContentEquals(jpegDeTest(1), photoDuCarnet())
    }

    @Test
    fun fpr09LImageDOffArriveeApresLAjoutSEnregistre() = essai {
        attenteImage = 1_000
        scanner()
        faire(CarnetIntention.Valider)
        assertNull(etat.feuille, "l'ajout n'attend pas l'image")
        assertNull(etat.produits!!.single().photo)
        laisserFaire(2_000)
        assertNotNull(etat.produits!!.single().photo)
        assertContentEquals(jpegDeTest(OFF), photoDuCarnet())
    }

    @Test
    fun fpr09LImageDOffDUneFicheFermeeEstOubliee() = essai {
        attenteImage = 1_000
        scanner()
        faire(CarnetIntention.Fermer, CarnetIntention.FermerScan)
        nouveau("Seitan")
        laisserFaire(2_000)
        assertFalse(feuille.aUnePhoto)
        assertEquals(emptyList(), etat.produits)
    }

    /** Le produit ajouté reçoit son image, pas la fiche ouverte entre-temps. */
    @Test
    fun fpr09LImageDOffDUnProduitAjouteNArrivePasSurLaFicheSuivante() = essai {
        attenteImage = 1_000
        scanner()
        faire(CarnetIntention.Valider)
        nouveau("Seitan")
        laisserFaire(2_000)
        assertFalse(feuille.aUnePhoto)
        assertContentEquals(jpegDeTest(OFF), photoDuCarnet())
    }

    /** Un fichier à la place du dossier des photos : l'écriture échoue, la fiche est gardée et l'échec se dit. */
    @Test
    fun unePhotoQuiNeSEnregistrePasEstDite() {
        val dossier = dossierDeTest()
        SystemFileSystem.sink(Path(dossier)).buffered().use { it.writeString("occupé") }
        essai(dossier) {
            nouveau()
            choisir(jpegDeTest(1))
            faire(CarnetIntention.Valider)
            assertEquals(listOf("Tofu fumé"), etat.produits?.map { it.nom })
            val message = "La photo de « Tofu fumé » n'a pas pu être enregistrée sur ce téléphone."
            assertEquals(listOf(message), etat.messages)
            ouvrirLePremier()
            assertEquals(emptyList(), etat.messages, "effacé à la fiche suivante")
        }
    }

    @Test
    fun err03UnePhotoRefuseeEstDite() = essai {
        nouveau()
        choisir(jpegDeTest(1))
        faire(CarnetIntention.Valider)
        depot.mettrePhotoDeCote(depot.photosEnFile().single())
        laisserFaire()
        assertEquals(
            listOf("La photo de « Tofu fumé » a été refusée par le serveur. Elle reste sur ce téléphone, mais ne sera pas envoyée."),
            etat.messages,
        )
        assertNotNull(etat.produits!!.single().photo)
    }

    private companion object {
        const val OFF = 9
    }
}
