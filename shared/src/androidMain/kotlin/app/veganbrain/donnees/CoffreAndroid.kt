package app.veganbrain.donnees

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Le secret chiffré en AES-GCM par une clé qui ne sort pas d'Android Keystore
 * (https://developer.android.com/privacy-and-security/keystore), dans un fichier que le système ne sauvegarde pas.
 * Fichier : le vecteur d'initialisation, puis le texte chiffré.
 */
internal class CoffreAndroid(contexte: Context) : Coffre {
    private val fichier = File(contexte.noBackupFilesDir, "liaison")

    override fun lire(): String? = essayer {
        if (!fichier.exists()) return null
        val octets = fichier.readBytes()
        val chiffre = Cipher.getInstance(TRANSFORMATION)
        chiffre.init(Cipher.DECRYPT_MODE, cle() ?: return null, GCMParameterSpec(128, octets, 0, TAILLE_IV))
        chiffre.doFinal(octets, TAILLE_IV, octets.size - TAILLE_IV).decodeToString()
    }

    // Une clé présente mais inutilisable est remplacée : sinon, le téléphone ne pourrait plus jamais se relier.
    override fun ranger(secret: String): Boolean = essayer { ecrire(secret) }
        ?: essayer {
            KeyStore.getInstance(MAGASIN).apply { load(null) }.deleteEntry(ALIAS)
            ecrire(secret)
        }
        ?: false

    private fun ecrire(secret: String): Boolean {
        val chiffre = Cipher.getInstance(TRANSFORMATION)
        chiffre.init(Cipher.ENCRYPT_MODE, cle() ?: nouvelleCle())
        fichier.writeBytes(chiffre.iv + chiffre.doFinal(secret.encodeToByteArray()))
        return true
    }

    private fun cle(): SecretKey? =
        KeyStore.getInstance(MAGASIN).apply { load(null) }.getKey(ALIAS, null) as SecretKey?

    private fun nouvelleCle(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, MAGASIN).run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    // Clé perdue, fichier coupé ou Keystore en panne : le téléphone se relie de nouveau.
    private inline fun <T> essayer(action: () -> T): T? = try {
        action()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val MAGASIN = "AndroidKeyStore"
        const val ALIAS = "liaison"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAILLE_IV = 12
    }
}
