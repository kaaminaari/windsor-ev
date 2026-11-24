package com.anandu.windsor.mg

/**
 * A small ASN.1 unaligned-PER (UPER) codec, just enough for MG's TAP schemas:
 * no extension markers, no DEFAULT values, every size bound under 64K.
 *
 * Values are plain Kotlin: SEQUENCE -> Map<String, Any?>, INTEGER -> Long,
 * BOOLEAN -> Boolean, ENUMERATED and strings -> String, OCTET STRING -> ByteArray,
 * SEQUENCE OF -> List<Any?>. An absent OPTIONAL field is simply missing from the map.
 */
sealed interface AsnType

data object AsnBool : AsnType
data class AsnInt(val lb: Long, val ub: Long) : AsnType
data class AsnEnum(val names: List<String>) : AsnType
data class AsnIa5(val min: Int, val max: Int) : AsnType
data class AsnNumeric(val min: Int, val max: Int) : AsnType
data class AsnOctets(val min: Int, val max: Int) : AsnType
data class AsnSeqOf(val min: Int, val max: Int, val element: AsnType) : AsnType
data class AsnField(val name: String, val type: AsnType, val optional: Boolean = false)
class AsnSeq(vararg fields: AsnField) : AsnType {
    val fields: List<AsnField> = fields.toList()
}

class AsnException(message: String) : Exception(message)

/** Bits needed to encode a value in 0..span (0 when the span is a single value). */
internal fun bitsFor(span: Long): Int = if (span <= 0) 0 else 64 - java.lang.Long.numberOfLeadingZeros(span)

private const val NUMERIC_ALPHABET = " 0123456789"

class BitWriter {
    private val bits = ArrayList<Boolean>()

    val bitCount: Int get() = bits.size

    fun write(value: Long, count: Int) {
        if (count == 0) return
        if (value < 0 || (count < 63 && value >= (1L shl count))) throw AsnException("bit value out of range")
        for (shift in count - 1 downTo 0) bits.add((value shr shift) and 1L == 1L)
    }

    fun toByteArray(): ByteArray {
        val out = ByteArray((bits.size + 7) / 8)
        bits.forEachIndexed { i, bit -> if (bit) out[i / 8] = (out[i / 8].toInt() or (0x80 ushr (i % 8))).toByte() }
        return out
    }
}

class BitReader(private val data: ByteArray, var offset: Int = 0) {
    fun read(count: Int): Long {
        if (count < 0 || offset + count > data.size * 8) throw AsnException("truncated packed bit field")
        var value = 0L
        repeat(count) {
            val bit = (data[offset / 8].toInt() shr (7 - offset % 8)) and 1
            value = (value shl 1) or bit.toLong()
            offset++
        }
        return value
    }

    /** MG's hand-packed strings: a length offset from [min], then 7-bit characters. */
    fun readString(min: Int, max: Int): String {
        val length = min + read(bitsFor((max - min).toLong())).toInt()
        return buildString { repeat(length) { append(read(7).toInt().toChar()) } }
    }
}

object Uper {
    fun encode(type: AsnType, value: Any?): ByteArray {
        val writer = BitWriter()
        write(writer, type, value)
        return writer.toByteArray()
    }

    @Suppress("UNCHECKED_CAST")
    fun decode(type: AsnType, data: ByteArray): Map<String, Any?> =
        read(BitReader(data), type) as Map<String, Any?>

    private fun writeLength(w: BitWriter, length: Int, min: Int, max: Int) {
        if (length < min || length > max) throw AsnException("size $length outside $min..$max")
        w.write((length - min).toLong(), bitsFor((max - min).toLong()))
    }

    private fun readLength(r: BitReader, min: Int, max: Int): Int {
        val length = min + r.read(bitsFor((max - min).toLong())).toInt()
        if (length > max) throw AsnException("size $length above $max")
        return length
    }

