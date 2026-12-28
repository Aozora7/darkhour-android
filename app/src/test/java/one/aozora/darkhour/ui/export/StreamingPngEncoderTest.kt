package one.aozora.darkhour.ui.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Inflater

class StreamingPngEncoderTest {
    @Test
    fun encodesRgbScanlinesWithValidChunksCrcAndExactPixelFidelity() {
        val width = 97
        val height = 43
        val expected = Array(height) { y ->
            IntArray(width) { x ->
                val r = (x * 7 + y * 3) and 0xFF
                val g = (x * 2 + y * 11) and 0xFF
                val b = ((x xor y) * 5) and 0xFF
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val out = ByteArrayOutputStream()
        StreamingPngEncoder(out, width, height).use { encoder ->
            encoder.writeHeader()
            expected.forEach(encoder::writeArgbRow)
            encoder.finish()
        }

        val decoded = decodeAndVerifyPng(out.toByteArray())
        assertEquals(width, decoded.width)
        assertEquals(height, decoded.height)
        assertTrue(decoded.idatChunkCount >= 1)

        for (y in 0 until height) {
            for (x in 0 until width) {
                assertEquals(
                    "Pixel mismatch at ($x, $y)",
                    expected[y][x] and 0xFFFFFF,
                    decoded.rgbPixels[y * width + x],
                )
            }
        }
    }

    @Test
    fun streamsMultipleIdatChunksForHighEntropyImage() {
        val width = 320
        val height = 240
        var seed = 0x12345678L
        val row = IntArray(width)
        val firstRow = IntArray(width)
        val lastRow = IntArray(width)

        val out = ByteArrayOutputStream()
        StreamingPngEncoder(out, width, height).use { encoder ->
            encoder.writeHeader()
            for (y in 0 until height) {
                for (x in 0 until width) {
                    seed = (seed * 6364136223846793005L + 1442695040888963407L)
                    row[x] = (0xFF shl 24) or ((seed ushr 32).toInt() and 0xFFFFFF)
                }
                if (y == 0) row.copyInto(firstRow)
                if (y == height - 1) row.copyInto(lastRow)
                encoder.writeArgbRow(row)
            }
            encoder.finish()
        }

        val decoded = decodeAndVerifyPng(out.toByteArray())
        assertEquals(width, decoded.width)
        assertEquals(height, decoded.height)
        assertTrue("Expected multiple IDAT chunks, got ${decoded.idatChunkCount}", decoded.idatChunkCount >= 2)
        for (x in 0 until width) {
            assertEquals(firstRow[x] and 0xFFFFFF, decoded.rgbPixels[x])
            assertEquals(lastRow[x] and 0xFFFFFF, decoded.rgbPixels[(height - 1) * width + x])
        }
    }

    @Test(expected = IllegalStateException::class)
    fun finishRejectsIncompleteRowCount() {
        val out = ByteArrayOutputStream()
        StreamingPngEncoder(out, width = 8, height = 4).use { encoder ->
            encoder.writeHeader()
            encoder.writeArgbRow(IntArray(8))
            encoder.finish()
        }
    }

    private class DecodedPng(
        val width: Int,
        val height: Int,
        val idatChunkCount: Int,
        val rgbPixels: IntArray,
    )

    private fun decodeAndVerifyPng(bytes: ByteArray): DecodedPng {
        assertTrue(bytes.size > 32)
        val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        signature.forEachIndexed { idx, expected -> assertEquals(expected, bytes[idx]) }

        val buffer = ByteBuffer.wrap(bytes)
        buffer.position(8)
        var width = -1
        var height = -1
        var idatChunks = 0
        var sawIend = false
        val idatStream = ByteArrayOutputStream()

        while (buffer.hasRemaining()) {
            val length = buffer.int
            val typeBytes = ByteArray(4)
            buffer.get(typeBytes)
            val data = ByteArray(length)
            buffer.get(data)
            val storedCrc = buffer.int

            val crc = CRC32()
            crc.update(typeBytes)
            crc.update(data)
            assertEquals("CRC mismatch for chunk ${String(typeBytes)}", crc.value.toInt(), storedCrc)

            when (String(typeBytes)) {
                "IHDR" -> {
                    val ihdr = ByteBuffer.wrap(data)
                    width = ihdr.int
                    height = ihdr.int
                    assertEquals(8, ihdr.get().toInt())
                    assertEquals(2, ihdr.get().toInt())
                    assertEquals(0, ihdr.get().toInt())
                    assertEquals(0, ihdr.get().toInt())
                    assertEquals(0, ihdr.get().toInt())
                }
                "IDAT" -> {
                    idatChunks += 1
                    idatStream.write(data)
                }
                "IEND" -> {
                    sawIend = true
                    assertEquals(0, length)
                }
            }
        }
        assertTrue("Missing IEND chunk", sawIend)
        assertTrue(width > 0 && height > 0)

        val inflater = Inflater()
        val raw = ByteArray(height * (1 + width * 3))
        try {
            val compressed = idatStream.toByteArray()
            inflater.setInput(compressed)
            val inflated = inflater.inflate(raw)
            assertEquals(raw.size, inflated)
            assertTrue(inflater.finished())
        } finally {
            inflater.end()
        }

        val rgb = IntArray(width * height)
        val stride = 1 + width * 3
        for (y in 0 until height) {
            val rowOffset = y * stride
            val filter = raw[rowOffset].toInt() and 0xFF
            var prevR = 0
            var prevG = 0
            var prevB = 0
            for (x in 0 until width) {
                val rRaw = raw[rowOffset + 1 + x * 3].toInt() and 0xFF
                val gRaw = raw[rowOffset + 2 + x * 3].toInt() and 0xFF
                val bRaw = raw[rowOffset + 3 + x * 3].toInt() and 0xFF
                val r = if (filter == 1) (rRaw + prevR) and 0xFF else rRaw
                val g = if (filter == 1) (gRaw + prevG) and 0xFF else gRaw
                val b = if (filter == 1) (bRaw + prevB) and 0xFF else bRaw
                rgb[y * width + x] = (r shl 16) or (g shl 8) or b
                prevR = r
                prevG = g
                prevB = b
            }
        }
        return DecodedPng(width, height, idatChunks, rgb)
    }
}
