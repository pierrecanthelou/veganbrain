package app.veganbrain.domaine

/** Ce que le carnet range. `code` est le nom employé par la synchro (docs/contrat-synchro.md). */
enum class Entite(val code: String) { Produit("produit"), Recette("recette") }

/**
 * Les trois notes. `Extra` est la note « Super » : `super` est un mot réservé en Swift, et Kotlin/Native
 * renommerait le cas.
 */
enum class Note(val code: String, val libelle: String) {
    Extra("super", "Super"),
    Bon("bon", "Bon"),
    PasBon("pas_bon", "Pas bon"),
}

enum class TypeSource(val code: String, val libelle: String) {
    Insta("insta", "Insta"),
    Livre("livre", "Livre"),
    Adaptee("adaptee", "Adaptée"),
}

/** Bloc source d'une recette (RCT-03) : un seul champ de la fiche, avec les textes de son type. */
data class Source(
    val type: TypeSource,
    val lien: String = "",
    val livre: String = "",
    val page: String = "",
    val origine: String = "",
)

/**
 * `creation` : HLC de création, qui ordonne les listes (LIS-06). Une note absente vaut « À noter ». `codeBarres` vide :
 * créé à la main (SCN-11). `donneesOff` : prérempli par Open Food Facts, la fiche porte le lien ODbL (FPR-13).
 */
data class Produit(
    val id: String,
    val creation: String,
    val nom: String,
    val marque: String,
    val categorie: String,
    val note: Note?,
    val avis: String,
    val lieuAchat: String = "",
    val codeBarres: String = "",
    val donneesOff: Boolean = false,
    val photo: Photo? = null,
)

data class Recette(
    val id: String,
    val creation: String,
    val nom: String,
    val source: Source?,
    val note: Note?,
    val ajustements: String,
)
