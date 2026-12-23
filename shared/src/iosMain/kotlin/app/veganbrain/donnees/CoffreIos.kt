package app.veganbrain.donnees

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Un mot de passe générique du Keychain. `AfterFirstUnlockThisDeviceOnly` : lisible par la tâche périodique, écran
 * verrouillé compris, et jamais copié sur un autre téléphone
 * (https://developer.apple.com/documentation/security/ksecattraccessibleafterfirstunlockthisdeviceonly).
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class CoffreIos : Coffre {
    override fun lire(): String? = avecElement { requete ->
        CFDictionaryAddValue(requete, kSecReturnData, kCFBooleanTrue)
        memScoped {
            val resultat = alloc<CFTypeRefVar>()
            if (SecItemCopyMatching(requete, resultat.ptr) != errSecSuccess) return@avecElement null
            val octets = CFBridgingRelease(resultat.value) as? NSData ?: return@avecElement null
            octets.bytes?.readBytes(octets.length.toInt())?.decodeToString()
        }
    }

    override fun ranger(secret: String): Boolean = avecElement { requete ->
        SecItemDelete(requete)
        val octets = CFBridgingRetain(NSString.create(string = secret).dataUsingEncoding(NSUTF8StringEncoding))
        CFDictionaryAddValue(requete, kSecValueData, octets)
        CFRelease(octets)
        CFDictionaryAddValue(requete, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        SecItemAdd(requete, null) == errSecSuccess
    }

    private fun <T> avecElement(action: (CFMutableDictionaryRef?) -> T): T {
        val requete = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionaryAddValue(requete, kSecClass, kSecClassGenericPassword)
        ajouterTexte(requete, kSecAttrService, "app.veganbrain.ios")
        ajouterTexte(requete, kSecAttrAccount, "liaison")
        return try {
            action(requete)
        } finally {
            CFRelease(requete)
        }
    }

    // Le dictionnaire retient la valeur : la nôtre est rendue aussitôt.
    private fun ajouterTexte(requete: CFMutableDictionaryRef?, cle: CFTypeRef?, texte: String) {
        val valeur = CFBridgingRetain(NSString.create(string = texte))
        CFDictionaryAddValue(requete, cle, valeur)
        CFRelease(valeur)
    }
}
