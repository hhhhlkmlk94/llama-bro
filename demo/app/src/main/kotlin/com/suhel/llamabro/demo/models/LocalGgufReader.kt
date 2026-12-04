package com.suhel.llamabro.demo.models

import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** Sampling defaults stored inside a local GGUF header (`general.sampling.*`). */
@Serializable
data class LocalSamplingDto(
    val temperature: Float? = null,
    val topP: Float? = null,
    val topK: Int? = null,
    val minP: Float? = null,
    val presencePenalty: Float? = null,
)

/** Metadata extracted from a local GGUF file header without reading tensor weights. */
data class LocalGgufInfo(
    val architecture: String?,
    val name: String?,
    val chatTemplate: String?,
    val parameters: Long?,
    val takesImages: Boolean,
    val takesAudio: Boolean,
    val sampling: LocalSamplingDto?,
)

/** Reads scalar metadata from a local GGUF v2/v3 file. */
object LocalGgufReader {
    private const val MAGIC = "GGUF"
    private const val MAGIC_BYTES = 4
    private const val VERSION_2 = 2L
    private const val VERSION_3 = 3L
    private const val MAX_METADATA_COUNT = 10_000_000L
    private const val HEADER_LIMIT_BYTES = 16L * 1024L * 1024L
    private const val ARCH_KEY = "general.architecture"
    private const val NAME_KEY = "general.name"
    private const val PARAM_KEY = "general.parameter_count"
    private const val CHAT_TEMPLATE_KEY = "tokenizer.chat_template"
    private const val VISION_KEY = "clip.has_vision_encoder"
    private const val AUDIO_KEY = "clip.has_audio_encoder"
    private const val SAMPLING_PREFIX = "general.sampling."
    private const val TEMP_KEY = "general.sampling.temperature"
    private const val TOP_P_KEY = "general.sampling.top_p"
    private const val TOP_K_KEY = "general.sampling.top_k"
    private const val MIN_P_KEY = "general.sampling.min_p"
    private const val PRESENCE_KEY = "general.sampling.presence_penalty"

    private const val TYPE_UINT8 = 0L
    private const val TYPE_INT8 = 1L
    private const val TYPE_UINT16 = 2L
    private const val TYPE_INT16 = 3L
    private const val TYPE_UINT32 = 4L
    private const val TYPE_INT32 = 5L
    private const val TYPE_FLOAT32 = 6L
    private const val TYPE_BOOL = 7L
    private const val TYPE_STRING = 8L
    private const val TYPE_ARRAY = 9L
    private const val TYPE_UINT64 = 10L
    private const val TYPE_INT64 = 11L
    private const val TYPE_FLOAT64 = 12L

    private const val SIZE_1 = 1
    private const val SIZE_2 = 2
    private const val SIZE_4 = 4
    private const val SIZE_8 = 8
    private const val BYTE_MASK = 0xff
    private const val SHORT_MASK = 0xffff
    private const val UINT32_MASK = 0xffffffffL

    private val WANTED_KEYS =
        setOf(
            ARCH_KEY,
            NAME_KEY,
            PARAM_KEY,
            CHAT_TEMPLATE_KEY,
            VISION_KEY,
            AUDIO_KEY,
        )

    /** Returns true when [prefix] starts with the 4-byte `GGUF` magic header. */
    fun hasMagic(prefix: ByteArray): Boolean =
        prefix.size >= MAGIC_BYTES && prefix.copyOfRange(0, MAGIC_BYTES).toString(Charsets.US_ASCII) == MAGIC

