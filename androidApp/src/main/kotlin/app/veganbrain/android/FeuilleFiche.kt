package app.veganbrain.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.veganbrain.android.theme.Theme
import app.veganbrain.android.theme.compose
import app.veganbrain.android.theme.forme
import app.veganbrain.design.Couleur
import app.veganbrain.design.Jetons
import app.veganbrain.design.Rayon
import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.TexteSaisi
import app.veganbrain.domaine.TypeSource
import app.veganbrain.presentation.Boite
import app.veganbrain.presentation.CarnetIntention
import app.veganbrain.presentation.Feuille
import app.veganbrain.presentation.TypeBoite

// Au-delà, les choix côte à côte passent l'un sous l'autre : aucun mot coupé à 200 % (A11-06).
private const val GRANDE_POLICE = 1.3f

/** Fiche produit ou recette (README, Fiches) : une feuille à 72 px du haut, le bouton principal fixe en bas. */
@Composable
fun FeuilleFiche(feuille: Feuille, envoyer: (CarnetIntention) -> Unit) {
    val palette = Theme.palette
    CadreFeuille(
        titre = feuille.titre,
        prefixe = "fiche",
        fermer = { envoyer(CarnetIntention.Fermer) },
        supprimer = if (feuille.peutSupprimer) ({ envoyer(CarnetIntention.Supprimer) }) else null,
        bas = { modifier ->
            Bouton(
                feuille.bouton,
                fond = (if (feuille.entite == Entite.Produit) palette.potiron else palette.violette).compose,
                texte = palette.encreSurCouleur,
                actif = feuille.valide,
                modifier = modifier.testTag("fiche.valider"),
            ) { envoyer(CarnetIntention.Valider) }
        },
    ) {
        when (feuille.entite) {
            Entite.Produit -> ChampsProduit(feuille, envoyer)
            Entite.Recette -> ChampsRecette(feuille, envoyer)
        }
    }
    feuille.boite?.let { BoiteConfirmation(it, envoyer) }
}

/** La feuille elle-même : barre, titre, contenu qui défile, bouton du bas. `prefixe` : celui des identifiants de test. */
@Composable
internal fun CadreFeuille(
    titre: String,
    prefixe: String,
    fermer: () -> Unit,
    supprimer: (() -> Unit)? = null,
    bas: @Composable (Modifier) -> Unit,
    contenu: @Composable () -> Unit,
) {
    val palette = Theme.palette
    val rayon = (Jetons.Rayons.radiusFeuille as Rayon.Px).px.dp
    val forme = RoundedCornerShape(topStart = rayon, topEnd = rayon)
    BackHandler(onBack = fermer)
    Box(
        Modifier
            .fillMaxSize()
            .background(palette.voileFiche.compose)
            .pointerInput(Unit) { detectTapGestures {} }, // la liste, dessous, ne reçoit plus les touchers
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = 72.dp)
                .clip(forme)
                .background(palette.fond.compose)
                // Sans le haut : la feuille commence sous la barre d'état.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .semantics { paneTitle = titre },
        ) {
            BarreFeuille(prefixe, fermer, supprimer)
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Jetons.Espacements.space4.dp, vertical = Jetons.Espacements.space2.dp),
                verticalArrangement = Arrangement.spacedBy(Jetons.Espacements.space3.dp),
            ) {
                Text(
                    titre,
                    Modifier.semantics { heading() },
                    style = Jetons.Textes.titreBarre.compose,
                    color = palette.encre.compose,
                )
                contenu()
            }
            bas(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Jetons.Espacements.space4.dp, vertical = Jetons.Espacements.space2.dp),
            )
        }
    }
}

@Composable
private fun BarreFeuille(prefixe: String, fermer: () -> Unit, supprimer: (() -> Unit)?) {
    val palette = Theme.palette
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Jetons.Espacements.space2.dp)) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = Jetons.Espacements.space2.dp)
                .size(36.dp, 5.dp)
                .background(palette.poignee.compose, Jetons.Rayons.radiusPill.forme),
        )
        if (supprimer != null) {
            Row(
                Modifier
                    .align(Alignment.CenterStart)
                    .clip(Jetons.Rayons.radiusMd.forme)
                    .clickable(role = Role.Button, onClick = supprimer)
                    .testTag("$prefixe.supprimer")
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icone(Icones.corbeille, Modifier.size(20.dp), palette.danger.compose)
                Text(stringResource(R.string.supprimer), style = Jetons.Textes.corpsFort.compose, color = palette.danger.compose)
            }
        }
        val nomFermer = stringResource(R.string.fermer)
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .size(48.dp)
                .clip(Jetons.Rayons.radiusPill.forme)
                .clickable(role = Role.Button, onClick = fermer)
                .semantics { contentDescription = nomFermer }
                .testTag("$prefixe.fermer"),
            contentAlignment = Alignment.Center,
        ) {
            Icone(Icones.croix, Modifier.size(24.dp), palette.encre.compose)
        }
    }
}

