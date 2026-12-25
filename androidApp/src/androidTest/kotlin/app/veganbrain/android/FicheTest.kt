package app.veganbrain.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Les deux listes et les deux fiches à l'écran (tranche 1, tâche 28) : ce que les tests du présentateur
 * (CarnetPresenterTest) ne voient pas, soit le branchement des vues et les noms accessibles (niveau A).
 */
@RunWith(AndroidJUnit4::class)
class FicheTest {

    @get:Rule
    val regle = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun ouvrir() = regle.setContent { AppDeTest() }

    private fun toucher(identifiant: String) = regle.onNodeWithTag(identifiant).performClick()

    private fun attendreLignes(identifiant: String, nombre: Int) =
        regle.waitUntil(5_000) { regle.onAllNodesWithTag(identifiant).fetchSemanticsNodes().size == nombre }

    /** LIS-03, LIS-07, FPR-06, FPR-08, SUP-02, SUP-04, SUP-05. */
    @Test
    fun produitAjouteModifiePuisSupprime() {
        // La liste s'affiche une fois la base lue : sans attente, le test échouait parfois (run 51821369540).
        val listeVide = "Aucun produit dans le carnet. Scannez un code-barres pour ajouter le premier."
        regle.waitUntil(5_000) { regle.onAllNodesWithText(listeVide).fetchSemanticsNodes().size == 1 }
        toucher("produits.ajouter")
        regle.onNodeWithTag("fiche.supprimer").assertDoesNotExist()
        regle.onNodeWithTag("fiche.valider").assertIsNotEnabled()
        regle.onNodeWithTag("fiche.nom").saisir("Tofu fumé")
        regle.onNodeWithTag("fiche.valider").assertIsEnabled()
        toucher("fiche.valider")
        attendreLignes("produits.ligne", 1)
        regle.onNodeWithTag("produits.ligne").assert(hasText("Tofu fumé")).assert(hasContentDescription("À noter"))
        attendreLignes("liste.non-synchronise", 1)

        toucher("produits.ligne")
        regle.onNodeWithTag("fiche.note-super").performScrollTo().assertIsOff().performClick().assertIsOn()
        regle.onNodeWithTag("fiche.avis").performScrollTo().saisir("À racheter.")
        toucher("fiche.valider")
        regle.waitUntil(5_000) { regle.onAllNodesWithTag("fiche.valider").fetchSemanticsNodes().isEmpty() }
        regle.onNodeWithTag("produits.ligne").assert(hasContentDescription("Super"))

        toucher("produits.ligne")
        regle.onNodeWithTag("fiche.avis").performScrollTo().assertTextContains("À racheter.")
        toucher("fiche.supprimer")
        regle.onNodeWithText("Tofu fumé. Sa note, votre avis et sa photo", substring = true).assertExists()
        toucher("confirmation.annuler")
        toucher("fiche.supprimer")
        toucher("confirmation.supprimer")
        attendreLignes("produits.ligne", 0)
    }

    /** RCT-02, RCT-03, RCT-05, RCT-07, LIS-10. */
    @Test
    fun recetteAjouteePuisRelue() {
        toucher("onglets.recettes")
        toucher("recettes.ajouter")
        regle.onNodeWithTag("fiche.nom").saisir("Chili sin carne")
        regle.onNodeWithTag("fiche.source-insta").performScrollTo().performClick()
        regle.onNodeWithTag("fiche.source-livre").performScrollTo().performClick().assertIsOn()
        regle.onNodeWithTag("fiche.source-insta").assertIsOff()
        regle.onNodeWithTag("fiche.ajustements").performScrollTo().saisir("Avec le Tofu fumé.")
        regle.onNodeWithTag("fiche.valider").assertIsNotEnabled()
        regle.onNodeWithTag("fiche.note-bon").performScrollTo().performClick()
        toucher("fiche.valider")
        attendreLignes("recettes.ligne", 1)
        regle.onNodeWithTag("recettes.ligne").assert(hasText("Livre")).assert(hasContentDescription("Bon")).performClick()
        regle.onNodeWithTag("fiche.ajustements").performScrollTo().assertTextContains("Avec le Tofu fumé.")
        regle.onNodeWithTag("fiche.note-bon").performScrollTo().performClick()
        regle.onNodeWithTag("fiche.valider").assertIsNotEnabled()
    }

    /** FPR-11 : la croix et le geste retour posent la même question. */
    @Test
    fun abandonnerUneModification() {
        toucher("produits.ajouter")
        regle.onNodeWithTag("fiche.nom").saisir("Tofu")
        toucher("fiche.fermer")
        regle.onNodeWithText("Abandonner les modifications ?").assertExists()
        toucher("abandon.continuer")
        regle.onNodeWithTag("fiche.nom").assertTextContains("Tofu")
        regle.runOnUiThread { regle.activity.onBackPressedDispatcher.onBackPressed() }
        toucher("abandon.abandonner")
        regle.onNodeWithTag("fiche.nom").assertDoesNotExist()
        attendreLignes("produits.ligne", 0)

        toucher("produits.ajouter")
        regle.onNodeWithTag("fiche.nom").performTextReplacement("")
        toucher("fiche.fermer")
        regle.onNodeWithTag("fiche.nom").assertDoesNotExist()
    }

    /** SYN-18 : l'adresse du serveur d'un build de test ne mène nulle part, la demande part et échoue. */
    @Test
    fun relierSansServeur() {
        attendreLignes("liste.relier", 1)
        toucher("liste.relier")
        regle.onNodeWithTag("liaison.valider").assertIsNotEnabled()
        regle.onNodeWithTag("liaison.code").saisir("abcd-234")
        regle.onNodeWithTag("liaison.valider").assertIsNotEnabled()
        regle.onNodeWithTag("liaison.code").saisir("abcd-2345")
        toucher("liaison.valider")
        regle.waitUntil(30_000) { regle.onAllNodesWithTag("liaison.message").fetchSemanticsNodes().isNotEmpty() }
        regle.onNodeWithText("Le serveur n'a pas répondu", substring = true).assertExists()
        toucher("liaison.fermer")
        regle.onNodeWithTag("liaison.code").assertDoesNotExist()
        regle.onNodeWithTag("liste.relier").assertExists()
    }
}
