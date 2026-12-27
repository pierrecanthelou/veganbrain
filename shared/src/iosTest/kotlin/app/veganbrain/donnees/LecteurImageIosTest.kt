package app.veganbrain.donnees

import app.veganbrain.domaine.Dimensions
import app.veganbrain.domaine.ReductionPhoto
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImageOrientation
import platform.UIKit.UIImagePNGRepresentation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SYN-12 : le vrai décodeur et le vrai encodeur d'iOS. */
@OptIn(ExperimentalForeignApi::class)
class LecteurImageIosTest {
    private val lecteur = LecteurImageIos()

    private fun image(largeur: Double, hauteur: Double): UIImage {
        val format = UIGraphicsImageRendererFormat().apply { scale = 1.0 }
        return UIGraphicsImageRenderer(CGSizeMake(largeur, hauteur), format).imageWithActions { contexte ->
            UIColor.greenColor.setFill()
            contexte?.fillRect(CGRectMake(0.0, 0.0, largeur / 2, hauteur))
        }
    }

    private fun reduire(octets: ByteArray): ByteArray = assertNotNull(ReductionPhoto.reduire(assertNotNull(lecteur.ouvrir(octets))))

    private fun dimensions(jpeg: ByteArray): Dimensions = assertNotNull(lecteur.ouvrir(jpeg)).dimensions

    private fun estJpeg(octets: ByteArray) = octets.take(3) == listOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())

    @Test
    fun unePhotoDe4000Sur3000PasseA1600Sur1200() {
        val jpeg = reduire(assertNotNull(UIImageJPEGRepresentation(image(4_000.0, 3_000.0), 0.9)).enOctets())
        assertTrue(estJpeg(jpeg))
        assertTrue(jpeg.size <= ReductionPhoto.TAILLE_MAX)
        assertEquals(Dimensions(1_600, 1_200), dimensions(jpeg))
    }

    @Test
    fun unPngDe400ResteA400EtDevientJpeg() {
        val jpeg = reduire(assertNotNull(UIImagePNGRepresentation(image(400.0, 400.0))).enOctets())
        assertTrue(estJpeg(jpeg))
        assertEquals(Dimensions(400, 400), dimensions(jpeg))
    }

    /** Un iPhone tenu droit enregistre une image couchée et son orientation : la photo envoyée est debout. */
    @Test
    fun lOrientationEstAppliquee() {
        val couchee = UIImage(cGImage = image(800.0, 600.0).CGImage, scale = 1.0, orientation = UIImageOrientation.UIImageOrientationRight)
        val jpeg = reduire(assertNotNull(UIImageJPEGRepresentation(couchee, 0.9)).enOctets())
        assertEquals(Dimensions(600, 800), dimensions(jpeg))
    }

    @Test
    fun ceQuiNEstPasUneImageNeSOuvrePas() {
        assertNull(lecteur.ouvrir(ByteArray(0)))
        assertNull(lecteur.ouvrir("<html>".encodeToByteArray()))
    }
}
