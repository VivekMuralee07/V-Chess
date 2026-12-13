package com.vchess.app.share

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * Minimal animated-GIF encoder (GIF89a, one global 256-colour palette, LZW, looping).
 * The palette is built from the frames passed to [palette]; pixels map to the nearest entry.
 */
class GifEncoder(private val out: OutputStream, private val width: Int, private val height: Int, private val palette: IntArray) {
    private val nearest = IntArray(32768) { -1 }
    private var started = false

    init { require(palette.size in 2..256) }

    private fun header() {
        out.write("GIF89a".toByteArray())
        writeShort(width); writeShort(height)
        out.write(0xF7)          // global colour table, 8 bits, 256 entries
        out.write(0); out.write(0)
        for (i in 0 until 256) {
            val c = palette.getOrElse(i) { 0 }
            out.write((c shr 16) and 0xFF); out.write((c shr 8) and 0xFF); out.write(c and 0xFF)
        }
        // NETSCAPE2.0 loop forever
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B)); out.write("NETSCAPE2.0".toByteArray())
        out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))
        started = true
    }

    /** Adds a frame of ARGB [pixels] shown for [delayCs] hundredths of a second. */
    fun addFrame(pixels: IntArray, delayCs: Int) {
        if (!started) header()
        // Graphic control extension
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x00)); writeShort(delayCs); out.write(0); out.write(0)
        // Image descriptor
        out.write(0x2C); writeShort(0); writeShort(0); writeShort(width); writeShort(height); out.write(0)
        val idx = ByteArray(pixels.size)
        for (i in pixels.indices) idx[i] = map(pixels[i]).toByte()
        lzw(idx)
    }

    fun finish() { if (!started) header(); out.write(0x3B); out.flush() }

    private fun map(argb: Int): Int {
        val key = ((argb shr 19) and 0x1F shl 10) or ((argb shr 11) and 0x1F shl 5) or ((argb shr 3) and 0x1F)
        val cached = nearest[key]
        if (cached >= 0) return cached
        val r = (argb shr 16) and 0xFF; val g = (argb shr 8) and 0xFF; val b = argb and 0xFF
        var best = 0; var bestD = Int.MAX_VALUE
        for (i in palette.indices) {
            val c = palette[i]
            val dr = r - ((c shr 16) and 0xFF); val dg = g - ((c shr 8) and 0xFF); val db = b - (c and 0xFF)
            val d = 2 * dr * dr + 4 * dg * dg + 3 * db * db
            if (d < bestD) { bestD = d; best = i }
        }
        nearest[key] = best
        return best
    }

    private fun lzw(data: ByteArray) {
        val minCode = 8
        out.write(minCode)
        val block = BlockWriter(out)
        val clear = 1 shl minCode; val eoi = clear + 1
        var codeSize = minCode + 1
        var next = eoi + 1
        val dict = HashMap<Int, Int>(8192)
        block.bits(clear, codeSize)
        if (data.isEmpty()) { block.bits(eoi, codeSize); block.close(); return }
        var prefix = data[0].toInt() and 0xFF
        for (i in 1 until data.size) {
            val k = data[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            val found = dict[key]
            if (found != null) { prefix = found; continue }
            block.bits(prefix, codeSize)
            if (next < 4096) {
                dict[key] = next++
                if (next > (1 shl codeSize) && codeSize < 12) codeSize++
            } else {
                block.bits(clear, codeSize)
                dict.clear(); codeSize = minCode + 1; next = eoi + 1
            }
            prefix = k
        }
        block.bits(prefix, codeSize)
        block.bits(eoi, codeSize)
        block.close()
    }

    private fun writeShort(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }

    /** Packs codes LSB-first into ≤255-byte sub-blocks. */
    private class BlockWriter(private val out: OutputStream) {
        private val buf = ByteArrayOutputStream()
        private var acc = 0; private var n = 0
        fun bits(code: Int, size: Int) {
            acc = acc or (code shl n); n += size
            while (n >= 8) { put(acc and 0xFF); acc = acc ushr 8; n -= 8 }
        }
        private fun put(b: Int) { buf.write(b); if (buf.size() == 255) flush() }
        private fun flush() { if (buf.size() > 0) { out.write(buf.size()); buf.writeTo(out); buf.reset() } }
        fun close() { if (n > 0) { put(acc and 0xFF); acc = 0; n = 0 }; flush(); out.write(0) }
    }

    companion object {
        /** A 256-colour palette from the most common colours of [frames] (15-bit buckets, averaged). */
        fun palette(frames: List<IntArray>): IntArray {
            val count = IntArray(32768); val rs = LongArray(32768); val gs = LongArray(32768); val bs = LongArray(32768)
            for (f in frames) for (p in f) {
                val key = ((p shr 19) and 0x1F shl 10) or ((p shr 11) and 0x1F shl 5) or ((p shr 3) and 0x1F)
                count[key]++; rs[key] += (p shr 16) and 0xFF; gs[key] += (p shr 8) and 0xFF; bs[key] += p and 0xFF
            }
            val top = (0 until 32768).filter { count[it] > 0 }.sortedByDescending { count[it] }.take(256)
            val pal = top.map { k ->
                val n = count[k]
                (((rs[k] / n).toInt() shl 16) or ((gs[k] / n).toInt() shl 8) or (bs[k] / n).toInt())
            }.toMutableList()
            while (pal.size < 2) pal += 0
            return pal.toIntArray()
        }
    }
}
