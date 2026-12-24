package app.veganbrain.donnees

import java.time.Instant
import java.time.ZoneId

internal actual fun moisLocal(instant: Long): String {
    val date = Instant.ofEpochMilli(instant).atZone(ZoneId.systemDefault())
    // Chiffres latins quelle que soit la langue du téléphone.
    return "${date.year.toString().padStart(4, '0')}-${date.monthValue.toString().padStart(2, '0')}"
}
