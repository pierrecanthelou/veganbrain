package app.veganbrain.donnees

/** Le mois civil à l'heure locale du téléphone, « 2026-12 », pour les compteurs d'OFF-04 (choix annoncé). */
internal expect fun moisLocal(instant: Long): String
