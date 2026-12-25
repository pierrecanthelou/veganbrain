package app.veganbrain.donnees

import app.cash.sqldelight.db.SqlDriver
import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.ProduitOff
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Part de SCN-14 sur un seul téléphone (docs/suivi.md, tâche 29) : file de préremplissage, champs vides seuls, sorties de
 * la file ; part d'OFF-04 : issue du préremplissage comptée dans le mois où OFF répond. Données des maquettes, fictives.
 */
class PreremplissageTest {
    private var horloge = 1_797_148_800_000L
    private var mois = "2026-12"
    private val pilote: SqlDriver = piloteDeTest()
    private val demandes = mutableListOf<String>()
    private var reponse: ReponseOff = ReponseOff.SansReponse
    private var ecritures = 0
    private val images = mutableListOf<String>()
    private var image: ByteArray? = jpegDeTest()

    private val off = object : SourceOff {
        override suspend fun lire(code: String): ReponseOff {
            demandes += code
            return reponse
        }

        override suspend fun image(adresse: String): ByteArray? {
            images += adresse
            return image
        }
    }

    private val code = "2000000000008"
    private val septJours = 7L * 24 * 60 * 60 * 1000

    private fun TestScope.depot() = Depot(pilote, StandardTestDispatcher(testScheduler), maintenant = { horloge })

    private fun preremplissage(depot: Depot, photos: Photos? = null) =
        Preremplissage(depot, off, photos, maintenant = { horloge }, mois = { mois }, apresEcriture = { ecritures++ })

    /** Produit gardé hors réseau (SCN-09), entré dans la file. */
    private suspend fun Depot.scanneSansReponse(vararg champs: Pair<String, String>): String =
        creer(
            Entite.Produit,
            champs.associate { (nom, valeur) -> nom to JsonPrimitive(valeur) } + ("code_barres" to JsonPrimitive(code)),
            preremplir = code,
        )

    private suspend fun Depot.texte(id: String, champ: String) = (champs(id)[champ] as? JsonPrimitive)?.content

    @Test
    fun seulsLesChampsVidesSontRemplis() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse("marque" to "Atelier du Blé")
        assertEquals(listOf(id), depot.fileDePreremplissage().map { it.produit })
        depot.lot().forEach { depot.accuser(listOf(it.id), horloge) }
        reponse = ReponseOff.Trouve(ProduitOff("Steak de seitan grillé", "Atelier Blé", "Simili-carné"))

        preremplissage(depot).essayer()

