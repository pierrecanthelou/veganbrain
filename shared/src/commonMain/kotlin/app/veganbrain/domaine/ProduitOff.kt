package app.veganbrain.domaine

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Ce qu'Open Food Facts préremplit (SCN-07). Correspondance d'OFF-03, choix annoncé du 2026-12-24 (docs/suivi.md,
 * tâche 29), sur la forme observée ce jour-là : `brands` est une chaîne séparée par des virgules, gardée telle quelle ;
 * `categories` mêle les langues, d'où `categories_tags_fr`, de la plus générale à la plus précise, où une catégorie
 * non traduite garde son préfixe de langue (« en:… »). Un champ absent, vide ou d'un autre type reste vide.
 * `image` : adresse de la photo de face (FPR-09).
 */
data class ProduitOff(val nom: String, val marque: String, val categorie: String, val image: String = "") {
    companion object {
        /** Les champs demandés à OFF (OFF-01). */
        val CHAMPS = listOf("product_name", "product_name_fr", "brands", "categories_tags_fr", "image_front_url")

        private val PREFIXE_DE_LANGUE = Regex("^[a-z]{2,3}:")

        fun lire(produit: JsonObject): ProduitOff = ProduitOff(
            nom = produit.texte("product_name_fr").ifEmpty { produit.texte("product_name") },
            marque = produit.texte("brands"),
            categorie = (produit["categories_tags_fr"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content?.trim() }
                .lastOrNull { it.isNotEmpty() && !PREFIXE_DE_LANGUE.containsMatchIn(it) }
                .orEmpty(),
            image = produit.texte("image_front_url"),
        )

        private fun JsonObject.texte(champ: String): String =
            (this[champ] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
    }
}