@Composable
private fun ChampsProduit(feuille: Feuille, envoyer: (CarnetIntention) -> Unit) {
    val saisie = feuille.saisie
    Champ(feuille.entite to feuille.id, R.string.nom_produit, R.string.aide_nom_produit, saisie.nom, "fiche.nom") {
        envoyer(CarnetIntention.ChangerNom(it))
    }
    Champ(feuille.entite to feuille.id, R.string.marque, R.string.marque, saisie.marque, "fiche.marque") {
        envoyer(CarnetIntention.ChangerMarque(it))
    }
    ChoixNote(saisie.note, envoyer)
    Champ(feuille.entite to feuille.id, R.string.avis, R.string.aide_avis, saisie.avis, "fiche.avis", lignes = 3) {
        envoyer(CarnetIntention.ChangerAvis(it))
    }
}

@Composable
private fun ChampsRecette(feuille: Feuille, envoyer: (CarnetIntention) -> Unit) {
    val saisie = feuille.saisie
    Champ(feuille.entite to feuille.id, R.string.nom_recette, R.string.nom_recette, saisie.nom, "fiche.nom") {
        envoyer(CarnetIntention.ChangerNom(it))
    }
    ChoixSource(saisie.source?.type, envoyer)
    Champ(feuille.entite to feuille.id, R.string.ajustements, R.string.aide_ajustements, saisie.ajustements, "fiche.ajustements", lignes = 3) {
        envoyer(CarnetIntention.ChangerAjustements(it))
    }
    ChoixNote(saisie.note, envoyer)
}

/** Le libellé fait partie du champ : un lecteur d'écran lit les deux ensemble. `cle` : ce qui est ouvert. */
@Composable
internal fun Champ(
    cle: Any?,
    libelle: Int,
    aide: Int,
    valeur: String,
    identifiant: String,
    lignes: Int = 1,
    clavier: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    changer: (String) -> Unit,
) {
    val palette = Theme.palette
    // Texte tenu ici pendant la frappe : l'état du présentateur revient une image plus tard, ce qui ferait
    // sauter le curseur. Reparti de `valeur` à chaque ouverture de fiche.
    var texte by remember(cle) { mutableStateOf(valeur) }
    val interactions = remember { MutableInteractionSource() }
    val focus by interactions.collectIsFocusedAsState()
    BasicTextField(
        value = texte,
        onValueChange = {
            texte = TexteSaisi.limiter(it)
            changer(it)
        },
        modifier = Modifier.fillMaxWidth().testTag(identifiant),
        textStyle = Jetons.Textes.corps.compose.copy(color = palette.encre.compose),
        singleLine = lignes == 1,
        minLines = lignes,
        keyboardOptions = clavier,
        interactionSource = interactions,
        cursorBrush = SolidColor(palette.encre.compose),
    ) { interieur ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(libelle), style = Jetons.Textes.etiquette.compose, color = palette.encre.compose)
            val forme = Jetons.Rayons.radiusMd.forme
            Box(
                Modifier
                    .fillMaxWidth()
                    .then(if (focus) Modifier.border(2.dp, palette.encreDouce.compose, RoundedCornerShape(16.dp)) else Modifier)
                    .padding(4.dp) // contour de focus de 2 px, détaché de 2 px (A11-04)
                    .heightIn(min = 48.dp)
                    .background(palette.surface.compose, forme)
                    .border(1.dp, palette.contourChamp.compose, forme)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = if (lignes == 1) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (texte.isEmpty()) {
                    Text(stringResource(aide), style = Jetons.Textes.corps.compose, color = palette.encreDouce.compose)
                }
                interieur()
            }
        }
    }
}

@Composable
private fun ChoixNote(note: Note?, envoyer: (CarnetIntention) -> Unit) =
    GroupeDeChoix(stringResource(R.string.notre_note), listOf(Note.PasBon, Note.Bon, Note.Extra)) { option, modifier ->
        val identifiant = when (option) {
            Note.PasBon -> "fiche.note-pas-bon"
            Note.Bon -> "fiche.note-bon"
            Note.Extra -> "fiche.note-super"
        }
        Option(
            option.libelle, option == note, couleurDe(option, Theme.palette),
            modifier.heightIn(min = 68.dp).testTag(identifiant), Icones.de(option),
        ) { envoyer(CarnetIntention.ChoisirNote(option)) }
    }

@Composable
private fun ChoixSource(type: TypeSource?, envoyer: (CarnetIntention) -> Unit) =
    GroupeDeChoix(stringResource(R.string.source), TypeSource.entries) { option, modifier ->
        Option(
            option.libelle, option == type, Theme.palette.menthe,
            modifier.heightIn(min = 48.dp).testTag("fiche.source-${option.code}"),
        ) { envoyer(CarnetIntention.ChoisirSource(option)) }
    }