        assertEquals(listOf(code), demandes)
        assertEquals("Steak de seitan grillé", depot.texte(id, "nom"))
        assertEquals("Atelier du Blé", depot.texte(id, "marque"), "SCN-14 : ce qui a été tapé est gardé")
        assertEquals("Simili-carné", depot.texte(id, "categorie"))
        assertEquals(JsonPrimitive(true), depot.champs(id)["off"], "FPR-13 : un champ vient d'OFF, le lien s'ajoute")
        assertEquals(setOf("nom", "categorie", "off"), depot.lot().single().champs.keys, "seuls les champs remplis partent")
        assertTrue(depot.fileDePreremplissage().isEmpty(), "OFF a répondu : sortie de la file")
        assertEquals(1, ecritures, "la synchro est relancée après l'écriture")
        assertEquals(CompteursOff(trouves = 1, inconnus = 0, sansReponse = 0), depot.compteurs("2026-12"), "OFF-04")
    }

    @Test
    fun offSansChampUtileNeChangeRien() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse()
        reponse = ReponseOff.Trouve(ProduitOff("", "", ""))
        preremplissage(depot).essayer()
        assertNull(depot.champs(id)["off"], "FPR-13 : aucun champ ne vient d'OFF, pas de lien")
        assertNull(depot.champs(id)["nom"])
        assertTrue(depot.fileDePreremplissage().isEmpty())
        assertEquals(0, ecritures)
    }

    @Test
    fun codeInconnuFicheInchangee() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse("marque" to "Atelier du Blé")
        val avant = depot.champs(id)
        reponse = ReponseOff.Inconnu
        preremplissage(depot).essayer()
        assertEquals(avant, depot.champs(id), "SCN-14 : la fiche reste telle quelle")
        assertTrue(depot.fileDePreremplissage().isEmpty())
        assertEquals(CompteursOff(trouves = 0, inconnus = 1, sansReponse = 0), depot.compteurs("2026-12"))
    }

    @Test
    fun sansReponseLEntreeReste() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse()
        reponse = ReponseOff.SansReponse
        preremplissage(depot).essayer()
        preremplissage(depot).essayer()
        assertEquals(listOf(id), depot.fileDePreremplissage().map { it.produit })
        assertEquals(CompteursOff(0, 0, 0), depot.compteurs("2026-12"), "OFF-04 : les essais sans réponse ne comptent pas")
    }

    @Test
    fun septJoursApresSonEntreeLEntreeSort() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse()
        val avant = depot.champs(id)
        reponse = ReponseOff.SansReponse
        horloge += septJours - 1
        preremplissage(depot).essayer()
        assertEquals(1, demandes.size, "6 jours 23 h 59 : encore un essai")
        assertEquals(listOf(id), depot.fileDePreremplissage().map { it.produit })
        horloge += 1
        reponse = ReponseOff.Trouve(ProduitOff("Steak de seitan grillé", "", ""))
        preremplissage(depot).essayer()
        assertEquals(1, demandes.size, "7 jours : aucune requête")
        assertTrue(depot.fileDePreremplissage().isEmpty(), "SCN-14 : sortie après 7 jours")
        assertEquals(avant, depot.champs(id), "la fiche reste telle quelle")
    }

    @Test
    fun produitSupprimeSortSansRequete() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse()
        depot.supprimer(id)
        preremplissage(depot).essayer()
        assertTrue(demandes.isEmpty(), "SCN-14 : aucune requête")
        assertTrue(depot.fileDePreremplissage().isEmpty())
    }

    @Test
    fun produitSupprimeSurLAutreTelephoneSortSansRequete() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse()
        val hlc = "${(horloge + 10).toString().padStart(15, '0')}-00000-autre"
        depot.recevoir(listOf(Changement(1, "produit", id, "supprimee", JsonPrimitive(true), hlc)), 1, horloge)
        preremplissage(depot).essayer()
        assertTrue(demandes.isEmpty())
        assertTrue(depot.fileDePreremplissage().isEmpty())
    }

    @Test
    fun nomMarqueEtCategorieRemplisSortSansRequete() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse()
        depot.modifier(id, listOf("nom", "marque", "categorie").associateWith { JsonPrimitive("tapé") })
        preremplissage(depot).essayer()
        assertTrue(demandes.isEmpty(), "SCN-14 : aucune requête")
        assertTrue(depot.fileDePreremplissage().isEmpty())
    }

    @Test
    fun laFileSurvitALaFermetureDeLApp() = runTest {
        val id = depot().scanneSansReponse()
        val relance = depot()
        assertEquals(listOf(id), relance.fileDePreremplissage().map { it.produit }, "SCN-14 : app fermée puis relancée")
    }

    @Test
    fun uneFicheRecueAuMemeCodeNEstPasPreremplie() = runTest {
        val depot = depot()
        val mienne = depot.scanneSansReponse()
        val autre = "fiche-de-l-autre-telephone"
        val hlc = "${(horloge + 10).toString().padStart(15, '0')}-00000-autre"
        depot.recevoir(
            listOf(
                Changement(1, "produit", autre, "creation", JsonPrimitive(true), hlc),
                Changement(2, "produit", autre, "code_barres", JsonPrimitive(code), hlc),
            ),
            2,
            horloge,
        )
        reponse = ReponseOff.Trouve(ProduitOff("Steak de seitan grillé", "", ""))
        preremplissage(depot).essayer()
        assertEquals("Steak de seitan grillé", depot.texte(mienne, "nom"))
        assertNull(depot.texte(autre, "nom"), "SCN-14 : la fiche de l'autre téléphone a sa propre entrée, chez lui")
    }

    @Test
    fun lIssueCompteDansLeMoisOuOffRepond() = runTest {
        val depot = depot()
        depot.scanneSansReponse()
        mois = "2027-01"
        reponse = ReponseOff.Trouve(ProduitOff("Steak de seitan grillé", "", ""))
        preremplissage(depot).essayer()
        assertEquals(CompteursOff(1, 0, 0), depot.compteurs("2027-01"), "OFF-04 : trouvé en janvier")
        assertEquals(CompteursOff(0, 0, 0), depot.compteurs("2026-12"))
    }

    @Test
    fun compteursParMois() = runTest {
        val depot = depot()
        depot.compter(IssueOff.Trouve, "2026-12")
        depot.compter(IssueOff.Trouve, "2026-12")
        depot.compter(IssueOff.Inconnu, "2026-12")
        depot.compter(IssueOff.SansReponse, "2026-12")
        depot.compter(IssueOff.Trouve, "2027-01")
        assertEquals(CompteursOff(2, 1, 1), depot.compteurs("2026-12"), "OFF-04 : décembre 2, 1 et 1")
        assertEquals(CompteursOff(1, 0, 0), depot.compteurs("2027-01"), "nouvelle ligne de janvier")
    }

    @Test
    fun ceQuiNEstPasUnProduitScanneNEntrePasDansLaFile() = runTest {
        val depot = depot()
        depot.creer(Entite.Produit, mapOf("nom" to JsonPrimitive("Tofu fumé")))
        assertTrue(depot.fileDePreremplissage().isEmpty())
        assertEquals(1, depot.produits.first().size)
    }


    /** SCN-14, FPR-09 : l'image d'OFF ne s'ajoute qu'à une fiche sans photo. */
    @Test
    fun lImageDOffSAjouteAUneFicheSansPhoto() = runTest {
        val depot = depot()
        val photos = photosDeTest(depot)
        val sans = depot.scanneSansReponse("nom" to "Tofu")
        val avec = depot.scanneSansReponse("nom" to "Seitan")
        photos.ajouter(avec, jpegDeTest(1), off = false)
        reponse = ReponseOff.Trouve(ProduitOff("", "", "", "https://images.openfoodfacts.org/a.jpg"))

        preremplissage(depot, photos).essayer()

        assertEquals(listOf("https://images.openfoodfacts.org/a.jpg"), images, "une seule image demandée")
        val parFiche = depot.photosEnFile().associate { it.fiche to it.off }
        assertEquals(mapOf(sans to true, avec to false), parFiche)
        assertEquals(1, ecritures, "la synchro est relancée pour la photo")
    }

    @Test
    fun uneImageQuiNeVientPasLaisseLaFicheSansPhoto() = runTest {
        val depot = depot()
        val id = depot.scanneSansReponse()
        image = null
        reponse = ReponseOff.Trouve(ProduitOff("Tofu fumé", "", "", "https://images.openfoodfacts.org/a.jpg"))
        preremplissage(depot, photosDeTest(depot)).essayer()
        assertEquals("Tofu fumé", depot.texte(id, "nom"))
        assertTrue(depot.sansPhoto(id))
        assertTrue(depot.fileDePreremplissage().isEmpty())
    }
}