    @Suppress("UNCHECKED_CAST")
    private fun write(w: BitWriter, type: AsnType, value: Any?) {
        when (type) {
            AsnBool -> w.write(if (value as Boolean) 1 else 0, 1)
            is AsnInt -> {
                val v = (value as Number).toLong()
                if (v < type.lb || v > type.ub) throw AsnException("integer $v outside ${type.lb}..${type.ub}")
                w.write(v - type.lb, bitsFor(type.ub - type.lb))
            }
            is AsnEnum -> {
                val index = type.names.indexOf(value as String)
                if (index < 0) throw AsnException("unknown enum value $value")
                w.write(index.toLong(), bitsFor((type.names.size - 1).toLong()))
            }
            is AsnIa5 -> {
                val s = value as String
                if (type.min != type.max) writeLength(w, s.length, type.min, type.max)
                else if (s.length != type.min) throw AsnException("string must be ${type.min} chars")
                s.forEach { w.write(it.code.toLong(), 7) }
            }
            is AsnNumeric -> {
                val s = value as String
                if (type.min != type.max) writeLength(w, s.length, type.min, type.max)
                else if (s.length != type.min) throw AsnException("string must be ${type.min} chars")
                s.forEach {
                    val index = NUMERIC_ALPHABET.indexOf(it)
                    if (index < 0) throw AsnException("not a numeric character: $it")
                    w.write(index.toLong(), 4)
                }
            }
            is AsnOctets -> {
                val bytes = value as ByteArray
                if (type.min != type.max) writeLength(w, bytes.size, type.min, type.max)
                else if (bytes.size != type.min) throw AsnException("octets must be ${type.min} bytes")
                bytes.forEach { w.write((it.toInt() and 0xFF).toLong(), 8) }
            }
            is AsnSeqOf -> {
                val items = value as List<Any?>
                writeLength(w, items.size, type.min, type.max)
                items.forEach { write(w, type.element, it) }
            }
            is AsnSeq -> {
                val map = value as Map<String, Any?>
                type.fields.filter { it.optional }.forEach { w.write(if (map[it.name] != null) 1 else 0, 1) }
                type.fields.forEach { field ->
                    val v = map[field.name]
                    if (v == null) {
                        if (!field.optional) throw AsnException("missing mandatory field ${field.name}")
                    } else {
                        write(w, field.type, v)
                    }
                }
            }
        }
    }

    private fun read(r: BitReader, type: AsnType): Any? = when (type) {
        AsnBool -> r.read(1) == 1L
        is AsnInt -> {
            val v = type.lb + r.read(bitsFor(type.ub - type.lb))
            if (v > type.ub) throw AsnException("integer $v above ${type.ub}")
            v
        }
        is AsnEnum -> {
            val index = r.read(bitsFor((type.names.size - 1).toLong())).toInt()
            type.names.getOrNull(index) ?: throw AsnException("enum index $index out of range")
        }
        is AsnIa5 -> {
            val length = if (type.min != type.max) readLength(r, type.min, type.max) else type.min
            buildString { repeat(length) { append(r.read(7).toInt().toChar()) } }
        }
        is AsnNumeric -> {
            val length = if (type.min != type.max) readLength(r, type.min, type.max) else type.min
            buildString {
                repeat(length) {
                    val index = r.read(4).toInt()
                    append(NUMERIC_ALPHABET.getOrNull(index) ?: throw AsnException("bad numeric index $index"))
                }
            }
        }
        is AsnOctets -> {
            val length = if (type.min != type.max) readLength(r, type.min, type.max) else type.min
            ByteArray(length) { r.read(8).toByte() }
        }
        is AsnSeqOf -> {
            val length = readLength(r, type.min, type.max)
            List(length) { read(r, type.element) }
        }
        is AsnSeq -> {
            val optionals = type.fields.filter { it.optional }
            val present = optionals.associate { it.name to (r.read(1) == 1L) }
            val map = LinkedHashMap<String, Any?>()
            type.fields.forEach { field ->
                if (!field.optional || present[field.name] == true) map[field.name] = read(r, field.type)
            }
            map
        }
    }
}
