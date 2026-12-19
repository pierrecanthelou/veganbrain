package app.veganbrain.android

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.TypeSource

/**
 * Icônes au trait des maquettes (docs/maquettes/Main.dc.html, Produit.dc.html, Recettes.dc.html), tracés
 * recopiés des SVG : cadre de 24, bouts arrondis. Toutes décoratives : le nom accessible est porté par
 * l'élément qui les contient.
 */
object Icones {
    val etoile = icone("etoile", 2.2f, "M12 3.5l2.6 5.3 5.9.9-4.2 4.1 1 5.8L12 16.9 6.7 19.6l1-5.8L3.5 9.7l5.9-.9z")
    val coche = icone("coche", 2.4f, "M5 12.5l4.5 4.5L19 7.5")
    val croix = icone("croix", 2.4f, "M6 6l12 12M18 6L6 18")
    val horloge = icone("horloge", 2.2f, "M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0M12 8v4l3 2")
    val plus = icone("plus", 2.4f, "M12 5v14M5 12h14")
    val corbeille = icone("corbeille", 2f, "M5 7h14M10 7V5h4v2M7 7l1 12h8l1-12M10 11v5M14 11v5")
    val image = icone("image", 1.8f, "M6 5h12a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2H6a2 2 0 0 1 -2 -2V7a2 2 0 0 1 2 -2zM4 16l4.5-4.5 3.5 3.5 2.5-2.5L20 17")
    val produits = icone("produits", 2f, "M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8")
    val recettes = icone("recettes", 2f, "M4 11h16a8 8 0 0 1-16 0zM9 4c0 1.5 1 1.5 1 3M14 4c0 1.5 1 1.5 1 3")

    private val lien = icone("lien", 2f, "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1")
    private val livre = icone("livre", 2f, "M5 4.5h10a3 3 0 0 1 3 3V20H8a3 3 0 0 1-3-3zM5 17a3 3 0 0 1 3-3h10")
    private val fleches = icone("fleches", 2f, "M4 8h13l-3-3M20 16H7l3 3")

    fun de(note: Note?): ImageVector = when (note) {
        Note.Extra -> etoile
        Note.Bon -> coche
        Note.PasBon -> croix
        null -> horloge
    }

    fun de(source: TypeSource?): ImageVector = when (source) {
        TypeSource.Insta -> lien
        TypeSource.Livre, null -> livre
        TypeSource.Adaptee -> fleches
    }

    private fun icone(nom: String, trait: Float, trace: String): ImageVector =
        ImageVector.Builder(nom, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(trace),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = trait,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
}

@Composable
fun Icone(image: ImageVector, modifier: Modifier = Modifier, couleur: Color = LocalContentColor.current) =
    Icon(image, contentDescription = null, modifier = modifier, tint = couleur)
