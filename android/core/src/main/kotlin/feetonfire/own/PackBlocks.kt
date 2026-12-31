package feetonfire.own

import feetonfire.chart.FormatException
import java.io.ByteArrayOutputStream

/** UnixFS file support for packs published before single-block roots.
 * Every block goes through the same local-first cache, including the root. */
internal class PackBlocks(private val pieces: Pieces, private val max: Int) {
    private val out = ByteArrayOutputStream()
    private var visits = 0
    private fun invalid(): Nothing = throw FormatException("The IPFS pack is incomplete or damaged.")
    fun read(root: String): ByteArray {
        visit(root,0)
        return out.toByteArray()
    }
    private fun append(data: ByteArray) {
        if (data.size > max-out.size()) invalid()
        out.write(data)
    }
    private fun visit(cid: String, depth: Int) {
        if (++visits > 16384 || depth > 32) invalid()
        val name = Car.name(cid) ?: invalid()
        val raw = cid.startsWith("bafkrei")
        val block = pieces.clear(cid,if (raw) max-out.size() else minOf(max,8 shl 20))
            ?: throw FormatException("A pack block is unavailable. Try reconnecting.")
        if (sha256(block).hex() != name) { pieces.drop(cid); invalid() }
        if (raw) { append(block); return }
        if (!cid.startsWith("bafybei") && !cid.startsWith("Qm")) invalid()
        val links = mutableListOf<String>()
        var file = false
        fields(block) { field,_,bytes ->
            when (field) {
                1 -> fields(bytes ?: invalid()) { k,n,b ->
                    if (k == 1) file = n == 2L || n == 0L
                    if (k == 2) append(b ?: invalid())
                }
                2 -> fields(bytes ?: invalid()) { k,_,link ->
                    if (k == 1) {
                        val ref = link ?: invalid()
                        if (ref.size !in listOf(34,36) || links.size >= 16384) invalid()
                        links += base32(if (ref.size == 34) byteArrayOf(1,112)+ref else ref)
                    }
                }
            }
        }
        if (!file) invalid()
        links.forEach { visit(it,depth+1) }
    }

    private fun fields(data: ByteArray, field: (Int,Long,ByteArray?) -> Unit) {
        var p = 0
        fun number(): Long {
            var value = 0L
            for (shift in 0..56 step 7) {
                if (p >= data.size) invalid()
                val x = data[p++].toInt()
                value = value or ((x.toLong() and 127) shl shift)
                if (x >= 0) return value
            }
            invalid()
        }
        while (p < data.size) {
            val tag = number().toInt()
            val n = number()
            when (tag and 7) {
                0 -> field(tag ushr 3,n,null)
                2 -> {
                    if (n !in 0..(data.size-p).toLong()) invalid()
                    field(tag ushr 3,n,data.copyOfRange(p,p+n.toInt()))
                    p += n.toInt()
                }
                else -> invalid()
            }
        }
    }

    internal fun base32(bytes: ByteArray) = buildString {
        val letters = "abcdefghijklmnopqrstuvwxyz234567"
        append('b')
        var v = 0; var bits = 0
        for (byte in bytes) {
            v = (v shl 8) or (byte.toInt() and 255)
            bits += 8
            while (bits >= 5) { bits -= 5; append(letters[(v ushr bits) and 31]) }
        }
        if (bits > 0) append(letters[(v shl (5-bits)) and 31])
    }
}
