package app.veganbrain.presentation

import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.TexteSaisi
import app.veganbrain.domaine.TypeSource
import app.veganbrain.donnees.Arret
import app.veganbrain.donnees.Changement
import app.veganbrain.donnees.Depot
import app.veganbrain.donnees.piloteDeTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Listes, fiches et boîtes de la tranche 1 (docs/suivi.md, tâche 28). Données des maquettes, fictives. */
@OptIn(ExperimentalCoroutinesApi::class)
class CarnetPresenterTest {
    private lateinit var depot: Depot
    private lateinit var presenter: CarnetPresenter

    private fun essai(corps: suspend TestScope.() -> Unit) = runTest {
        var horloge = 1_797_148_800_000L
        depot = Depot(piloteDeTest(), StandardTestDispatcher(testScheduler)) { horloge++ }
        presenter = CarnetPresenter(depot, backgroundScope)
        laisserFaire()
        corps()
    }

    // `backgroundScope` n'est pas suivi par advanceUntilIdle seul : le présentateur y vit.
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

    private fun TestScope.ajouterProduit(nom: String, note: Note? = null, marque: String = "") {
        faire(CarnetIntention.Ajouter(Entite.Produit), CarnetIntention.ChangerNom(nom), CarnetIntention.ChangerMarque(marque))
        if (note != null) faire(CarnetIntention.ChoisirNote(note))
        faire(CarnetIntention.Valider)
    }

    private fun TestScope.ajouterRecette(nom: String) = faire(
        CarnetIntention.Ajouter(Entite.Recette),
        CarnetIntention.ChangerNom(nom),
        CarnetIntention.ChoisirSource(TypeSource.Livre),
        CarnetIntention.ChoisirNote(Note.Bon),
        CarnetIntention.Valider,
    )

    private fun TestScope.ouvrir(entite: Entite, nom: String) {
        val lignes = if (entite == Entite.Produit) etat.produits else etat.recettes
        faire(CarnetIntention.Ouvrir(entite, lignes!!.single { it.nom == nom }.id))
    }

    @Test
    fun lis11CarnetVide() = essai {
        assertEquals(emptyList(), etat.produits)
        assertEquals("Aucun produit dans le carnet. Scannez un code-barres pour ajouter le premier.", etat.texteVide(Entite.Produit))
        assertEquals("Aucune recette dans le carnet. Touchez « + » pour ajouter la première.", etat.texteVide(Entite.Recette))
    }

    @Test
    fun fpr02NouveauProduit() = essai {
        faire(CarnetIntention.Ajouter(Entite.Produit))
        assertEquals("Nouveau produit", feuille.titre)
        assertEquals("Ajouter au carnet", feuille.bouton)
        assertEquals(Saisie(), feuille.saisie)
        assertFalse(feuille.peutSupprimer, "SUP-06")
    }

    @Test
    fun fpr03FicheExistante() = essai {
        ajouterProduit("Steak végétal au poivre", Note.Extra, "Les Prés Verts")
        ouvrir(Entite.Produit, "Steak végétal au poivre")
        assertEquals("Fiche produit", feuille.titre)
        assertEquals("Enregistrer", feuille.bouton)
        assertEquals(Saisie(nom = "Steak végétal au poivre", marque = "Les Prés Verts", note = Note.Extra), feuille.saisie)
        assertTrue(feuille.peutSupprimer)
        assertTrue(feuille.valide)
    }

    @Test
    fun fpr04UneSeuleNoteQuiSeRetire() = essai {
        faire(CarnetIntention.Ajouter(Entite.Produit), CarnetIntention.ChoisirNote(Note.Bon))
        assertEquals(Note.Bon, feuille.saisie.note)
        faire(CarnetIntention.ChoisirNote(Note.Extra))
        assertEquals(Note.Extra, feuille.saisie.note)
        faire(CarnetIntention.ChoisirNote(Note.Extra))
        assertNull(feuille.saisie.note)
    }

