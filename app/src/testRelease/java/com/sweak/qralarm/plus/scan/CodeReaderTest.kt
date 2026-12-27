package com.sweak.qralarm.plus.scan

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.junit.Test

class CodeReaderTest {

    private val width = 1280
    private val height = 720
    private val stride = 1344

    /** A camera frame with the code in the centre; [sideways] = phone held upright. */
    private fun frame(text: String, format: BarcodeFormat, sideways: Boolean, inverted: Boolean = false): ByteArray {
        val w = 420
        val h = if (format == BarcodeFormat.QR_CODE) w else 200
        val code = MultiFormatWriter().encode(text, format, w, h)
        val black = (if (inverted) 230 else 20).toByte()
        val white = (if (inverted) 20 else 230).toByte()
        val data = ByteArray(stride * height) { white }
        for (y in 0 until code.height) for (x in 0 until code.width) if (code[x, y]) {
            val fx = width / 2 + if (sideways) y - code.height / 2 else x - code.width / 2
            val fy = height / 2 + if (sideways) code.width / 2 - x else y - code.height / 2
            data[fy * stride + fx] = black
        }
        return data
    }

    private fun CodeReader.read(frame: ByteArray) = read(frame, stride, width, height)

    private fun readsAfterThreeFrames(text: String, format: BarcodeFormat, sideways: Boolean) {
        val reader = CodeReader()
        val frame = frame(text, format, sideways)
        assertThat(reader.read(frame), "$format 1").isNull()
        assertThat(reader.read(frame), "$format 2").isNull()
        assertThat(reader.read(frame), "$format 3").isEqualTo(text)
    }

    @Test
    fun `reads product bar codes with the phone upright and lying`() {
        for (sideways in listOf(true, false)) {
            readsAfterThreeFrames("8410076472885".withEanCheck(), BarcodeFormat.EAN_13, sideways)
            readsAfterThreeFrames("96385074", BarcodeFormat.EAN_8, sideways)
            readsAfterThreeFrames("DESPERTAR-1", BarcodeFormat.CODE_128, sideways)
        }
    }

    @Test
    fun `reads QR codes at once`() {
        for (sideways in listOf(true, false)) {
            assertThat(CodeReader().read(frame("hola", BarcodeFormat.QR_CODE, sideways))).isEqualTo("hola")
        }
        assertThat(CodeReader().read(frame("hola", BarcodeFormat.QR_CODE, false, inverted = true))).isEqualTo("hola")
    }

    @Test
    fun `a different bar code starts the count again`() {
        val reader = CodeReader()
        val a = frame("DESPERTAR-1", BarcodeFormat.CODE_128, true)
        val b = frame("DESPERTAR-2", BarcodeFormat.CODE_128, true)
        assertThat(listOf(a, a, b, a, a).map { reader.read(it) }.firstOrNull { it != null }).isNull()
        assertThat(reader.read(a)).isEqualTo("DESPERTAR-1")
    }

    @Test
    fun `finds nothing in an empty frame`() {
        assertThat(CodeReader().read(ByteArray(stride * height) { 120 })).isNull()
    }

    @Test
    fun `a QR then an upright product barcode completes one alarm`() {
        val scan = com.sweak.qralarm.core.domain.alarm.ScanSequence(listOf("bath", "96385074"), listOf("Baño", "Café"))
        val reader = CodeReader()
        val qr = frame("bath", BarcodeFormat.QR_CODE, true)
        val bar = frame("96385074", BarcodeFormat.EAN_8, true)
        val results = listOf(qr, qr, bar, bar, bar).mapNotNull { image ->
            reader.read(image)?.let { scan.accept(it).name }
        }
        assertThat(results).isEqualTo(listOf("NEXT", "REPEATED", "COMPLETE"))
    }

    private fun String.withEanCheck(): String {
        val body = take(12)
        val sum = body.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
        return body + (10 - sum % 10) % 10
    }
}
