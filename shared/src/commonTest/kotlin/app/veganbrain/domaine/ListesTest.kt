package app.veganbrain.domaine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** LIS-01, LIS-05 et LIS-06 (docs/criteres.md). Données des maquettes, fictives. */
class ListesTest {
    private fun hlc(instant: Int, appareil: String = "a") = "${instant.toString().padStart(15, '0')}-00000-$appareil"

    private fun produit(
        nom: String,
        instant: Int,
        note: Note? = null,
        marque: String = "",
        categorie: String = "",
        appareil: String = "a",
    ) = Produit(nom, hlc(instant, appareil), nom, marque, categorie, note, "")

    private fun recette(nom: String, instant: Int) =
        Recette(nom, hlc(instant), nom, Source(TypeSource.Livre), Note.Bon, "")

    @Test
    fun sousTitreDUnProduit() {
        val complet = produit("P", 1, marque = "Les Prés Verts", categorie = "Simili-carné")
        assertEquals("Les Prés Verts · Simili-carné", Listes.sousTitre(complet))
        assertEquals("Les Prés Verts", Listes.sousTitre(complet.copy(categorie = "")))
        assertEquals("Simili-carné", Listes.sousTitre(complet.copy(marque = "  ")))
        assertNull(Listes.sousTitre(produit("P", 1)))
    }

    // LIS-04 et SCN-15 : un produit sans note qui a un code-barres est « scanné en magasin ».
    @Test
    fun sousTitreDUnProduitScanneSansNote() {
        val scanne = produit("P", 1, marque = "Atelier du Blé").copy(codeBarres = "2000000000008")
        assertEquals("Atelier du Blé · scanné en magasin", Listes.sousTitre(scanne))
        assertEquals(
            "Atelier du Blé · scanné en magasin",
            Listes.sousTitre(scanne.copy(categorie = "Simili-carné")),
            "créé depuis l'écran Erreur, avec une catégorie",
        )
        assertEquals("scanné en magasin", Listes.sousTitre(scanne.copy(marque = "")), "sans marque")
        assertEquals("Atelier du Blé · Simili-carné", Listes.sousTitre(scanne.copy(categorie = "Simili-carné", note = Note.Bon)), "noté")
        assertEquals(
            "Les Prés Verts · Simili-carné",
            Listes.sousTitre(produit("P", 1, marque = "Les Prés Verts", categorie = "Simili-carné")),
            "créé à la main, sans code ni note",
        )
    }

    @Test
    fun sousTitreDUneRecette() {
        mapOf(
            Source(TypeSource.Livre) to "Livre",
            Source(TypeSource.Livre, page = "84", livre = "Mon livre") to "Livre · page 84",
            Source(TypeSource.Livre, livre = "Mon livre de cuisine") to "Livre · Mon livre de cuisine",
            Source(TypeSource.Insta) to "Insta",
            Source(TypeSource.Insta, lien = "https://www.instagram.com/p/abc") to "Insta · lien enregistré",
            Source(TypeSource.Adaptee) to "Adaptée",
            Source(TypeSource.Adaptee, origine = "Blanquette de veau") to "Adaptée · Blanquette de veau",
        ).forEach { (source, attendu) -> assertEquals(attendu, Listes.sousTitre(source)) }
    }

    @Test
    fun aNoterDAbordPuisLesPlusRecents() {
        val a = produit("A", 1, Note.Bon)
        val b = produit("B", 2)
        val c = produit("C", 3, Note.Extra)
        assertEquals(listOf("B", "C", "A"), Listes.produits(listOf(a, b, c)).map { it.nom })
        assertEquals(listOf("C", "B", "A"), Listes.produits(listOf(a, b.copy(note = Note.Bon), c)).map { it.nom })
    }

    @Test
    fun aDateEgaleLOrdreAlphabetique() {
        val produits = listOf(produit("Œufs de tofu", 5, appareil = "z"), produit("Zeste", 5), produit("éclair", 5))
        assertEquals(listOf("éclair", "Œufs de tofu", "Zeste"), Listes.produits(produits).map { it.nom })
    }

    @Test
    fun recettesDeLaPlusRecenteALaPlusAncienne() {
        val recettes = listOf(recette("B", 2), recette("A", 1), recette("C", 3))
        assertEquals(listOf("C", "B", "A"), Listes.recettes(recettes).map { it.nom })
    }
}