    @Test
    fun fpr05ProduitSansNoteANoterEnTeteDeListe() = essai {
        ajouterProduit("Yaourt coco vanille")
        ajouterProduit("Nuggets de blé", Note.PasBon, "Atelier du Blé")
        assertNull(etat.feuille, "FPR-08 : retour à la liste")
        assertEquals(listOf("Yaourt coco vanille", "Nuggets de blé"), etat.produits?.map { it.nom })
        assertEquals(listOf("À noter", "Pas bon"), etat.produits?.map { it.libelleNote }, "LIS-02, LIS-03")
        assertEquals(listOf(null, "Atelier du Blé"), etat.produits?.map { it.sousTitre })
    }

    @Test
    fun fpr06NomObligatoire() = essai {
        faire(CarnetIntention.Ajouter(Entite.Produit))
        assertFalse(feuille.valide)
        faire(CarnetIntention.ChangerNom("   "))
        assertFalse(feuille.valide)
        faire(CarnetIntention.Valider)
        assertEquals(emptyList(), etat.produits, "un bouton grisé n'enregistre rien")
        faire(CarnetIntention.ChangerNom("Tofu fumé"))
        assertTrue(feuille.valide)
    }

    @Test
    fun fpr06LimiteDeSaisie() = essai {
        val long = "a".repeat(10_050)
        faire(
            CarnetIntention.Ajouter(Entite.Produit),
            CarnetIntention.ChangerNom(long),
            CarnetIntention.ChangerMarque(long),
            CarnetIntention.ChangerAvis(long),
            CarnetIntention.ChangerAjustements(long),
            CarnetIntention.ChangerCategorie(long),
            CarnetIntention.ChangerLieuAchat(long),
        )
        val saisie = feuille.saisie
        listOf(saisie.nom, saisie.marque, saisie.avis, saisie.ajustements, saisie.categorie, saisie.lieuAchat).forEach {
            assertEquals(TexteSaisi.PLAFOND, it.length)
        }
    }

    @Test
    fun fpr08SeulsLesChampsModifiesPartent() = essai {
        ajouterProduit("Tofu fumé", Note.Bon, "Les Prés Verts")
        ouvrir(Entite.Produit, "Tofu fumé")
        faire(CarnetIntention.ChangerAvis("À racheter."), CarnetIntention.ChoisirNote(Note.Bon), CarnetIntention.Valider)
        assertNull(etat.feuille)
        assertEquals(
            JsonObject(mapOf("avis" to JsonPrimitive("À racheter."), "note" to JsonNull)),
            depot.lot().last().champs,
        )
        ouvrir(Entite.Produit, "Tofu fumé")
        faire(CarnetIntention.Valider)
        assertNull(etat.feuille)
        assertEquals(2, depot.lot().size, "sans modification, rien ne s'écrit")
    }

    /** SYN-06 vu de la fiche : une valeur reçue pendant la saisie n'est pas écrasée. */
    @Test
    fun fpr08UnChampRecuPendantLaSaisieEstGarde() = essai {
        ajouterProduit("Tofu fumé", Note.Bon)
        ouvrir(Entite.Produit, "Tofu fumé")
        val id = etat.produits!!.single().id
        val recu = Changement(1, "produit", id, "marque", JsonPrimitive("Coco & Compagnie"), "009999999999999-00000-b")
        depot.recevoir(listOf(recu), 1, 0)
        faire(CarnetIntention.ChangerAvis("Bon"), CarnetIntention.Valider)
        assertEquals("Coco & Compagnie", etat.produits!!.single().sousTitre)
    }

