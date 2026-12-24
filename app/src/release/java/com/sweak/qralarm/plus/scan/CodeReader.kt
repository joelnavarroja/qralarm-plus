package com.sweak.qralarm.plus.scan

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * Finds a QR or bar code in the centre of a camera frame. ZXing reads bar codes (1D) only along the
 * rows of the image, and the frames of a phone held upright come lying on their side, so each frame
 * is also tried turned 90°. Bar codes misread easily: they count only after [ONE_D_READS] identical
 * reads in a row.
 */
class CodeReader {
    private var lastOneD: String? = null
    private var oneDReads = 0
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to BarcodeFormat.entries, DecodeHintType.TRY_HARDER to true))
    }

    /** The code in this frame (its luminance plane), or null while there is none to trust yet. */
    fun read(luminance: ByteArray, rowStride: Int, width: Int, height: Int): String? {
        val size = (minOf(width, height) * 0.8f).toInt()
        val source = try {
            PlanarYUVLuminanceSource(
                luminance, rowStride, height, (width - size) / 2, (height - size) / 2, size, size, false
            )
        } catch (_: IllegalArgumentException) {
            return null
        }
        val turned by lazy(LazyThreadSafetyMode.NONE) { turn(source.matrix, size) }
        val result = decode(source) ?: decode(turned)
            ?: decode(source.invert()) ?: decode(turned.invert()) ?: return null
        if (result.barcodeFormat in TWO_D) return result.text
        oneDReads = if (result.text == lastOneD) oneDReads + 1 else 1
        lastOneD = result.text
        return result.text.takeIf { oneDReads >= ONE_D_READS }
    }

    private fun turn(square: ByteArray, size: Int): LuminanceSource {
        val turned = ByteArray(size * size)
        for (y in 0 until size) for (x in 0 until size) {
            turned[x * size + (size - 1 - y)] = square[y * size + x]
        }
        return PlanarYUVLuminanceSource(turned, size, size, 0, 0, size, size, false)
    }

    private fun decode(source: LuminanceSource): com.google.zxing.Result? = try {
        reader.reset()
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
    } catch (_: Throwable) {
        null
    }

    companion object {
        const val ONE_D_READS = 3
        private val TWO_D =
            setOf(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.DATA_MATRIX, BarcodeFormat.PDF_417)
    }
}
