package app.veganbrain.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Accessibilité automatisée (niveau A, docs/criteres.md:26), tâche 16, sur les deux onglets du squelette.
 *
 * - Contrôles de l'Accessibility Test Framework (ATF), par `enableAccessibilityChecks()` puis
 *   `tryPerformAccessibilityChecks()` : https://developer.android.com/develop/ui/compose/accessibility/testing
 *   (mise à jour du 2026-11-13), ui-test-junit4-accessibility 1.13.0 (BOM 2026.11.01). Par défaut, le
 *   contrôle lève une exception sur les résultats de type ERROR : nom accessible absent, cible tactile
 *   trop petite (A11-03 : `TouchTargetSizeCheck`, 48 dp), contraste, ordre de parcours.
 * - Les mêmes contrôles sous `FontScale(2f)` (A11-06, 200 %, le maximum depuis Android 14), plus : aucun
 *   libellé d'onglet n'est tronqué ni coupé.
 *
 * Le défaut volontaire de la tâche 16 (un onglet sans nom accessible) est posé par le témoin
 * `a11y-sans-nom` de scripts/ci/temoins-android.sh, qui exige l'échec de cette classe.
 */
@RunWith(AndroidJUnit4::class)
class AccessibiliteTest {

    @get:Rule
    val regle = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun ongletsPassentLesControlesAtf() {
        regle.setContent { AppVegan() }
        verifierLesDeuxOnglets()
    }

    @Test
    fun ongletsPassentLesControlesAtfEnPolice200() {
        regle.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                AppVegan()
            }
        }
        verifierLesDeuxOnglets()
        listOf("Produits", "Recettes").forEach(::verifierLibelleEntier)
    }

    /** Contrôles ATF sur Produits (au lancement), puis sur Recettes. */
    private fun verifierLesDeuxOnglets() {
        regle.enableAccessibilityChecks()
        regle.onRoot().tryPerformAccessibilityChecks()
        // Toute action relance aussi les contrôles (page citée plus haut).
        regle.onNodeWithTag("onglets.recettes").performClick()
        regle.onRoot().tryPerformAccessibilityChecks()
    }

    /**
     * Le libellé est entier (A11-06) : aucune ligne finie par une ellipse, rien coupé en hauteur, aucun
     * mot coupé en deux lignes, et son cadre n'est pas rogné par un parent.
     *
     * `hasVisualOverflow` ne sert pas ici : il compare la largeur du nœud à celle donnée au paragraphe
     * (la place maximale) et vaut donc vrai même à 100 % (mesuré sur l'émulateur le 2026-12-06 : 127 px
     * de texte pour 529 px de place). Même mesure : `FontScale(2f)` donne le rendu de la police système
     * à 200 % (257 × 84 px pour « Produits » dans les deux cas).
     */
    private fun verifierLibelleEntier(libelle: String) {
        val noeud = regle.onNodeWithText(libelle, useUnmergedTree = true).fetchSemanticsNode()
        val resultats = mutableListOf<TextLayoutResult>()
        val action = noeud.config[SemanticsActions.GetTextLayoutResult].action
        assertTrue("Mise en page de « $libelle » illisible", action?.invoke(resultats) == true)
        val mise = resultats.single()
        (0 until mise.lineCount).forEach { ligne ->
            assertFalse("« $libelle » finit par une ellipse à 200 % (ligne $ligne)", mise.isLineEllipsized(ligne))
        }
        assertFalse("« $libelle » est coupé en hauteur à 200 %", mise.didOverflowHeight)
        val mots = libelle.split(' ').size
        assertTrue(
            "« $libelle » : un mot est coupé, $mots mot(s) sur ${mise.lineCount} lignes à 200 %",
            mise.lineCount <= mots,
        )
        val visible = noeud.boundsInRoot
        assertTrue(
            "« $libelle » est rogné à 200 % : ${visible.width} × ${visible.height} px visibles pour ${noeud.size}",
            visible.width >= noeud.size.width - 1 && visible.height >= noeud.size.height - 1,
        )
    }
}
