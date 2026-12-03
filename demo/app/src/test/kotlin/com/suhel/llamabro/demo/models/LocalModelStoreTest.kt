package com.suhel.llamabro.demo.models

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.ModelSource
import com.suhel.llamabro.demo.data.settings.Knob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Tests for [LocalGgufReader] and [LocalModelStore]. */
@RunWith(AndroidJUnit4::class)
class LocalModelStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private class FakeSource : LocalImportSource {
        val entries = mutableMapOf<Uri, Pair<String, ByteArray>>()
        var freeBytes = 10_000_000_000L

        fun put(uri: Uri, name: String, bytes: ByteArray) {
            entries[uri] = name to bytes
        }

        override fun displayNameAndSize(uri: Uri): Pair<String, Long?> {
            val (name, bytes) = entries.getValue(uri)
            return name to bytes.size.toLong()
        }

        override fun openInputStream(uri: Uri): InputStream? = entries[uri]?.second?.let(::ByteArrayInputStream)

        override fun availableBytes(dir: File): Long = freeBytes
    }

    @Test fun inspectReadsGgufHeaderFieldsAndSampling() {
        val file = folder.newFile("qwen.gguf")
        file.writeBytes(
            buildGguf(
                mapOf(
                    "general.architecture" to "qwen2",
                    "general.name" to "Qwen3.5-4B",
                    "tokenizer.chat_template" to "{% for m in messages %}{{ m.content }}{% endfor %}",
                    "general.parameter_count" to 4_000_000_000L,
                    "general.sampling.temperature" to 0.7f,
                    "general.sampling.top_k" to 20,
                ),
            ),
        )
        val info = LocalGgufReader.inspect(file)
        assertEquals("qwen2", info.architecture)
        assertEquals("Qwen3.5-4B", info.name)
        assertNotNull(info.chatTemplate)
        assertEquals(4_000_000_000L, info.parameters)
        assertFalse(info.takesImages)
        assertEquals(0.7f, info.sampling?.temperature)
        assertEquals(20, info.sampling?.topK)
    }

    @Test fun importRejectsNonGgufAndClipProjFiles() =
        runBlocking {
            val source = FakeSource()
            val badUri = Uri.parse("content://files/bad.bin")
            source.put(badUri, "bad.bin", "NOTGGUF1234".toByteArray())
            val clipUri = Uri.parse("content://files/mmproj.gguf")
            source.put(
                clipUri,
                "mmproj.gguf",
                buildGguf(mapOf("general.architecture" to "clip", "clip.has_vision_encoder" to true)),
            )

            val store = LocalModelStore(folder.newFolder("local"), source)

            val badError = runCatching { store.importModel(badUri) }.exceptionOrNull()
            assertTrue(badError is LocalImportException)

            val clipError = runCatching { store.importModel(clipUri) }.exceptionOrNull()
            assertTrue(clipError is LocalImportException)
            assertTrue(store.models.value.isEmpty())
        }

    @Test fun importModelAttachAndRemoveMmprojAndDeletePersistProperly() =
        runBlocking {
            val source = FakeSource()
            val modelUri = Uri.parse("content://files/qwen3.gguf")
            source.put(
                modelUri,
                "Qwen3.5-4B-Q4_K_M.gguf",
                buildGguf(
                    mapOf(
                        "general.architecture" to "qwen2",
                        "general.name" to "Qwen3.5 4B",
                        "tokenizer.chat_template" to "{% if thinking %}<think>{% endif %}",
                        "general.sampling.temperature" to 0.6f,
                    ),
                ),
            )
            val mmprojUri = Uri.parse("content://files/mmproj.gguf")
            source.put(
                mmprojUri,
                "mmproj-F16.gguf",
                buildGguf(mapOf("general.architecture" to "clip", "clip.has_vision_encoder" to true)),
            )

            val root = folder.newFolder("store")
            val store = LocalModelStore(root, source, clock = { 1234L })
            val meta = store.importModel(modelUri)
            val key = meta.hfModel()
            assertEquals("Qwen3.5 4B", Names.of(key))
            assertTrue(meta.thinks)
            assertFalse(meta.takesImages)
            assertEquals(ModelSource.file(File(root, "${meta.id}/model.gguf").absolutePath), store.source(key))
            assertEquals(0.6f, store.cardSampling(key)?.answering?.get(Knob.Temperature))

            val updated = store.importMmproj(key, mmprojUri)
            assertEquals("mmproj-F16.gguf", updated.mmprojFileName)
            assertTrue(updated.takesImages)
            assertEquals(true, store.senses(key)?.sees)

            // Reload from disk in a fresh LocalModelStore instance
            val reloaded = LocalModelStore(root, source)
            assertEquals(1, reloaded.models.value.size)
            assertEquals("mmproj-F16.gguf", reloaded.metaOf(key)?.mmprojFileName)

            val stripped = checkNotNull(reloaded.removeMmproj(key))
            assertNull(stripped.mmprojFileName)
            assertFalse(stripped.takesImages)

            assertTrue(reloaded.delete(key))
            assertTrue(reloaded.models.value.isEmpty())
        }

    @Test fun importEmbedderStoresUnderDedicatedKey() =
        runBlocking {
            val source = FakeSource()
            val embedUri = Uri.parse("content://files/bge.gguf")
            source.put(
                embedUri,
                "bge-small.gguf",
                buildGguf(mapOf("general.architecture" to "bert", "general.name" to "BGE Small")),
            )
            val store = LocalModelStore(folder.newFolder("embed"), source)
            val meta = store.importModel(embedUri, asEmbedder = true)
            assertEquals(LocalModelStore.EMBEDDER_KEY, meta.hfModel())
            assertTrue(meta.isEmbedder)
            assertEquals(meta, store.embedder.value)
        }

    private companion object {
        const val GGUF_VERSION_3 = 3
        const val TYPE_UINT32 = 4
        const val TYPE_FLOAT32 = 6
        const val TYPE_BOOL = 7
        const val TYPE_STRING = 8
        const val TYPE_UINT64 = 10

        fun buildGguf(entries: Map<String, Any>): ByteArray {
            val out = ByteArrayOutputStream()
            out.write("GGUF".toByteArray(Charsets.US_ASCII))
            out.write(intLe(GGUF_VERSION_3))
            out.write(longLe(0L))
            out.write(longLe(entries.size.toLong()))
            for ((k, v) in entries) {
                writeString(out, k)
                when (v) {
                    is String -> {
                        out.write(intLe(TYPE_STRING))
                        writeString(out, v)
                    }

                    is Int -> {
                        out.write(intLe(TYPE_UINT32))
                        out.write(intLe(v))
                    }

                    is Long -> {
                        out.write(intLe(TYPE_UINT64))
                        out.write(longLe(v))
                    }

                    is Float -> {
                        out.write(intLe(TYPE_FLOAT32))
                        out.write(floatLe(v))
                    }

                    is Boolean -> {
                        out.write(intLe(TYPE_BOOL))
                        out.write(if (v) 1 else 0)
                    }
                }
            }
            return out.toByteArray()
        }

        fun writeString(out: ByteArrayOutputStream, s: String) {
            val bytes = s.toByteArray(Charsets.UTF_8)
            out.write(longLe(bytes.size.toLong()))
            out.write(bytes)
        }

        fun intLe(v: Int): ByteArray =
            ByteBuffer
                .allocate(4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(v)
                .array()

        fun longLe(v: Long): ByteArray =
            ByteBuffer
                .allocate(8)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putLong(v)
                .array()

        fun floatLe(v: Float): ByteArray =
            ByteBuffer
                .allocate(4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putFloat(v)
                .array()
    }
}
