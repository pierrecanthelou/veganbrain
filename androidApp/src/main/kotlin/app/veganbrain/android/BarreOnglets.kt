package app.veganbrain.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.veganbrain.android.theme.Theme
import app.veganbrain.android.theme.compose
import app.veganbrain.design.Jetons
import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Onglet
import app.veganbrain.presentation.OngletsEtat

private val ROND = 60.dp
private val PISTE = 48.dp

/**
 * Barre de la maquette (Main.dc.html:87-100) : une piste, un « + » rond au centre, et une capsule qui englobe
 * l'onglet courant et ce rond, pour dire ce qu'on ajoute (README, Couleurs). Libellé en `etiquette`, plus
 * petit que les 14 px de la maquette : à 200 % il doit tenir entier sur un écran de 320 dp (A11-06).
 */
@Composable
fun BarreOnglets(etat: OngletsEtat, choisir: (Onglet) -> Unit, ajouter: (Entite) -> Unit) {
    val palette = Theme.palette
    val surProduits = etat.courant == Onglet.Produits
    val piste = (if (surProduits) palette.pisteProduits else palette.pisteRecettes).compose
    val capsule = (if (surProduits) palette.potironClair else palette.violetteClair).compose
    Row(
        Modifier
            .fillMaxWidth()
            .background(palette.fond.compose)
            .navigationBarsPadding()
            .padding(horizontal = Jetons.Espacements.space4.dp, vertical = Jetons.Espacements.space2.dp)
            .selectableGroup()
            .drawBehind {
                val haut = ROND.toPx().coerceAtMost(size.height) - PISTE.toPx()
                val hauteur = size.height - haut
                val origine = Offset(0f, haut / 2)
                val rayon = CornerRadius(hauteur / 2)
                drawRoundRect(piste, origine, Size(size.width, hauteur), rayon)
                val largeur = (size.width + ROND.toPx()) / 2 + 4.dp.toPx()
                val gauche = if (surProduits) 0f else size.width - largeur
                drawRoundRect(capsule, origine.copy(x = gauche), Size(largeur, hauteur), rayon)
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OngletBarre(Onglet.Produits, etat, choisir)
        BoutonAjouter(etat.courant, ajouter)
        OngletBarre(Onglet.Recettes, etat, choisir)
    }
}

@Composable
private fun RowScope.OngletBarre(onglet: Onglet, etat: OngletsEtat, choisir: (Onglet) -> Unit) {
    val courant = etat.estCourant(onglet)
    val couleur = (if (courant) Theme.palette.encre else Theme.palette.encreDouce).compose
    Row(
        Modifier
            .weight(1f)
            .heightIn(min = PISTE)
            .selectable(selected = courant, role = Role.Tab) { choisir(onglet) }
            .testTag(identifiant(onglet)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (LocalDensity.current.fontScale <= 1.3f) {
            Icone(if (onglet == Onglet.Produits) Icones.produits else Icones.recettes, Modifier.size(22.dp), couleur)
            Spacer(Modifier.width(6.dp))
        }
        Text(libelle(onglet), style = Jetons.Textes.etiquette.compose, color = couleur)
    }
}

/** LIS-09 (provisoire : ouvre « Nouveau produit », et non le scan) et LIS-10. */
@Composable
private fun BoutonAjouter(courant: Onglet, ajouter: (Entite) -> Unit) {
    val surProduits = courant == Onglet.Produits
    val nom = stringResource(if (surProduits) R.string.ajouter_produit else R.string.ajouter_recette)
    Box(
        Modifier
            .size(ROND)
            .clip(CircleShape)
            .background((if (surProduits) Theme.palette.potiron else Theme.palette.violette).compose)
            .clickable(role = Role.Button) { ajouter(if (surProduits) Entite.Produit else Entite.Recette) }
            .semantics { contentDescription = nom }
            .testTag(if (surProduits) "produits.ajouter" else "recettes.ajouter"),
        contentAlignment = Alignment.Center,
    ) {
        Icone(Icones.plus, Modifier.size(28.dp), Theme.palette.encreSurCouleur.compose)
    }
}

@Composable
private fun libelle(onglet: Onglet): String = when (onglet) {
    Onglet.Produits -> stringResource(R.string.onglet_produits)
    Onglet.Recettes -> stringResource(R.string.onglet_recettes)
}

/** Identifiants communs Android et iOS : docs/criteres.md §13. */
private fun identifiant(onglet: Onglet): String = when (onglet) {
    Onglet.Produits -> "onglets.produits"
    Onglet.Recettes -> "onglets.recettes"
}
