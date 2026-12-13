package com.vchess.app

/** A tiny GIF decoder for tests (global palette, non-interlaced frames), independent of the encoder. */
object GifTestDecoder {
    class Frame(val width: Int, val height: Int, val rgb: IntArray, val delayCs: Int) { fun at(x: Int, y: Int) = rgb[y * width + x] }

    fun decode(b: ByteArray): List<Frame> {
        var p = 0
        fun u8() = b[p++].toInt() and 0xFF
        fun u16() = u8() or (u8() shl 8)
        require(String(b, 0, 6) == "GIF89a"); p = 6
        val w = u16(); val h = u16(); val flags = u8(); u8(); u8()
        val gct = IntArray(if (flags and 0x80 != 0) 1 shl ((flags and 7) + 1) else 0) { (u8() shl 16) or (u8() shl 8) or u8() }
        val frames = mutableListOf<Frame>()
        var delay = 0
        while (true) {
            when (u8()) {
                0x3B -> return frames
                0x21 -> {
                    val label = u8()
                    if (label == 0xF9) { u8(); u8(); delay = u16(); u8(); u8() }
                    else { var n = u8(); while (n != 0) { p += n; n = u8() } }
                }
                0x2C -> {
                    u16(); u16(); val fw = u16(); val fh = u16(); val f = u8(); require(f and 0x80 == 0)
                    val min = u8()
                    val data = java.io.ByteArrayOutputStream()
                    var n = u8(); while (n != 0) { data.write(b, p, n); p += n; n = u8() }
                    val idx = lzw(data.toByteArray(), min, fw * fh)
                    frames += Frame(fw, fh, IntArray(fw * fh) { gct[idx[it]] }, delay)
                    require(fw == w && fh == h)
                }
                else -> error("bad block at ${p - 1}")
            }
        }
    }

    private fun lzw(d: ByteArray, min: Int, count: Int): IntArray {
        val out = IntArray(count); var o = 0
        val clear = 1 shl min; val eoi = clear + 1
        val prefix = IntArray(4096); val suffix = IntArray(4096); val len = IntArray(4096)
        for (i in 0 until clear) { suffix[i] = i; len[i] = 1; prefix[i] = -1 }
        var size = min + 1; var next = eoi + 1; var old = -1
        var bitPos = 0
        fun read(): Int {
            var v = 0
            for (k in 0 until size) { val byte = d[(bitPos + k) / 8].toInt() and 0xFF; if (byte shr ((bitPos + k) % 8) and 1 == 1) v = v or (1 shl k) }
            bitPos += size; return v
        }
        fun emit(code: Int): Int {
            val l = len[code]; var c = code
            for (k in l - 1 downTo 0) { if (o + k < count) out[o + k] = suffix[c]; c = prefix[c] }
            o += l
            var first = code; while (prefix[first] >= 0) first = prefix[first]
            return suffix[first]
        }
        while (bitPos + size <= d.size * 8) {
            val code = read()
            if (code == clear) { size = min + 1; next = eoi + 1; old = -1; continue }
            if (code == eoi) break
            if (old == -1) { emit(code); old = code; continue }
            if (code < next) {
                val first = emit(code)
                if (next < 4096) { prefix[next] = old; suffix[next] = first; len[next] = len[old] + 1; next++ }
            } else {
                var f = old; while (prefix[f] >= 0) f = prefix[f]
                if (next < 4096) { prefix[next] = old; suffix[next] = suffix[f]; len[next] = len[old] + 1; next++ }
                emit(code)
            }
            old = code
            if (next == (1 shl size) && size < 12) size++
        }
        require(o >= count) { "decoded $o of $count pixels" }
        return out
    }
}
