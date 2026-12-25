package skimapper.job

/** The contents of a base map or font file aren't what its format allows. */
internal class DamagedException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Reads one message in the Protocol Buffers format, which base maps and font files use. The format is described at
 * https://protobuf.dev/programming-guides/encoding/.
 */
internal class ProtocolBuffer(private val bytes: ByteArray, private var position: Int = 0, private val end: Int = bytes.size) {
    val remaining get() = end - position

    fun number(): Long {
        var number = 0L
        for (shift in 0..63 step 7) {
            if (position == end) throw DamagedException("it ends too soon")
            val byte = bytes[position++].toInt()
            number = number or ((byte and 0x7f).toLong() shl shift)
            if (byte >= 0) return number
        }
        throw DamagedException("it has a number that is too long")
    }

    fun numbers(): List<Long> = buildList { while (remaining > 0) add(number()) }

    fun text(): String = try {
        bytes.decodeToString(position, end, throwOnInvalidSequence = true)
    } catch (error: CharacterCodingException) {
        throw DamagedException("it has a name that isn't text", error)
    }

    fun fields(): Sequence<Field> = sequence {
        while (remaining > 0) {
            val key = number()
            val field = key ushr 3
            when ((key and 7).toInt()) {
                0 -> yield(Field(field, number(), null))
                1 -> skip(8)
                2 -> {
                    val length = number()
                    val start = position
                    skip(length)
                    val finish = position
                    yield(Field(field, null) { ProtocolBuffer(bytes, start, finish) })
                }
                5 -> skip(4)
                else -> throw DamagedException("it has an unknown type of field")
            }
        }
    }

    private fun skip(length: Long) {
        if (length !in 0..remaining) throw DamagedException("it ends too soon")
        position += length.toInt()
    }

    /** A field that holds a number, or bytes such as text or another message. */
    class Field(val id: Long, private val number: Long?, private val content: (() -> ProtocolBuffer)?) {
        fun number(): Long = number ?: throw DamagedException("it has bytes where a number should be")
        fun content(): ProtocolBuffer = content?.invoke() ?: throw DamagedException("it has a number where bytes should be")
    }
}
