package app.veganbrain.domaine

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSMakeRange
import platform.Foundation.NSRegularExpression
import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCompatibilityMapping
import platform.Foundation.stringByReplacingMatchesInString

// NSString.decomposedStringWithCompatibilityMapping, forme KD (NFKD) d'Unicode :
// https://developer.apple.com/documentation/foundation/nsstring/decomposedstringwithcompatibilitymapping
@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun decomposer(texte: String): String = (texte as NSString).decomposedStringWithCompatibilityMapping

// Expression régulière d'ICU, que suit NSRegularExpression : un ensemble entre crochets lit exactement
// un point de code du texte, paire de substituts comprise
// (https://unicode-org.github.io/icu/userguide/strings/regexp.html, « Case Insensitive Matching »).
@OptIn(ExperimentalForeignApi::class)
private val marquesNonEspacantes = NSRegularExpression.regularExpressionWithPattern("""[\p{Mn}]+""", 0uL, null)!!

@OptIn(ExperimentalForeignApi::class)
@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun retirerMarquesNonEspacantes(texte: String): String =
    marquesNonEspacantes.stringByReplacingMatchesInString(
        texte,
        0uL,
        NSMakeRange(0uL, (texte as NSString).length),
        "",
    )