    @Test
    fun fpr11FermerAvecEtSansModification() = essai {
        ajouterProduit("Steak végétal au poivre", Note.Extra)
        ouvrir(Entite.Produit, "Steak végétal au poivre")
        faire(CarnetIntention.ChangerAvis("Moins bon"), CarnetIntention.Fermer)
        assertEquals("Abandonner les modifications ?", feuille.boite?.titre)
        assertEquals("Ce que vous avez changé sur cette fiche ne sera pas enregistré.", feuille.boite?.texte)
        faire(CarnetIntention.FermerBoite)
        assertNull(feuille.boite)
        assertEquals("Moins bon", feuille.saisie.avis)
        faire(CarnetIntention.Fermer, CarnetIntention.Confirmer)
        assertNull(etat.feuille)
        ouvrir(Entite.Produit, "Steak végétal au poivre")
        assertEquals("", feuille.saisie.avis)
        faire(CarnetIntention.ChangerAvis("x"), CarnetIntention.ChangerAvis(""), CarnetIntention.Fermer)
        assertNull(etat.feuille, "remis comme avant : pas de boîte")
    }

    @Test
    fun rct01NouvelleRecetteVide() = essai {
        faire(CarnetIntention.Ajouter(Entite.Recette))
        assertEquals("Nouvelle recette", feuille.titre)
        assertEquals("Ajouter au carnet", feuille.bouton)
        assertNull(feuille.saisie.source)
        assertNull(feuille.saisie.note)
        assertFalse(feuille.peutSupprimer, "SUP-06")
    }

    @Test
    fun rct02NomSourceEtNoteObligatoires() = essai {
        faire(CarnetIntention.Ajouter(Entite.Recette), CarnetIntention.ChangerNom("Chili sin carne"))
        assertFalse(feuille.valide)
        faire(CarnetIntention.ChoisirSource(TypeSource.Livre))
        assertFalse(feuille.valide)
        faire(CarnetIntention.ChoisirNote(Note.Bon))
        assertTrue(feuille.valide)
        faire(CarnetIntention.ChangerNom(" "))
        assertFalse(feuille.valide)
    }

    @Test
    fun rct03EtRct05UneSourceALaFoisEtAjustementsRelus() = essai {
        ajouterRecette("Chili sin carne")
        assertEquals("Livre", etat.recettes!!.single().sousTitre)
        ouvrir(Entite.Recette, "Chili sin carne")
        faire(CarnetIntention.ChoisirSource(TypeSource.Adaptee), CarnetIntention.ChangerAjustements("Avec le Tofu fumé."))
        assertEquals(TypeSource.Adaptee, feuille.saisie.source?.type)
        faire(CarnetIntention.Valider)
        ouvrir(Entite.Recette, "Chili sin carne")
        assertEquals("Fiche recette", feuille.titre)
        assertEquals("Avec le Tofu fumé.", feuille.saisie.ajustements)
        faire(CarnetIntention.ChoisirSource(TypeSource.Livre), CarnetIntention.ChoisirSource(TypeSource.Adaptee))
        assertFalse(feuille.modifiee, "RCT-03 : revenir à la source d'origine n'est pas une modification")
    }

    /** La saisie des champs de source vient à la tranche 4, mais un bloc déjà rempli ne doit pas se perdre. */
    @Test
    fun rct03RevenirALaSourceDOrigineGardeSesChamps() = essai {
        ajouterRecette("Chili sin carne")
        val id = etat.recettes!!.single().id
        val bloc = JsonObject(mapOf("type" to JsonPrimitive("livre"), "page" to JsonPrimitive("84")))
        depot.recevoir(listOf(Changement(1, "recette", id, "source", bloc, "009999999999999-00000-b")), 1, 0)
        laisserFaire()
        ouvrir(Entite.Recette, "Chili sin carne")
        faire(CarnetIntention.ChoisirSource(TypeSource.Insta), CarnetIntention.ChoisirSource(TypeSource.Livre))
        assertEquals("84", feuille.saisie.source?.page)
        assertFalse(feuille.modifiee)
    }

    @Test
    fun rct07RetirerLaNoteGriseEnregistrer() = essai {
        ajouterRecette("Dahl de lentilles corail")
        ouvrir(Entite.Recette, "Dahl de lentilles corail")
        assertTrue(feuille.valide)
        faire(CarnetIntention.ChoisirNote(Note.Bon))
        assertNull(feuille.saisie.note)
        assertFalse(feuille.valide)
    }

