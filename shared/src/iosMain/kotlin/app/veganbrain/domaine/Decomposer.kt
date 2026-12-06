package app.veganbrain.domaine

import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCompatibilityMapping

// NSString.decomposedStringWithCompatibilityMapping, forme KD (NFKD) d'Unicode :
// https://developer.apple.com/documentation/foundation/nsstring/decomposedstringwithcompatibilitymapping
@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun decomposer(texte: String): String = (texte as NSString).decomposedStringWithCompatibilityMapping
