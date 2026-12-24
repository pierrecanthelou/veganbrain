package app.veganbrain.presentation

import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.ProduitOff
import app.veganbrain.donnees.CompteursOff
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.ReponseOff
import app.veganbrain.donnees.SourceOff
import app.veganbrain.donnees.piloteDeTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Parcours du scan, tranche 2 (docs/suivi.md, tâche 29). Données des maquettes, fictives. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScanPresenterTest {
    private lateinit var depot: Depot
    private lateinit var presenter: CarnetPresenter
    private val demandes = mutableListOf<String>()
    private var reponse: ReponseOff = ReponseOff.Inconnu
    private var attente = 0L

    private val steak = ProduitOff("Steak végétal au poivre", "Les Prés Verts", "Simili-carné")
    private val code = "2000000000008"
    private val autreCode = "20000004"

    private fun essai(corps: suspend TestScope.() -> Unit) = runTest {
        var horloge = 1_797_148_800_000L
        depot = Depot(piloteDeTest(), StandardTestDispatcher(testScheduler)) { horloge++ }
        val off = object : SourceOff {
            override suspend fun lire(code: String): ReponseOff {
                demandes += code
                delay(attente)
                return reponse
            }
        }
        presenter = CarnetPresenter(depot, backgroundScope, off = off, mois = { "2026-12" }) { testScheduler.currentTime }
        laisserFaire()
        corps()
    }

    private fun TestScope.laisserFaire() {
        testScheduler.advanceUntilIdle()
        testScheduler.advanceTimeBy(1)
        testScheduler.runCurrent()
    }

    private val etat get() = presenter.etat.value
    private val feuille get() = assertNotNull(etat.feuille, "feuille ouverte")

    private fun TestScope.faire(vararg intentions: CarnetIntention) {
        intentions.forEach(presenter::envoyer)
        laisserFaire()
    }

    private fun TestScope.lire(vararg codes: String) = faire(CarnetIntention.CodesVus(codes.toSet()))

    private suspend fun TestScope.produitAuCode(nom: String, code: String, note: Note? = null, avis: String = ""): String {
        val id = depot.creer(
            Entite.Produit,
            buildMap {
                put("nom", JsonPrimitive(nom))
                put("marque", JsonPrimitive("Les Prés Verts"))
                put("categorie", JsonPrimitive("Simili-carné"))
                put("avis", JsonPrimitive(avis))
                put("code_barres", JsonPrimitive(code))
                note?.let { put("note", JsonPrimitive(it.code)) }
            },
        )
        laisserFaire()
        return id
    }

    private fun champs(id: String) = etat.produits.orEmpty().single { it.id == id }

    @Test
    fun lePlusOuvreLeScan() = essai {
        faire(CarnetIntention.OuvrirScan)
        assertEquals(EcranScan.Camera(), etat.scan, "LIS-09")
        faire(CarnetIntention.FermerScan)
        assertNull(etat.scan, "SCN-13 : retour à la liste")
    }

    @Test
    fun listeVideParleDuCodeBarres() = essai {
        assertEquals(
            "Aucun produit dans le carnet. Scannez un code-barres pour ajouter le premier.",
            etat.texteVide(Entite.Produit),
            "LIS-11",
        )
    }

    @Test
    fun codeDejaDansLeCarnet() = essai {
        produitAuCode("Steak végétal au poivre", code, Note.Extra, avis = "Très bon.")
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        val connu = assertIs<EcranScan.DejaDansLeCarnet>(etat.scan, "SCN-04")
        assertEquals("Steak végétal au poivre", connu.nom)
        assertEquals("Les Prés Verts · Simili-carné", connu.sousTitre)
        assertEquals(Note.Extra, connu.note)
        assertEquals("Super", connu.libelleNote)
        assertEquals("Très bon.", connu.avis)
        assertTrue(demandes.isEmpty(), "SCN-04 : recherche locale, OFF n'est pas interrogé")
    }

    @Test
    fun deuxFichesAuMemeCodeLaPlusAncienne() = essai {
        val ancienne = produitAuCode("Steak de 10 h", code)
        produitAuCode("Steak de 11 h", code)
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        assertEquals(ancienne, assertIs<EcranScan.DejaDansLeCarnet>(etat.scan).id, "SCN-04")
    }

    @Test
    fun produitSansNoteRetrouve() = essai {
        produitAuCode("Steak de seitan grillé", code)
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        val connu = assertIs<EcranScan.DejaDansLeCarnet>(etat.scan)
        assertNull(connu.note)
        assertEquals("À noter", connu.libelleNote, "SCN-06")
    }

    @Test
    fun boutonsDeDejaDansLeCarnet() = essai {
        val id = produitAuCode("Steak végétal au poivre", code, Note.Extra)
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        faire(CarnetIntention.VoirLaFiche)
        assertEquals(id, feuille.id, "SCN-05 : fiche de ce produit")
        assertEquals("Fiche produit", feuille.titre)
        faire(CarnetIntention.ChangerAvis("Encore meilleur grillé."), CarnetIntention.Valider)
        assertNull(etat.feuille)
        val connu = assertIs<EcranScan.DejaDansLeCarnet>(etat.scan, "FPR-12 : retour à « Déjà dans le carnet »")
        assertEquals("Encore meilleur grillé.", connu.avis, "FPR-12 : mis à jour de ce qui vient d'être enregistré")
        faire(CarnetIntention.ScannerUnAutre)
        assertEquals(EcranScan.Camera(), etat.scan, "SCN-05")
        lire(code)
        assertEquals(EcranScan.Camera(), etat.scan, "SCN-03 : le code resté dans le cadre est ignoré")
        lire(autreCode)
        faire(CarnetIntention.FermerScan)
        assertNull(etat.scan, "SCN-05 : « Fermer » ramène à la liste")
    }

    @Test
    fun produitTrouveParOff() = essai {
        reponse = ReponseOff.Trouve(steak)
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        assertEquals(listOf(code), demandes)
        assertEquals("Produit scanné", feuille.titre, "SCN-07")
        assertEquals(steak.nom, feuille.saisie.nom)
        assertEquals(steak.marque, feuille.saisie.marque)
        assertEquals(steak.categorie, feuille.saisie.categorie)
        assertNull(feuille.saisie.note)
        assertEquals("Trouvé dans Open Food Facts, vérifiez", feuille.encart)
        assertEquals("Données Open Food Facts, ODbL", feuille.libelleOdbl)
        assertEquals("https://fr.openfoodfacts.org/produit/$code", feuille.lienOdbl, "FPR-13")
        assertFalse(feuille.peutSupprimer, "SUP-06")
        assertEquals("Ajouter au carnet", feuille.bouton)
        assertFalse(feuille.modifiee, "FPR-11 : le préremplissage fait partie de l'état à l'ouverture")

        faire(CarnetIntention.Valider)
        assertNull(etat.feuille)
        assertNull(etat.scan, "FPR-08 : « Ajouter au carnet » ramène à la liste")
        val ligne = etat.produits.orEmpty().single()
        assertEquals("Steak végétal au poivre", ligne.nom)
        assertEquals("Les Prés Verts · scanné en magasin", ligne.sousTitre, "LIS-04")
        val enregistre = depot.champs(ligne.id)
        assertEquals(JsonPrimitive(code), enregistre["code_barres"], "SCN-07 : code gardé")
        assertEquals(JsonPrimitive(true), enregistre["off"])
        assertEquals(JsonPrimitive("Simili-carné"), enregistre["categorie"])
        assertTrue(depot.fileDePreremplissage().isEmpty(), "trouvé par OFF : rien à compléter")

        faire(CarnetIntention.Ouvrir(Entite.Produit, ligne.id))
        assertEquals("https://fr.openfoodfacts.org/produit/$code", feuille.lienOdbl, "FPR-13 : rouvert depuis la liste")
        assertNull(feuille.encart)
    }

    @Test
    fun produitPreremplieModifiePuisFerme() = essai {
        reponse = ReponseOff.Trouve(steak)
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        faire(CarnetIntention.Fermer)
        assertNull(etat.feuille, "FPR-11 : rien de changé, pas de boîte")
        assertEquals(EcranScan.Camera(), etat.scan, "FPR-12 : le produit scanné ramène au scan")
        lire(autreCode)
        faire(CarnetIntention.ChangerNom("Steak au poivre"), CarnetIntention.Fermer)
        assertEquals(TypeBoite.Abandon, feuille.boite?.type, "FPR-11")
    }

    @Test
    fun codeInconnuDOff() = essai {
        reponse = ReponseOff.Inconnu
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        val erreur = assertIs<EcranScan.Erreur>(etat.scan, "SCN-08")
        assertEquals("Le produit n'a pas pu être identifié", erreur.titre)
        assertEquals(
            "Ce code-barres n'est pas connu d'Open Food Facts. Saisissez le produit à la main : le code sera gardé.",
            erreur.texte,
            "ERR-01",
        )
        assertNull(etat.feuille)

        faire(CarnetIntention.SaisirALaMain)
        assertEquals("Nouveau produit", feuille.titre, "ERR-01")
        assertNull(feuille.encart)
        assertNull(feuille.lienOdbl)
        assertFalse(feuille.valide, "FPR-06 : nom obligatoire")
        faire(CarnetIntention.ChangerNom("Nuggets de blé"), CarnetIntention.ChangerMarque("Atelier du Blé"), CarnetIntention.Valider)
        val ligne = etat.produits.orEmpty().single()
        assertEquals(JsonPrimitive(code), depot.champs(ligne.id)["code_barres"], "ERR-01 : code gardé")
        assertNull(depot.champs(ligne.id)["off"])
        assertEquals("Atelier du Blé · scanné en magasin", ligne.sousTitre, "LIS-04")
        assertNull(etat.scan)
        assertTrue(depot.fileDePreremplissage().isEmpty(), "inconnu d'OFF : rien à compléter")
    }

    @Test
    fun boutonsDeLEcranErreur() = essai {
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        faire(CarnetIntention.Reessayer)
        assertEquals(EcranScan.Camera(), etat.scan, "ERR-01 : « Réessayer » rouvre le scan")
        lire(code)
        assertEquals(EcranScan.Camera(), etat.scan, "SCN-03 : code précédent ignoré au retour")
        lire(autreCode)
        assertIs<EcranScan.Erreur>(etat.scan)
        faire(CarnetIntention.FermerScan)
        assertNull(etat.scan, "ERR-01 : « Fermer » ramène à la liste")
    }

    @Test
    fun sansReponseDOff() = essai {
        reponse = ReponseOff.SansReponse
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        assertEquals("Produit scanné", feuille.titre, "SCN-09")
        assertEquals("", feuille.saisie.nom)
        assertEquals(
            "Open Food Facts n'a pas pu être consulté. Le nom, la marque et la catégorie seront complétés au retour " +
                "du réseau, si le code y est connu. Vous pouvez aussi les saisir.",
            feuille.encart,
        )
        assertNull(feuille.lienOdbl)
        assertTrue(feuille.valide, "SCN-09 : « Ajouter au carnet » actif sans nom")

        faire(CarnetIntention.Fermer)
        assertNull(etat.feuille, "SCN-09 : fermé sans rien taper, pas de boîte")
        assertEquals(EcranScan.Camera(), etat.scan)
        assertTrue(etat.produits.orEmpty().isEmpty(), "SCN-09 : pas de fiche")

        lire(autreCode)
        faire(CarnetIntention.Valider)
        val ligne = etat.produits.orEmpty().single()
        assertEquals("Produit à compléter", ligne.nom, "SCN-15")
        assertEquals("scanné en magasin", ligne.sousTitre, "SCN-15")
        assertEquals("À noter", ligne.libelleNote)
        assertEquals(JsonPrimitive(autreCode), depot.champs(ligne.id)["code_barres"])
        val entree = depot.fileDePreremplissage().single()
        assertEquals(ligne.id, entree.produit, "SCN-14 : le produit gardé sans réponse d'OFF entre dans la file")
        assertEquals(autreCode, entree.code)
    }

    @Test
    fun indicateurPendantLInterrogation() = essai {
        reponse = ReponseOff.Trouve(steak)
        attente = 1_000
        faire(CarnetIntention.OuvrirScan)
        presenter.envoyer(CarnetIntention.CodesVus(setOf(code)))
        testScheduler.advanceTimeBy(500)
        testScheduler.runCurrent()
        assertEquals(EcranScan.Camera(attente = true), etat.scan, "SCN-03 : indicateur")
        presenter.envoyer(CarnetIntention.CodesVus(setOf(autreCode)))
        testScheduler.advanceTimeBy(600)
        laisserFaire()
        assertEquals(listOf(code), demandes, "un autre code pendant l'attente est ignoré")
        assertEquals("Produit scanné", feuille.titre)
        assertEquals(EcranScan.Camera(), etat.scan, "indicateur retiré")
    }

    @Test
    fun scanFermePendantLInterrogation() = essai {
        reponse = ReponseOff.Trouve(steak)
        attente = 1_000
        faire(CarnetIntention.OuvrirScan)
        presenter.envoyer(CarnetIntention.CodesVus(setOf(code)))
        testScheduler.runCurrent()
        faire(CarnetIntention.FermerScan)
        assertNull(etat.scan)
        assertNull(etat.feuille, "la réponse arrivée après la fermeture n'ouvre rien")
    }

    // Revue Codex T1-R1 du 2026-12-24 : une réponse tardive d'une requête abandonnée ne prend pas la place de la suivante.
    @Test
    fun uneReponseTardiveNOuvrePasSaFicheDansLeScanSuivant() = essai {
        reponse = ReponseOff.Trouve(steak)
        attente = 1_000
        faire(CarnetIntention.OuvrirScan)
        presenter.envoyer(CarnetIntention.CodesVus(setOf(code)))
        testScheduler.advanceTimeBy(400)
        testScheduler.runCurrent()
        presenter.envoyer(CarnetIntention.FermerScan)
        presenter.envoyer(CarnetIntention.OuvrirScan)
        presenter.envoyer(CarnetIntention.CodesVus(setOf(autreCode)))
        testScheduler.advanceTimeBy(700)
        testScheduler.runCurrent()
        assertNull(etat.feuille, "la réponse de la première requête n'ouvre rien")
        assertEquals(EcranScan.Camera(attente = true), etat.scan, "la seconde requête attend toujours")
        testScheduler.advanceTimeBy(1_000)
        laisserFaire()
        assertEquals(autreCode, feuille.codeBarres, "seule la réponse de la seconde requête ouvre sa fiche")
    }

    // Revue Codex T4-R1 du 2026-12-24 : pendant l'attente, aucune autre fiche ne s'ouvre, que la réponse remplacerait.
    @Test
    fun pendantLAttenteLaSaisieALaMainNeSOuvrePas() = essai {
        reponse = ReponseOff.Trouve(steak)
        attente = 1_000
        faire(CarnetIntention.OuvrirScan)
        presenter.envoyer(CarnetIntention.CodesVus(setOf(code)))
        testScheduler.advanceTimeBy(400)
        testScheduler.runCurrent()
        presenter.envoyer(CarnetIntention.SaisirNomALaMain)
        presenter.envoyer(CarnetIntention.SaisirCodeBarres)
        testScheduler.runCurrent()
        assertNull(etat.feuille, "rien ne s'ouvre pendant l'attente")
        assertEquals(EcranScan.Camera(attente = true), etat.scan)
        testScheduler.advanceTimeBy(700)
        laisserFaire()
        assertEquals("Produit scanné", feuille.titre, "la réponse ouvre sa fiche")
        assertEquals(steak.nom, feuille.saisie.nom)
    }

    // OFF-04 : chaque scan d'un code inconnu du carnet compte une fois son issue ; un code du carnet ne compte pas.
    @Test
    fun comptageDesScans() = essai {
        produitAuCode("Steak végétal au poivre", "3017620422003")
        faire(CarnetIntention.OuvrirScan)
        lire("3017620422003")
        faire(CarnetIntention.ScannerUnAutre)
        assertEquals(CompteursOff(0, 0, 0), depot.compteurs("2026-12"), "code déjà dans le carnet : rien")

        reponse = ReponseOff.Inconnu
        lire(code)
        faire(CarnetIntention.Reessayer)
        faire(CarnetIntention.SaisirCodeBarres, CarnetIntention.ChangerCodeBarres(code), CarnetIntention.ValiderCodeBarres)
        assertEquals(CompteursOff(0, 2, 0), depot.compteurs("2026-12"), "même code inconnu après « Réessayer » : +2")

        faire(CarnetIntention.Reessayer)
        reponse = ReponseOff.Trouve(steak)
        lire(autreCode)
        faire(CarnetIntention.Fermer)
        reponse = ReponseOff.SansReponse
        lire("3274080005003")
        assertEquals(CompteursOff(1, 2, 1), depot.compteurs("2026-12"))
    }

    @Test
    fun saisieDuCodeBarres() = essai {
        reponse = ReponseOff.Trouve(steak)
        faire(CarnetIntention.OuvrirScan, CarnetIntention.SaisirCodeBarres)
        val vide = assertNotNull(assertIs<EcranScan.Camera>(etat.scan).saisie, "SCN-16 : champ ouvert")
        assertFalse(vide.valide)
        assertNull(vide.message, "champ vide : sans message")
        faire(CarnetIntention.ChangerCodeBarres("2000000000009"))
        val fausse = assertNotNull(assertIs<EcranScan.Camera>(etat.scan).saisie)
        assertFalse(fausse.valide)
        assertEquals("Code non valide : vérifiez les chiffres.", fausse.message)
        faire(CarnetIntention.ValiderCodeBarres)
        assertTrue(demandes.isEmpty(), "bouton grisé : rien ne part")
        faire(CarnetIntention.ChangerCodeBarres(code))
        assertTrue(assertNotNull(assertIs<EcranScan.Camera>(etat.scan).saisie).valide)
        faire(CarnetIntention.ValiderCodeBarres)
        assertEquals(listOf(code), demandes, "SCN-16 : même parcours qu'un code lu")
        assertEquals("Produit scanné", feuille.titre)
        assertNull(assertIs<EcranScan.Camera>(etat.scan).saisie, "champ refermé")
    }

    @Test
    fun saisieDuCodeFermee() = essai {
        faire(CarnetIntention.OuvrirScan, CarnetIntention.SaisirCodeBarres, CarnetIntention.ChangerCodeBarres("123"))
        faire(CarnetIntention.FermerSaisieCode)
        assertEquals(EcranScan.Camera(), etat.scan)
    }

    @Test
    fun saisieDuNomALaMain() = essai {
        faire(CarnetIntention.OuvrirScan, CarnetIntention.SaisirNomALaMain)
        assertEquals("Nouveau produit", feuille.titre, "SCN-11")
        assertEquals(Saisie(), feuille.saisie)
        faire(CarnetIntention.Fermer)
        assertEquals(EcranScan.Camera(), etat.scan, "FPR-12 : la création ramène au scan")
        faire(CarnetIntention.SaisirNomALaMain, CarnetIntention.ChangerNom("Tofu fumé"), CarnetIntention.Valider)
        val ligne = etat.produits.orEmpty().single()
        assertNull(depot.champs(ligne.id)["code_barres"], "SCN-11 : sans code-barres")
        assertNull(etat.scan, "FPR-08")
    }

    @Test
    fun codeDUnProduitSupprime() = essai {
        val id = produitAuCode("Nuggets de blé", code)
        depot.supprimer(id)
        laisserFaire()
        reponse = ReponseOff.Trouve(steak)
        faire(CarnetIntention.OuvrirScan)
        lire(code)
        assertEquals(listOf(code), demandes, "SCN-10 : traité comme un code inconnu")
        faire(CarnetIntention.Valider)
        assertFalse(etat.produits.orEmpty().single().id == id, "SCN-10 : nouvel identifiant")
    }

    @Test
    fun categorieEtLieuDAchatSurLaFiche() = essai {
        val id = produitAuCode("Steak végétal au poivre", code, Note.Extra)
        faire(CarnetIntention.Ouvrir(Entite.Produit, id))
        assertEquals("Simili-carné", feuille.saisie.categorie)
        faire(CarnetIntention.ChangerCategorie("Burgers"), CarnetIntention.ChangerLieuAchat("Marché du samedi"), CarnetIntention.Valider)
        val enregistre = depot.champs(id)
        assertEquals(JsonPrimitive("Burgers"), enregistre["categorie"])
        assertEquals(JsonPrimitive("Marché du samedi"), enregistre["lieu_achat"])
        faire(CarnetIntention.Ouvrir(Entite.Produit, id))
        assertEquals("Marché du samedi", feuille.saisie.lieuAchat)
        assertEquals("Burgers", champs(id).sousTitre?.substringAfter(" · "))
    }
}
