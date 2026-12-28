package one.aozora.darkhour.ui.export

import java.io.Closeable
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Streams an opaque 24-bit RGB PNG directly to an [OutputStream] one scanline at a time using
 * PNG Sub filtering and bounded chunked zlib deflation. Peak memory stays proportional to a
 * single scanline plus a 64 KiB IDAT buffer regardless of total image height.
 */
internal class StreamingPngEncoder(
    private val output: OutputStream,
    val width: Int,
    val height: Int,
    compressionLevel: Int = DEFAULT_COMPRESSION_LEVEL,
) : Closeable {
    init {
        require(width > 0) { "PNG width must be positive: $width" }
        require(height > 0) { "PNG height must be positive: $height" }
    }

    private val deflater = Deflater(compressionLevel)
    private val crc = CRC32()
    private val intBuffer = ByteArray(4)
    private val scanline = ByteArray(1 + width * 3)
    private val idatBuffer = ByteArray(IDAT_CHUNK_SIZE)
    private var idatLength = 0
    private var headerWritten = false
    private var finished = false
    private var closed = false
    private var rowsWritten = 0

    fun writeHeader() {
        check(!closed) { "PNG encoder is already closed" }
        check(!headerWritten) { "PNG header already written" }
        output.write(PNG_SIGNATURE)
        val ihdr = ByteArray(13)
        putInt(ihdr, 0, width)
        putInt(ihdr, 4, height)
        ihdr[8] = 8 // 8-bit depth
        ihdr[9] = 2 // Truecolor RGB
        ihdr[10] = 0 // Deflate compression
        ihdr[11] = 0 // Adaptive filtering
        ihdr[12] = 0 // Non-interlaced
        writeChunk(TYPE_IHDR, ihdr, ihdr.size)
        headerWritten = true
    }

    /**
     * Encodes a single row of ARGB_8888 pixels starting at [offset] in [argbPixels].
     */
    fun writeArgbRow(argbPixels: IntArray, offset: Int = 0) {
        check(!closed) { "PNG encoder is already closed" }
        check(!finished) { "PNG encoder is already finished" }
        if (!headerWritten) writeHeader()
        check(rowsWritten < height) { "Cannot write more than $height rows" }
        require(offset >= 0 && offset + width <= argbPixels.size) {
            "Pixel array too small for row width $width at offset $offset (size=${argbPixels.size})"
        }

        // PNG Filter Type 1 (Sub): each channel stores delta from the pixel immediately to its left.
        scanline[0] = FILTER_SUB
        var prevR = 0
        var prevG = 0
        var prevB = 0
        var outIndex = 1
        for (x in 0 until width) {
            val argb = argbPixels[offset + x]
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            scanline[outIndex++] = ((r - prevR) and 0xFF).toByte()
            scanline[outIndex++] = ((g - prevG) and 0xFF).toByte()
            scanline[outIndex++] = ((b - prevB) and 0xFF).toByte()
            prevR = r
            prevG = g
            prevB = b
        }

        deflater.setInput(scanline)
        drainDeflater(finish = false)
        rowsWritten += 1
    }

    fun finish() {
        check(!closed) { "PNG encoder is already closed" }
        if (finished) return
        if (!headerWritten) writeHeader()
        check(rowsWritten == height) {
            "Incomplete PNG image: wrote $rowsWritten of $height rows"
        }

        deflater.finish()
        drainDeflater(finish = true)
        flushIdatChunk()
        writeChunk(TYPE_IEND, EMPTY_BYTES, 0)
        output.flush()
        finished = true
    }

    override fun close() {
        if (closed) return
        closed = true
        deflater.end()
    }

    private fun drainDeflater(finish: Boolean) {
        while (if (finish) !deflater.finished() else !deflater.needsInput()) {
            val available = idatBuffer.size - idatLength
            if (available == 0) {
                flushIdatChunk()
                continue
            }
            val written = deflater.deflate(idatBuffer, idatLength, available)
            if (written > 0) {
                idatLength += written
                if (idatLength == idatBuffer.size) {
                    flushIdatChunk()
                }
            } else if (deflater.needsInput() || deflater.finished()) {
                break
            }
        }
    }

    private fun flushIdatChunk() {
        if (idatLength <= 0) return
        writeChunk(TYPE_IDAT, idatBuffer, idatLength)
        idatLength = 0
    }

    private fun writeChunk(type: ByteArray, data: ByteArray, length: Int) {
        writeInt(length)
        output.write(type)
        if (length > 0) {
            output.write(data, 0, length)
        }
        crc.reset()
        crc.update(type)
        if (length > 0) {
            crc.update(data, 0, length)
        }
        writeInt(crc.value.toInt())
    }

    private fun writeInt(value: Int) {
        putInt(intBuffer, 0, value)
        output.write(intBuffer)
    }

    private fun putInt(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value ushr 24).toByte()
        target[offset + 1] = (value ushr 16).toByte()
        target[offset + 2] = (value ushr 8).toByte()
        target[offset + 3] = value.toByte()
    }

    companion object {
        private const val DEFAULT_COMPRESSION_LEVEL = 6
        private const val IDAT_CHUNK_SIZE = 64 * 1024
        private const val FILTER_SUB: Byte = 1
        private val EMPTY_BYTES = ByteArray(0)
        private val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A,
        )
        private val TYPE_IHDR = byteArrayOf('I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte())
        private val TYPE_IDAT = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), 'A'.code.toByte(), 'T'.code.toByte())
        private val TYPE_IEND = byteArrayOf('I'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte())
    }
}
