package app.veganbrain.domaine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * CHR-04 (docs/criteres.md:59), tâche 17 : la recherche ignore la casse et les accents, lit « œ » comme
 * « oe » et « æ » comme « ae », trouve la saisie n'importe où dans le champ, et l'apostrophe droite vaut
 * l'apostrophe typographique. Exemples tirés des données des maquettes (Main.dc.html:109-122,
 * Recettes.dc.html:104-116), comme dans la ligne du critère.
 */
class RechercheTest {

    @Test
    fun exemplesDeChr04() {
        assertTrue(Recherche.correspond("Crème d’avoine cuisine", "creme")) // apostrophe de Main.dc.html:116
        assertTrue(Recherche.correspond("Nuggets de blé", "BLE"))
        assertTrue(Recherche.correspond("Atelier du Blé", "BLE"))
        assertTrue(Recherche.correspond("Mayonnaise sans œuf", "oeuf"))
        assertTrue(Recherche.correspond("Quiche aux poireaux sans œuf", "oeuf"))
        assertTrue(Recherche.correspond("Crêpes sans œuf", "oeuf"))
    }

    @Test
    fun laSaisieAccentueeTrouveLeTexteSansAccent() {
        assertTrue(Recherche.correspond("Creme d'avoine", "crème"))
        assertTrue(Recherche.correspond("Mayonnaise sans oeuf", "Œuf"))
    }

    @Test
    fun normalisationDesLettres() {
        assertEquals("creme brulee", Recherche.normaliser("Crème Brûlée"))
        assertEquals("ecole a l'ile", Recherche.normaliser("ÉCOLE À L'ÎLE"))
        assertEquals("francois noel", Recherche.normaliser("François Noël"))
        assertEquals("oeuf coeur", Recherche.normaliser("Œuf cœur"))
        assertEquals("aeroport caecum", Recherche.normaliser("Æroport cæcum"))
        assertEquals("hay les roses", Recherche.normaliser("Haÿ les Roses"))
    }

    @Test
    fun lesDeuxApostrophesSeValent() {
        assertTrue(Recherche.correspond("Crème d’avoine", "d'avoine"))
        assertTrue(Recherche.correspond("Crème d'avoine", "d’avoine"))
        assertEquals("l'ete", Recherche.normaliser("L’été"))
    }

    @Test
    fun laSaisieEstTrouveeNImporteOu() {
        assertTrue(Recherche.correspond("Steak végétal au poivre", "steak"), "au début")
        assertTrue(Recherche.correspond("Steak végétal au poivre", "getal au"), "au milieu, à cheval sur deux mots")
        assertTrue(Recherche.correspond("Steak végétal au poivre", "poivre"), "à la fin")
        assertFalse(Recherche.correspond("Steak végétal au poivre", "poivron"))
        assertFalse(Recherche.correspond("Blé", "blés"), "saisie plus longue que le champ")
    }

    @Test
    fun seulesLesMarquesNonEspacantesSontRetirees() {
        // Bornes du bloc U+0300 à U+036F : les deux extrémités sont retirées, leurs voisines gardées
        // (U+02FF est une lettre modificative, U+0371 une lettre grecque).
        assertEquals("ae", Recherche.normaliser("a\u0300e\u036F"))
        assertEquals("a\u02FFe\u0371", Recherche.normaliser("a\u02FFe\u0371"))
        // Marques non espaçantes (catégorie Mn) hors de ce bloc : supplément des diacritiques (U+1DC4),
        // diacritiques pour symboles (U+20D7), demi-marques (U+FE20).
        assertEquals("eaou", Recherche.normaliser("e\u1DC4a\u20D7o\uFE20u"))
        // Arabe vocalisé : « sukkar » (sucre) avec damma, shadda et fatha (U+064F, U+0651, U+064E).
        assertTrue(Recherche.correspond("\u0633\u064F\u0643\u0651\u064E\u0631", "\u0633\u0643\u0631"))
        // Une marque espaçante (catégorie Mc, voyelle « ā » de la devanagari, U+093E) est une lettre : gardée.
        assertEquals("\u0915\u093E", Recherche.normaliser("\u0915\u093E"))
    }

    @Test
    fun lesMarquesHorsDuPlanDeBaseSontRetirees() {
        // Marques non espa\u00E7antes (Mn) cod\u00E9es en deux `Char` (paire de substituts) : tr\u00E9molo musical
        // (U+1D167), anusvara de la brahmi (U+11001), lettre glagolitique combinante (U+1E000).
        assertEquals("eao", Recherche.normaliser("e\uD834\uDD67a\uD804\uDC01o\uD838\uDC00"))
        // Hors du plan de base mais pas Mn : marque espa\u00E7ante (Mc, candrabindu de la brahmi, U+11000)
        // et symbole (So, cl\u00E9 de sol, U+1D11E). Gard\u00E9es, paires de substituts intactes.
        assertEquals("a\uD804\uDC00b\uD834\uDD1E", Recherche.normaliser("a\uD804\uDC00b\uD834\uDD1E"))
    }

    @Test
    fun espacesInsecablesEtLigaturesTypographiques() {
        // Décomposition de compatibilité (NFKD) : insécable et insécable fine deviennent des espaces,
        // « ﬁ » (U+FB01) devient « fi ».
        assertTrue(Recherche.correspond("Crème\u00A0brûlée", "creme brulee"))
        assertTrue(Recherche.correspond("Tofu\u202Ffumé", "tofu fume"))
        assertEquals("filet", Recherche.normaliser("\uFB01let"))
    }

    @Test
    fun uneSaisieVideTrouveTout() {
        assertTrue(Recherche.correspond("Tofu brouillé", ""))
    }
}
