package app.veganbrain.android

import android.content.Context
import android.content.ContextWrapper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator

/**
 * SYN-18 (niveau N) : le jeton se relit avec la vraie clé d'Android Keystore, et n'est pas en clair dans le fichier.
 * Le coffre est interne à `shared`, d'où la réflexion.
 */
@RunWith(AndroidJUnit4::class)
class CoffreTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val dossier = File(app.cacheDir, "coffre-de-test").apply { mkdirs() }
    private val fichier = File(dossier, "liaison")

    @After
    fun vider() {
        dossier.deleteRecursively()
    }

    private fun coffre(): Any = Class.forName("app.veganbrain.donnees.CoffreAndroid")
        .getConstructor(Context::class.java)
        .newInstance(object : ContextWrapper(app) { override fun getNoBackupFilesDir() = dossier })

    private fun lire(): Any? = coffre().run { javaClass.getMethod("lire").invoke(this) }

    private fun ranger(secret: String): Any? =
        coffre().run { javaClass.getMethod("ranger", String::class.java).invoke(this, secret) }

    @Test
    fun rangeChiffreEtRelit() {
        assertNull(lire())
        assertEquals(true, ranger("premier"))
        assertEquals(true, ranger("un secret de test"))
        assertEquals("un secret de test", lire())
        assertFalse("secret en clair", fichier.readBytes().decodeToString().contains("secret"))
    }

    /** Une clé du même nom qui ne sait pas chiffrer en GCM : elle est remplacée, et le téléphone se relie. */
    @Test
    fun cleInutilisable() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("liaison")
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("liaison", KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_CBC).build())
            generateKey()
        }
        assertEquals(true, ranger("un secret de test"))
        assertEquals("un secret de test", lire())
    }

    @Test
    fun fichierAbime() {
        ranger("un secret de test")
        fichier.writeBytes(fichier.readBytes().also { it[it.size - 1] = (it.last() + 1).toByte() })
        assertNull(lire())
        fichier.writeBytes(ByteArray(3))
        assertNull(lire())
    }
}
