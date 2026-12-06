package app.veganbrain.domaine

import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCanonicalMapping

// NSString.decomposedStringWithCanonicalMapping, forme D (NFD) d'Unicode :
// https://developer.apple.com/documentation/foundation/nsstring/decomposedstringwithcanonicalmapping
@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun decomposer(texte: String): String = (texte as NSString).decomposedStringWithCanonicalMapping
