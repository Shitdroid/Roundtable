package com.shitdroid.roundtable.server

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Renders a QR code as a grayscale PNG with plain JDK classes.
 * java.awt is not available on Android, where this server also runs.
 */
fun qrPngBytes(text: String, size: Int = 512): ByteArray {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val width = matrix.width
    val height = matrix.height
    val raw = ByteArray(height * (width + 1))
    var index = 0
    for (y in 0 until height) {
        raw[index++] = 0 // PNG filter: none
        for (x in 0 until width) {
            raw[index++] = if (matrix[x, y]) 0 else 255.toByte()
        }
    }

    val compressed = ByteArrayOutputStream()
    val deflater = Deflater(Deflater.BEST_COMPRESSION)
    try {
        deflater.setInput(raw)
        deflater.finish()
        val buffer = ByteArray(16 * 1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            if (count <= 0) break
            compressed.write(buffer, 0, count)
        }
    } finally {
        deflater.end()
    }

    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
    val header = ByteArrayOutputStream()
    writeInt(header, width)
    writeInt(header, height)
    header.write(8) // bit depth
    header.write(0) // color type: grayscale
    header.write(0) // compression
    header.write(0) // filter
    header.write(0) // interlace
    writeChunk(out, "IHDR", header.toByteArray())
    writeChunk(out, "IDAT", compressed.toByteArray())
    writeChunk(out, "IEND", ByteArray(0))
    return out.toByteArray()
}

private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
    writeInt(out, data.size)
    val typeBytes = type.toByteArray(Charsets.US_ASCII)
    out.write(typeBytes)
    out.write(data)
    val crc = CRC32()
    crc.update(typeBytes)
    crc.update(data)
    writeInt(out, crc.value.toInt())
}

private fun writeInt(out: ByteArrayOutputStream, value: Int) {
    out.write((value ushr 24) and 0xFF)
    out.write((value ushr 16) and 0xFF)
    out.write((value ushr 8) and 0xFF)
    out.write(value and 0xFF)
}
