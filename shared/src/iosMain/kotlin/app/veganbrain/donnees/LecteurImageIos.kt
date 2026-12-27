package app.veganbrain.donnees

import app.veganbrain.domaine.Dimensions
import app.veganbrain.domaine.ImageOuverte
import app.veganbrain.domaine.LecteurImage
import app.veganbrain.domaine.ReductionPhoto
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.posix.memcpy

/**
 * Lit une photo par ImageIO, qui la réduit pendant le décodage : une photo de 48 Mpx n'est jamais entière en mémoire.
 * L'orientation notée par l'appareil photo est appliquée aux pixels ; le JPEG produit ne garde ni elle ni le lieu.
 */
@OptIn(ExperimentalForeignApi::class)
internal class LecteurImageIos : LecteurImage {
    override fun ouvrir(octets: ByteArray): ImageOuverte? {
        if (octets.isEmpty()) return null
        val donnees = octets.asUByteArray().usePinned { CFDataCreate(null, it.addressOf(0), octets.size.toLong()) } ?: return null
        val source = CGImageSourceCreateWithData(donnees, null)
        CFRelease(donnees)
        if (source == null) return null
        try {
            val cote = plusGrandCote(source) ?: return null
            return reduite(source, minOf(cote, ReductionPhoto.COTE_MAX))?.let(::ImageIos)
        } finally {
            CFRelease(source)
        }
    }

    private fun plusGrandCote(source: CGImageSourceRef): Int? {
        val proprietes = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return null
        try {
            return maxOf(
                entier(proprietes, kCGImagePropertyPixelWidth) ?: return null,
                entier(proprietes, kCGImagePropertyPixelHeight) ?: return null,
            )
        } finally {
            CFRelease(proprietes)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun entier(proprietes: CFDictionaryRef, cle: CFStringRef?): Int? = memScoped {
        val nombre = CFDictionaryGetValue(proprietes, cle) as CFNumberRef? ?: return null
        val valeur = alloc<IntVar>()
        if (CFNumberGetValue(nombre, kCFNumberIntType, valeur.ptr)) valeur.value else null
    }

    private fun reduite(source: CGImageSourceRef, cote: Int): UIImage? = memScoped {
        val valeur = alloc<IntVar>().apply { value = cote }
        val cotePx = CFNumberCreate(null, kCFNumberIntType, valeur.ptr)
        val options = CFDictionaryCreateMutable(null, 3, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionaryAddValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
        CFDictionaryAddValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
        CFDictionaryAddValue(options, kCGImageSourceThumbnailMaxPixelSize, cotePx)
        val image = CGImageSourceCreateThumbnailAtIndex(source, 0u, options)
        CFRelease(options)
        CFRelease(cotePx)
        // `UIImage` retient l'image : la nôtre se rend.
        image?.let { UIImage(cGImage = it).also { _ -> CGImageRelease(image) } }
    }
}

@OptIn(ExperimentalForeignApi::class)
private class ImageIos(private val image: UIImage) : ImageOuverte {
    override val dimensions = Dimensions(CGImageGetWidth(image.CGImage).toInt(), CGImageGetHeight(image.CGImage).toInt())

    override fun enJpeg(dimensions: Dimensions, qualite: Int): ByteArray? {
        val largeur = dimensions.largeur.toDouble()
        val hauteur = dimensions.hauteur.toDouble()
        val format = UIGraphicsImageRendererFormat().apply {
            scale = 1.0
            opaque = true
        }
        val cadre = CGRectMake(0.0, 0.0, largeur, hauteur)
        val jpeg = UIGraphicsImageRenderer(CGSizeMake(largeur, hauteur), format)
            .JPEGDataWithCompressionQuality(qualite / 100.0) { contexte ->
                // Le JPEG n'a pas de transparence : fond blanc sous un PNG détouré, au lieu du noir.
                UIColor.whiteColor.setFill()
                contexte?.fillRect(cadre)
                image.drawInRect(cadre)
            }
        return jpeg.enOctets().takeIf { it.isNotEmpty() }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.enOctets(): ByteArray {
    val octets = ByteArray(length.toInt())
    if (octets.isNotEmpty()) octets.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return octets
}
