package nieserverwaltung.service

import nieserverwaltung.UserError
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.ImageInputStream

/** Bildverarbeitung mit Javas ImageIO (SPEC 10.5): prüfen, neu kodieren, Metadaten verwerfen. */
object Images {
    const val NOSES = 10
    const val AVATAR_MAX_BYTES = 5 * 1024 * 1024
    const val AVATAR_MAX_PIXELS = 4000
    const val AVATAR_SIZE = 256
    const val SIGNATURE_MAX_BYTES = 300 * 1024
    const val SIGNATURE_MAX_W = 1200
    const val SIGNATURE_MAX_H = 600

    private fun isJpeg(b: ByteArray) = b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()
    private fun isPng(b: ByteArray) = b.size > 8 && b.copyOfRange(0, 8).contentEquals(
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
    )

    /** Liest ein Bild, nachdem die Maße geprüft wurden (ohne vorher alles zu dekodieren). */
    private fun readChecked(bytes: ByteArray, maxW: Int, maxH: Int): BufferedImage {
        val iis: ImageInputStream = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)) ?: throw UserError("Bild nicht lesbar.")
        iis.use {
            val reader = ImageIO.getImageReaders(iis).asSequence().firstOrNull() ?: throw UserError("Bildformat nicht unterstützt.")
            try {
                reader.input = iis
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                if (w <= 0 || h <= 0 || w > maxW || h > maxH) throw UserError("Das Bild ist zu groß (höchstens ${maxW}x$maxH Pixel).")
                return reader.read(0) ?: throw UserError("Bild nicht lesbar.")
            } catch (e: UserError) {
                throw e
            } catch (e: Exception) {
                throw UserError("Bild nicht lesbar.")
            } finally {
                reader.dispose()
            }
        }
    }

    /** Avatar: JPEG/PNG, max. 5 MB, max. 4000x4000, mittig quadratisch zugeschnitten auf 256x256 JPEG. */
    fun avatar(bytes: ByteArray): ByteArray {
        if (bytes.isEmpty()) throw UserError("Bitte ein Foto hochladen.")
        if (bytes.size > AVATAR_MAX_BYTES) throw UserError("Das Foto ist größer als 5 MB.")
        if (!isJpeg(bytes) && !isPng(bytes)) throw UserError("Nur JPEG- oder PNG-Fotos sind erlaubt.")
        val src = readChecked(bytes, AVATAR_MAX_PIXELS, AVATAR_MAX_PIXELS)
        val side = minOf(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val out = BufferedImage(AVATAR_SIZE, AVATAR_SIZE, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        try {
            g.color = java.awt.Color.WHITE
            g.fillRect(0, 0, AVATAR_SIZE, AVATAR_SIZE)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(src, 0, 0, AVATAR_SIZE, AVATAR_SIZE, x, y, x + side, y + side, null)
        } finally {
            g.dispose()
        }
        return jpeg(out, 0.85f)
    }

    private fun jpeg(img: BufferedImage, quality: Float): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val bos = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(bos).use { ios ->
            writer.output = ios
            val p = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality
            }
            writer.write(null, IIOImage(img, null, null), p)
            writer.dispose()
        }
        return bos.toByteArray()
    }

    /** Unterschrift als `data:image/png;base64,...` aus dem Canvas. Wird neu kodiert. */
    fun signature(dataUrl: String): ByteArray {
        val prefix = "data:image/png;base64,"
        if (!dataUrl.startsWith(prefix)) throw UserError("Bitte unterschreiben.")
        val bytes = runCatching { Base64.getDecoder().decode(dataUrl.substring(prefix.length)) }.getOrNull()
            ?: throw UserError("Unterschrift nicht lesbar.")
        if (bytes.size > SIGNATURE_MAX_BYTES) throw UserError("Die Unterschrift ist zu groß.")
        if (!isPng(bytes)) throw UserError("Unterschrift nicht lesbar.")
        val src = readChecked(bytes, SIGNATURE_MAX_W, SIGNATURE_MAX_H)
        if (isBlank(src)) throw UserError("Das Unterschriftsfeld ist leer.")
        val out = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_ARGB)
        out.createGraphics().apply { drawImage(src, 0, 0, null); dispose() }
        return ByteArrayOutputStream().also { ImageIO.write(out, "png", it) }.toByteArray()
    }

    /** Leer = keine einzige deckende, dunkle Stelle. */
    private fun isBlank(img: BufferedImage): Boolean {
        var ink = 0
        for (y in 0 until img.height step 2) for (x in 0 until img.width step 2) {
            val argb = img.getRGB(x, y)
            val a = argb ushr 24
            val lum = ((argb shr 16 and 0xFF) + (argb shr 8 and 0xFF) + (argb and 0xFF)) / 3
            if (a > 100 && lum < 160) ink++
            if (ink > 20) return false
        }
        return true
    }

    private val NOSE_COLORS = listOf(
        "#F6C9A8", "#E8B08A", "#D99A6C", "#C68456", "#A86B43",
        "#8A5533", "#F2D3B8", "#E0A77E", "#B97A50", "#7A4A2C",
    )
    private val BG_COLORS = listOf(
        "#FFCF39", "#9AD1F5", "#B8E2A8", "#F7B7C8", "#D6C7F2",
        "#FFD8A8", "#A8E6E2", "#F5E79A", "#C9D6DF", "#F2B5A0",
    )

    /** Zehn gezeichnete Nasen-Avatare (SPEC 4), als SVG erzeugt. */
    /** Hintergrundfarbe der gezeichneten Nase [n], damit das Lichtbild des Ausweises randlos gefüllt ist. */
    fun noseBackground(n: Int): String = BG_COLORS[n - 1]

    fun noseSvg(n: Int): String {
        require(n in 1..NOSES)
        val skin = NOSE_COLORS[n - 1]
        val bg = BG_COLORS[n - 1]
        val w = 46 + (n % 4) * 8 // Breite der Nase
        val h = 58 + (n % 3) * 10 // Länge
        val tip = 30 + (n % 5) * 4 // Größe der Spitze
        val bump = if (n % 2 == 0) 6 else -4 // Höcker
        val extras = when (n) {
            3 -> """<circle cx="78" cy="58" r="5" fill="#C0392B" opacity=".6"/>"""
            5 -> """<path d="M60 150 q14 10 26 0" stroke="#5A3A22" stroke-width="5" fill="none" stroke-linecap="round"/>"""
            7 -> """<circle cx="128" cy="96" r="4" fill="#fff" opacity=".8"/>"""
            9 -> """<path d="M40 40 l14 10 M160 40 l-14 10" stroke="#333" stroke-width="5" stroke-linecap="round"/>"""
            10 -> """<ellipse cx="100" cy="176" rx="34" ry="5" fill="#7FB3D5" opacity=".7"/>"""
            else -> ""
        }
        return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200" width="200" height="200">
<rect width="200" height="200" rx="40" fill="$bg"/>
<path d="M${100 - w / 4} ${40} C ${100 - w / 4 + bump} ${40 + h / 2}, ${100 - w / 2} ${40 + h}, ${100 - w / 2} ${60 + h}
         Q ${100 - w / 2 - 6} ${78 + h}, ${100 - tip / 2} ${80 + h}
         Q 100 ${92 + h}, ${100 + tip / 2} ${80 + h}
         Q ${100 + w / 2 + 6} ${78 + h}, ${100 + w / 2} ${60 + h}
         C ${100 + w / 2} ${40 + h}, ${100 + w / 4 + bump} ${40 + h / 2}, ${100 + w / 4} 40 Z"
      fill="$skin" stroke="#5A3A22" stroke-width="5" stroke-linejoin="round"/>
<ellipse cx="${100 - tip / 3}" cy="${78 + h}" rx="6" ry="4" fill="#5A3A22"/>
<ellipse cx="${100 + tip / 3}" cy="${78 + h}" rx="6" ry="4" fill="#5A3A22"/>
$extras
</svg>"""
    }
}
