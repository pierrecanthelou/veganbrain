package app.veganbrain.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.os.Build
import org.junit.Assume.assumeTrue
import org.junit.Before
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
 *   contrôle lève une exception sur les résultats de type ERROR. La page cite le nom accessible absent,
 *   le contraste, la cible tactile trop petite et l'ordre de parcours. Le nom accessible et la cible
 *   tactile y sont éprouvés par un témoin ; mais une cible Compose isolée de 24 dp n'est pas signalée
 *   (essai du 2026-12-06).
 * - A11-03 a donc aussi son propre contrôle, `ciblesTactilesDesOngletsFont48dpSansSeRecouvrir`.
 *   `enableAccessibilityChecks` exige l'API 34 (`@RequiresApi` dans l'artefact) : en dessous, le test
 *   est ignoré, et non compté comme réussi.
 * - Les mêmes contrôles sous `FontScale(2f)` (A11-06, 200 %, le maximum depuis Android 14), plus : aucun
 *   libellé d'onglet n'est tronqué ni coupé.
 *
 * Témoins de scripts/ci/temoins-android.sh : `a11y-bouton-sans-nom` pose dans l'écran un bouton sans nom
 * accessible, le défaut volontaire de la tâche 16, et exige `SpeakableTextPresentCheck` ;
 * `a11y-libelle-coupe` rétrécit le libellé des onglets et exige « un mot est coupé » à 200 % ;
 * `a11y-cibles-trop-petites` et `a11y-cibles-trop-petites-atf` posent deux cibles voisines de 24 dp et
 * exigent l'échec du contrôle d'A11-03, puis celui de `TouchTargetSizeCheck`.
 */
@RunWith(AndroidJUnit4::class)
class AccessibiliteTest {

    @get:Rule
    val regle = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun api34() = assumeTrue("enableAccessibilityChecks exige l'API 34", Build.VERSION.SDK_INT >= 34)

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

    /**
     * A11-03, contrôle propre à la taille de cible : sur chaque onglet, tout élément touchable (action de
     * clic dans l'arbre non fusionné) se touche sur au moins 48 × 48 dp, et sa zone de toucher ne recouvre
     * celle d'aucun autre élément touchable.
     *
     * La zone de toucher est `SemanticsNode.touchBoundsInRoot` (Compose UI 1.13.0) : les limites du nœud,
     * agrandies jusqu'à `ViewConfiguration.minimumTouchTargetSize` (48 dp) pour un élément cliquable. Compose
     * agrandit ainsi seul une cible isolée de 24 dp, ce qui expliquerait qu'ATF ne la signale pas (déduction,
     * docs/criteres.md:206). Mais deux cibles voisines trop petites se partagent cet agrandissement : leurs
     * zones se recouvrent, et chacune se touche alors sur moins de 48 dp. C'est ce que
     * `minimumInteractiveComponentSize` empêche en réservant 48 dp à chaque cible, et ce que vérifie le
     * second contrôle. Témoins : `a11y-cibles-trop-petites`, et `a11y-cibles-trop-petites-atf` sur le même
 * défaut, que `TouchTargetSizeCheck` signale aussi (scripts/ci/temoins-android.sh).
     */
    @Test
    fun ciblesTactilesDesOngletsFont48dpSansSeRecouvrir() {
        regle.setContent { AppVegan() }
        verifierCiblesTactiles("Produits")
        regle.onNodeWithTag("onglets.recettes").performClick()
        verifierCiblesTactiles("Recettes")
    }

    private fun verifierCiblesTactiles(onglet: String) {
        regle.waitForIdle()
        val minimum = with(regle.density) { 48.dp.toPx() }
        val cibles = regle.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("A11-03 : aucun élément touchable sur l'onglet $onglet", cibles.isNotEmpty())
        cibles.forEach { cible ->
            val zone = cible.touchBoundsInRoot
            assertTrue(
                "A11-03 : la zone de toucher de ${nom(cible)} fait ${dp(zone.width)} × ${dp(zone.height)} dp " +
                    "sur l'onglet $onglet, moins de 48 × 48 dp",
                zone.width >= minimum - 1 && zone.height >= minimum - 1,
            )
        }
        cibles.forEachIndexed { i, a ->
            cibles.drop(i + 1).filterNot { b -> parente(a, b) || parente(b, a) }.forEach { b ->
                val commun = a.touchBoundsInRoot.intersect(b.touchBoundsInRoot)
                assertFalse(
                    "A11-03 : les zones de toucher de ${nom(a)} et de ${nom(b)} se recouvrent sur " +
                        "${dp(commun.width)} × ${dp(commun.height)} dp (onglet $onglet) : " +
                        "chacune se touche sur moins de 48 dp",
                    commun.width > 1 && commun.height > 1,
                )
            }
        }
    }

    /** Vrai si `a` est un ancêtre de `b` : un élément touchable peut en contenir un autre. */
    private fun parente(a: SemanticsNode, b: SemanticsNode): Boolean =
        generateSequence(b.parent) { it.parent }.any { it.id == a.id }

    private fun nom(noeud: SemanticsNode): String {
        val config = noeud.config
        val texte = config.getOrNull(SemanticsProperties.TestTag)
            ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.Text)?.joinToString()
        return "« ${texte ?: "nœud ${noeud.id}"} »"
    }

    private fun dp(px: Float): Int = with(regle.density) { px.toDp().value.roundToInt() }

    /** Contrôles ATF sur Produits (au lancement), puis sur Recettes. */
    private fun verifierLesDeuxOnglets() {
        regle.enableAccessibilityChecks()
        regle.onRoot().tryPerformAccessibilityChecks()
        // Toute action relance aussi les contrôles (page citée plus haut).
        regle.onNodeWithTag("onglets.recettes").performClick()
        regle.onRoot().tryPerformAccessibilityChecks()
    }

    /**
     * Le libellé est entier (A11-06) : aucune ligne finie par une ellipse ni plus large que le texte
     * affiché, rien coupé en hauteur, aucun mot coupé en deux lignes, et son cadre n'est pas rogné par
     * un parent.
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
            assertTrue(
                "« $libelle » est coupé à droite à 200 % (ligne $ligne : ${mise.getLineRight(ligne)} px pour ${mise.size.width})",
                mise.getLineRight(ligne) <= mise.size.width + 1,
            )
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
