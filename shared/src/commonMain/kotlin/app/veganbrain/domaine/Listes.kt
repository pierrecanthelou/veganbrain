package app.veganbrain.domaine

/** Ordre et sous-titres des deux listes : LIS-01, LIS-05 et LIS-06 (docs/criteres.md). */
object Listes {
    const val A_NOTER = "À noter"
    const val A_COMPLETER = "Produit à compléter"

    // « À date égale » : même instant et même compteur, soit l'HLC sans l'identifiant d'appareil.
    private const val TAILLE_DATE = 21

    /** Les « À noter » d'abord ; dans chaque groupe, du plus récemment ajouté au plus ancien. */
    fun produits(produits: List<Produit>): List<Produit> = produits.sortedWith(
        compareBy<Produit> { it.note != null }
            .thenByDescending { it.creation.take(TAILLE_DATE) }
            .thenBy { Recherche.normaliser(it.nom) },
    )

    fun recettes(recettes: List<Recette>): List<Recette> = recettes.sortedWith(
        compareByDescending<Recette> { it.creation.take(TAILLE_DATE) }.thenBy { Recherche.normaliser(it.nom) },
    )

    /** « marque · catégorie » ; une partie vide disparaît avec son « · », null si les deux le sont. */
    fun sousTitre(produit: Produit): String? = joindre(produit.marque, produit.categorie)

    fun sousTitre(source: Source): String = joindre(source.type.libelle, detail(source)) ?: source.type.libelle

    private fun detail(source: Source): String = when (source.type) {
        TypeSource.Insta -> if (source.lien.isBlank()) "" else "lien enregistré"
        TypeSource.Livre -> if (source.page.isBlank()) source.livre else "page ${source.page}"
        TypeSource.Adaptee -> source.origine
    }

    private fun joindre(vararg parties: String): String? =
        parties.filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { null }
}