@Composable
private fun <T> GroupeDeChoix(titre: String, options: List<T>, option: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Jetons.Espacements.space2.dp)) {
        Text(titre, style = Jetons.Textes.etiquette.compose, color = Theme.palette.encre.compose)
        CoteACoteOuEmpile { poids -> options.forEach { option(it, poids) } }
    }
}

/** Côte à côte à parts égales, ou empilé en grande police. */
@Composable
private fun CoteACoteOuEmpile(contenu: @Composable (Modifier) -> Unit) {
    val espace = Arrangement.spacedBy(Jetons.Espacements.space2.dp)
    if (LocalDensity.current.fontScale > GRANDE_POLICE) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = espace) { contenu(Modifier.fillMaxWidth()) }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = espace) { contenu(Modifier.weight(1f)) }
    }
}

/** Au repos : fond `repos`, sans contour. Choisie : fond plein et contour collé de 2 px `encre` (A11-11). */
@Composable
private fun Option(libelle: String, choisie: Boolean, fond: Couleur, modifier: Modifier, icone: ImageVector? = null, choisir: () -> Unit) {
    val palette = Theme.palette
    val forme = Jetons.Rayons.radiusMd.forme
    val couleur = (if (choisie) palette.encreSurCouleur else palette.encreDouce).compose
    Column(
        modifier
            .clip(forme)
            .background(if (choisie) fond.compose else palette.repos.compose)
            .then(if (choisie) Modifier.border(2.dp, palette.encre.compose, forme) else Modifier)
            .toggleable(value = choisie, role = Role.Button) { choisir() }
            .padding(Jetons.Espacements.space2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icone != null) Icone(icone, Modifier.size(20.dp), couleur)
        Text(libelle, style = Jetons.Textes.corpsFort.compose, color = couleur, textAlign = TextAlign.Center)
    }
}

/** Boîte modale, nommée par son titre (A11-07). Retour ou toucher à côté : comme le bouton de gauche. */
@Composable
private fun BoiteConfirmation(boite: Boite, envoyer: (CarnetIntention) -> Unit) {
    val palette = Theme.palette
    val suppression = boite.type == TypeBoite.Suppression
    val forme = Jetons.Rayons.radiusXl.forme
    Dialog(onDismissRequest = { envoyer(CarnetIntention.FermerBoite) }) {
        Column(
            Modifier
                .semantics {
                    testTagsAsResourceId = true // une Dialog a sa propre racine Compose
                    paneTitle = boite.titre
                }
                .background(palette.surface.compose, forme)
                // En sombre seulement : l'ombre ne se voit plus sur le voile (README, Danger).
                .then(if (isSystemInDarkTheme()) Modifier.border(1.dp, palette.bordure.compose, forme) else Modifier)
                .verticalScroll(rememberScrollState())
                .padding(Jetons.Espacements.space4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (suppression) {
                Box(
                    Modifier.size(56.dp).background(palette.dangerClair.compose, Jetons.Rayons.radiusPill.forme),
                    contentAlignment = Alignment.Center,
                ) { Icone(Icones.corbeille, Modifier.size(26.dp), palette.danger.compose) }
            }
            Text(
                boite.titre,
                Modifier.semantics { heading() },
                style = Jetons.Textes.titreBarre.compose,
                color = palette.encre.compose,
                textAlign = TextAlign.Center,
            )
            Text(
                buildAnnotatedString {
                    boite.nom?.let { withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("$it. ") } }
                    append(boite.texte)
                },
                style = Jetons.Textes.corps.compose,
                color = palette.encre.compose,
                textAlign = TextAlign.Center,
            )
            CoteACoteOuEmpile { poids ->
                Bouton(
                    boite.annuler, palette.repos.compose, palette.encre,
                    modifier = poids.testTag(if (suppression) "confirmation.annuler" else "abandon.continuer"),
                ) { envoyer(CarnetIntention.FermerBoite) }
                Bouton(
                    boite.confirmer,
                    fond = palette.danger.compose, // les deux font perdre quelque chose (README, Danger)
                    texte = palette.surface,
                    modifier = poids.testTag(if (suppression) "confirmation.supprimer" else "abandon.abandonner"),
                ) { envoyer(CarnetIntention.Confirmer) }
            }
        }
    }
}

/** Grisé (FPR-06, RCT-02) : fond `repos`, texte `encre-douce`, annoncé comme désactivé. */
@Composable
internal fun Bouton(libelle: String, fond: Color, texte: Couleur, modifier: Modifier = Modifier, actif: Boolean = true, action: () -> Unit) {
    val palette = Theme.palette
    Box(
        modifier
            .clip(Jetons.Rayons.radiusMd.forme)
            .background(if (actif) fond else palette.repos.compose)
            .clickable(enabled = actif, role = Role.Button, onClick = action)
            .heightIn(min = 52.dp)
            .padding(horizontal = Jetons.Espacements.space2.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            libelle,
            style = Jetons.Textes.corpsFort.compose,
            color = (if (actif) texte else palette.encreDouce).compose,
            textAlign = TextAlign.Center,
        )
    }
}
