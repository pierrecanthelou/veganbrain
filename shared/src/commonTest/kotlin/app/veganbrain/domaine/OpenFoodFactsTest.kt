package app.veganbrain.domaine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * OFF-03 : correspondance des champs (docs/suivi.md, tâche 29, choix annoncé). Réponses de la forme observée le
 * 2026-12-24 sur world.openfoodfacts.net et world.openfoodfacts.org ; produits fictifs.
 */
class OpenFoodFactsTest {
    private fun produit(json: String) = ProduitOff.lire(Json.parseToJsonElement(json).jsonObject)

    @Test
    fun nomFrancaisPuisNomParDefaut() {
        assertEquals("Boisson avoine", produit("""{"product_name":"Oat drink","product_name_fr":"Boisson avoine"}""").nom)
        assertEquals("Oat drink", produit("""{"product_name":"Oat drink","product_name_fr":""}""").nom)
        assertEquals("Oat drink", produit("""{"product_name":"Oat drink"}""").nom)
        assertEquals("", produit("""{}""").nom)
    }

    @Test
    fun marqueTelleQuelle() {
        assertEquals("Avoine du Nord, Nordique", produit("""{"brands":"Avoine du Nord, Nordique"}""").marque)
        assertEquals("", produit("""{"brands":""}""").marque)
    }

    @Test
    fun categorieLaDerniereTraduite() {
        val json = """{"categories_tags_fr":["Petit-déjeuners","Produits à tartiner","Pâtes à tartiner aux noisettes","en:Confectionary based spreads"]}"""
        assertEquals("Pâtes à tartiner aux noisettes", produit(json).categorie)
        assertEquals("", produit("""{"categories_tags_fr":["en:Spreads"]}""").categorie, "aucune traduite")
        assertEquals("", produit("""{"categories_tags_fr":[]}""").categorie)
        assertEquals("", produit("""{}""").categorie)
    }

    @Test
    fun lesEspacesAutourSontRetires() {
        val lu = produit("""{"product_name_fr":"  Tofu fumé ","brands":" Les Prés Verts ","categories_tags_fr":[" Tofu "]}""")
        assertEquals(ProduitOff("Tofu fumé", "Les Prés Verts", "Tofu"), lu)
    }

    @Test
    fun uneValeurDUnAutreTypeCompteCommeVide() {
        assertEquals(ProduitOff("", "", ""), produit("""{"product_name":1,"brands":null,"categories_tags_fr":"Tofu"}"""))
    }
}