    /** Reads the header of [file] and returns its [LocalGgufInfo]. Throws [IllegalArgumentException] if invalid. */
    fun inspect(file: File): LocalGgufInfo {
        val values =
            RandomAccessFile(file, "r").use { raf ->
                val mapSize = minOf(raf.length(), HEADER_LIMIT_BYTES)
                val mapped = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, mapSize)
                readMetadata(mapped) { key -> key in WANTED_KEYS || key.startsWith(SAMPLING_PREFIX) }
            }
        val sampling =
            LocalSamplingDto(
                temperature = (values[TEMP_KEY] as? Number)?.toFloat(),
                topP = (values[TOP_P_KEY] as? Number)?.toFloat(),
                topK = (values[TOP_K_KEY] as? Number)?.toInt(),
                minP = (values[MIN_P_KEY] as? Number)?.toFloat(),
                presencePenalty = (values[PRESENCE_KEY] as? Number)?.toFloat(),
            ).takeIf {
                it.temperature != null ||
                    it.topP != null ||
                    it.topK != null ||
                    it.minP != null ||
                    it.presencePenalty != null
            }
        return LocalGgufInfo(
            architecture = values[ARCH_KEY] as? String,
            name = values[NAME_KEY] as? String,
            chatTemplate = values[CHAT_TEMPLATE_KEY] as? String,
            parameters = (values[PARAM_KEY] as? Number)?.toLong(),
            takesImages = values[VISION_KEY] == true,
            takesAudio = values[AUDIO_KEY] == true,
            sampling = sampling,
        )
    }

    /** Reads the first [MAGIC_BYTES] from [input] without closing it. */
    fun readMagicPrefix(input: InputStream): ByteArray {
        val buf = ByteArray(MAGIC_BYTES)
        var total = 0
        while (total < MAGIC_BYTES) {
            val read = input.read(buf, total, MAGIC_BYTES - total)
            if (read <= 0) break
            total += read
        }
        return if (total == MAGIC_BYTES) buf else buf.copyOf(total)
    }

    private fun readMetadata(bytes: ByteBuffer, wanted: (String) -> Boolean): Map<String, Any> =
        try {
            val reader = Reader(bytes.slice())
            require(reader.ascii(MAGIC_BYTES) == MAGIC) { "invalid GGUF magic" }
            val version = reader.u32()
            require(version == VERSION_2 || version == VERSION_3) { "unsupported GGUF version $version" }
            reader.u64()
            val metadataCount = reader.u64()
            require(metadataCount <= MAX_METADATA_COUNT) { "invalid GGUF counts" }
            val found = LinkedHashMap<String, Any>()
            repeat(metadataCount.toInt()) {
                val key = reader.string()
                val type = reader.u32()
                if (type != TYPE_ARRAY && wanted(key)) {
                    found[key] = reader.scalar(type)
                } else {
                    reader.skipValue(type)
                }
            }
            found
        } catch (_: NeedMore) {
            throw IllegalArgumentException("GGUF metadata ends early")
        }

    private class NeedMore : RuntimeException()

    private class Reader(source: ByteBuffer) {
        private val buffer = source.order(ByteOrder.LITTLE_ENDIAN)

        fun skip(count: Long) {
            require(count in 0..Int.MAX_VALUE) { "invalid GGUF length" }
            if (count > buffer.remaining()) throw NeedMore()
            buffer.position(buffer.position() + count.toInt())
        }

        fun ascii(count: Int): String {
            if (count > buffer.remaining()) throw NeedMore()
            val data = ByteArray(count)
            buffer.get(data)
            return data.toString(Charsets.US_ASCII)
        }

        fun utf8(count: Int): String {
            if (count > buffer.remaining()) throw NeedMore()
            val data = ByteArray(count)
            buffer.get(data)
            return data.toString(Charsets.UTF_8)
        }

        fun u32(): Long {
            need(SIZE_4)
            return buffer.int.toLong() and UINT32_MASK
        }

        fun u64(): Long {
            need(SIZE_8)
            return buffer.long.also { require(it >= 0) { "invalid GGUF length" } }
        }

        fun string(): String {
            val size = u64()
            require(size <= Int.MAX_VALUE) { "invalid GGUF string length" }
            return utf8(size.toInt())
        }

        fun scalar(type: Long): Any =
            when (type) {
                TYPE_UINT8 -> need(SIZE_1).let { (buffer.get().toInt() and BYTE_MASK).toLong() }
                TYPE_INT8 -> need(SIZE_1).let { buffer.get().toLong() }
                TYPE_UINT16 -> need(SIZE_2).let { (buffer.short.toInt() and SHORT_MASK).toLong() }
                TYPE_INT16 -> need(SIZE_2).let { buffer.short.toLong() }
                TYPE_UINT32 -> u32()
                TYPE_INT32 -> need(SIZE_4).let { buffer.int.toLong() }
                TYPE_FLOAT32 -> need(SIZE_4).let { buffer.float.toDouble() }
                TYPE_BOOL -> need(SIZE_1).let { buffer.get() != 0.toByte() }
                TYPE_STRING -> string()
                TYPE_UINT64 -> u64()
                TYPE_INT64 -> need(SIZE_8).let { buffer.long }
                TYPE_FLOAT64 -> need(SIZE_8).let { buffer.double }
                else -> throw IllegalArgumentException("unknown GGUF value type $type")
            }

        fun skipValue(type: Long) {
            when (type) {
                TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> skip(SIZE_1.toLong())
                TYPE_UINT16, TYPE_INT16 -> skip(SIZE_2.toLong())
                TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> skip(SIZE_4.toLong())
                TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> skip(SIZE_8.toLong())
                TYPE_STRING -> skip(u64())
                TYPE_ARRAY -> skipArray()
                else -> throw IllegalArgumentException("unknown GGUF value type $type")
            }
        }

        private fun skipArray() {
            val elemType = u32()
            val count = u64()
            val fixedSize = fixedElementSize(elemType)
            if (fixedSize > 0) {
                require(count <= Long.MAX_VALUE / fixedSize) { "GGUF array too large" }
                skip(count * fixedSize)
            } else {
                repeat(count.toInt()) { skipValue(elemType) }
            }
        }

        private fun fixedElementSize(type: Long): Long =
            when (type) {
                TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> SIZE_1.toLong()
                TYPE_UINT16, TYPE_INT16 -> SIZE_2.toLong()
                TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> SIZE_4.toLong()
                TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> SIZE_8.toLong()
                else -> 0L
            }

        private fun need(count: Int) {
            if (buffer.remaining() < count) throw NeedMore()
        }
    }
}