    @Test
    fun sup02A05SuppressionDepuisLaFiche() = essai {
        ajouterProduit("Nuggets de blé", Note.PasBon)
        ajouterProduit("Tofu fumé", Note.Bon)
        ouvrir(Entite.Produit, "Nuggets de blé")
        faire(CarnetIntention.ChangerNom("Autre nom"), CarnetIntention.Supprimer)
        assertEquals("Supprimer ce produit ?", feuille.boite?.titre)
        assertEquals("Nuggets de blé", feuille.boite?.nom, "SUP-03 : l'élément visé, sous son nom enregistré")
        assertEquals(
            "Sa note, votre avis et sa photo seront effacés du carnet. Il sera aussi retiré des recettes qui l'utilisent. " +
                "Cette action est définitive.",
            feuille.boite?.texte,
        )
        assertEquals(2, etat.produits?.size, "SUP-02")
        faire(CarnetIntention.FermerBoite)
        assertEquals("Autre nom", feuille.saisie.nom, "SUP-04 : modifications gardées")
        faire(CarnetIntention.Fermer)
        assertEquals(TypeBoite.Abandon, feuille.boite?.type, "SUP-04")
        faire(CarnetIntention.FermerBoite, CarnetIntention.Supprimer, CarnetIntention.Confirmer)
        assertNull(etat.feuille, "SUP-05")
        assertEquals(listOf("Tofu fumé"), etat.produits?.map { it.nom }, "SUP-05")
    }

    @Test
    fun sup03TexteDUneRecette() = essai {
        ajouterRecette("Blanquette de seitan")
        ouvrir(Entite.Recette, "Blanquette de seitan")
        faire(CarnetIntention.Supprimer)
        assertEquals("Supprimer cette recette ?", feuille.boite?.titre)
        assertEquals(
            "Sa source, vos ajustements et sa note seront effacés du carnet. Cette action est définitive.",
            feuille.boite?.texte,
        )
        faire(CarnetIntention.Confirmer)
        assertEquals(emptyList(), etat.recettes)
    }

    @Test
    fun sup06UneFicheNouvelleNeSeSupprimePas() = essai {
        faire(CarnetIntention.Ajouter(Entite.Produit), CarnetIntention.Supprimer)
        assertNull(feuille.boite)
    }

    /** Deux touchers rapides sur le bouton n'ajoutent qu'une fiche. */
    @Test
    fun validerDeuxFoisNAjouteQuUneFiche() = essai {
        faire(CarnetIntention.Ajouter(Entite.Produit), CarnetIntention.ChangerNom("Tofu fumé"))
        faire(CarnetIntention.Valider, CarnetIntention.Valider)
        assertEquals(1, etat.produits?.size)
    }

    @Test
    fun err03IndicateurEtMessages() = essai {
        assertFalse(etat.nonSynchronise)
        ajouterProduit("Tofu fumé")
        assertTrue(etat.nonSynchronise, "FPR-08, ERR-03")
        depot.mettreDeCote(depot.lot().single().id)
        laisserFaire()
        assertFalse(etat.nonSynchronise)
        assertEquals(
            listOf(
                "Une modification de « Tofu fumé » a été refusée par le serveur. " +
                    "Elle reste sur ce téléphone, mais ne sera pas envoyée.",
            ),
            etat.messages,
        )
        depot.arreter(Arret.NonAutorise, "1")
        laisserFaire()
        assertEquals(
            "Ce téléphone n'est plus autorisé à synchroniser le carnet. Vos modifications restent sur le téléphone.",
            etat.messages.first(),
        )
        depot.arreter(Arret.ErreurApp, "1")
        laisserFaire()
        assertEquals(
            "La synchro est arrêtée par une erreur de l'app. Vos modifications restent sur le téléphone ; " +
                "elle reprendra avec la prochaine version de l'app.",
            etat.messages.first(),
        )
    }
}
