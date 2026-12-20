package app.veganbrain.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.veganbrain.android.theme.Theme
import app.veganbrain.android.theme.compose
import app.veganbrain.android.theme.forme
import app.veganbrain.design.Couleur
import app.veganbrain.design.Jetons
import app.veganbrain.design.Palette
import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.Onglet
import app.veganbrain.presentation.CarnetEtat
import app.veganbrain.presentation.CarnetIntention
import app.veganbrain.presentation.LigneListe

/** Liste des produits ou des recettes (LIS-01 à LIS-07, LIS-11). Recherche et filtres : tranche 4. */
@Composable
fun EcranListe(etat: CarnetEtat, onglet: Onglet, envoyer: (CarnetIntention) -> Unit) {
    val entite = if (onglet == Onglet.Produits) Entite.Produit else Entite.Recette
    val lignes = if (entite == Entite.Produit) etat.produits else etat.recettes
    Column(Modifier.fillMaxSize()) {
        EnTete(entite, etat) { envoyer(CarnetIntention.OuvrirLiaison) }
        when {
            lignes == null -> Unit // base pas encore lue : ni liste ni texte de carnet vide
            lignes.isEmpty() -> Text(
                etat.texteVide(entite),
                Modifier.padding(Jetons.Espacements.space4.dp),
                style = Jetons.Textes.corps.compose,
                color = Theme.palette.encreDouce.compose,
            )
            else -> LazyColumn(contentPadding = PaddingValues(horizontal = Jetons.Espacements.space4.dp)) {
                items(lignes, key = { it.id }) { ligne ->
                    Ligne(ligne, entite) { envoyer(CarnetIntention.Ouvrir(entite, ligne.id)) }
                }
            }
        }
    }
}

@Composable
private fun EnTete(entite: Entite, etat: CarnetEtat, relier: () -> Unit) {
    val palette = Theme.palette
    val section = if (entite == Entite.Produit) palette.potiron else palette.violette
    Column(
        Modifier.fillMaxWidth().padding(Jetons.Espacements.space4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(if (entite == Entite.Produit) R.string.titre_produits else R.string.titre_recettes),
            Modifier.semantics { heading() },
            style = Jetons.Textes.titreEcran.compose,
            color = palette.encre.compose,
        )
        Box(Modifier.size(36.dp, 5.dp).background(section.compose, Jetons.Rayons.radiusPill.forme))
        // ERR-03 : indicateur discret, puis messages, annoncés sans déplacer le focus (A11-12).
        if (etat.nonSynchronise) {
            Text(
                stringResource(R.string.non_synchronise),
                Modifier.padding(top = 4.dp).testTag("liste.non-synchronise"),
                style = Jetons.Textes.secondaire.compose,
                color = palette.encreDouce.compose,
            )
        }
        etat.messages.forEach { message ->
            Text(
                message,
                Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = Jetons.Textes.secondaire.compose,
                color = palette.encre.compose,
            )
        }
        // SYN-18 : absent dès que le téléphone a son accès au serveur.
        if (etat.aRelier) {
            Box(
                Modifier
                    .clickable(role = Role.Button, onClick = relier)
                    .testTag("liste.relier")
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    etat.libelleRelier,
                    style = Jetons.Textes.corpsFort.compose.copy(textDecoration = TextDecoration.Underline),
                    color = palette.encre.compose,
                )
            }
        }
    }
}

@Composable
private fun Ligne(ligne: LigneListe, entite: Entite, ouvrir: () -> Unit) {
    val palette = Theme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = ouvrir)
            .testTag(if (entite == Entite.Produit) "produits.ligne" else "recettes.ligne")
            .heightIn(min = 76.dp)
            // Filet gravé : `bordure`, doublé juste en dessous de `separateur` (README, Couleurs).
            .drawBehind {
                val trait = 1.dp.toPx()
                listOf(palette.bordure to 1.5f, palette.separateur to 0.5f).forEach { (couleur, rang) ->
                    val y = size.height - rang * trait
                    drawLine(couleur.compose, Offset(0f, y), Offset(size.width, y), trait)
                }
            }
            .padding(vertical = Jetons.Espacements.space2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).background(palette.vignette.compose, Jetons.Rayons.radiusMd.forme),
            contentAlignment = Alignment.Center,
        ) {
            Icone(
                if (entite == Entite.Produit) Icones.image else Icones.de(ligne.source),
                Modifier.size(22.dp),
                palette.encreDouce.compose,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                ligne.nom,
                style = Jetons.Textes.corpsFort.compose,
                color = palette.encre.compose,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ligne.sousTitre?.let {
                Text(
                    it,
                    style = Jetons.Textes.secondaire.compose,
                    color = palette.encreDouce.compose,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PastilleNote(ligne)
    }
}

/** LIS-02, LIS-03 : 36 px, icône seule ; « À noter » en pointillés. */
@Composable
private fun PastilleNote(ligne: LigneListe) {
    val palette = Theme.palette
    val note = ligne.note
    Box(
        Modifier
            .size(36.dp)
            .background((note?.let { couleurDe(it, palette) } ?: palette.surface).compose, CircleShape)
            .drawBehind {
                if (note == null) {
                    val trait = 1.5.dp.toPx()
                    val pointilles = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                    drawCircle(palette.encreDouce.compose, (size.minDimension - trait) / 2, style = Stroke(trait, pathEffect = pointilles))
                }
            }
            .semantics { contentDescription = ligne.libelleNote },
        contentAlignment = Alignment.Center,
    ) {
        Icone(Icones.de(note), Modifier.size(18.dp), (if (note == null) palette.encre else palette.encreSurCouleur).compose)
    }
}

internal fun couleurDe(note: Note, palette: Palette): Couleur = when (note) {
    Note.Extra -> palette.noteSuper
    Note.Bon -> palette.noteBon
    Note.PasBon -> palette.notePasBon
}
