package app.veganbrain.donnees

import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSince1970

internal actual fun moisLocal(instant: Long): String {
    val date = NSDate.dateWithTimeIntervalSince1970(instant / 1000.0)
    val composantes = NSCalendar.currentCalendar.components(NSCalendarUnitYear or NSCalendarUnitMonth, fromDate = date)
    return "${composantes.year.toString().padStart(4, '0')}-${composantes.month.toString().padStart(2, '0')}"
}
