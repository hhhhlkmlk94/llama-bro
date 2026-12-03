package com.suhel.llamabro.demo.models

import android.net.Uri
import com.suhel.llamabro.ModelSource
import com.suhel.llamabro.demo.chat.Thinking
import com.suhel.llamabro.demo.data.ModelSenses
import com.suhel.llamabro.demo.data.settings.CardSampling
import com.suhel.llamabro.demo.data.settings.Knob
import com.suhel.llamabro.demo.data.settings.Knobs
import com.suhel.llamabro.hub.CachedModel
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * Manages user-imported local `.gguf` models and optional multimodal projector (`mmproj`) files under [rootDir].
 * Every operation runs safely off the main thread and updates [models] / [embedder] reactively.
 */
@Suppress("TooManyFunctions")
class LocalModelStore(
    private val rootDir: File,
    private val importSource: LocalImportSource,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()
    private val _models = MutableStateFlow<List<LocalModelMeta>>(emptyList())
    private val _embedder = MutableStateFlow<LocalModelMeta?>(null)
    private val progressInput = MutableStateFlow<ImportProgress?>(null)

    val models: StateFlow<List<LocalModelMeta>> = _models.asStateFlow()
    val embedder: StateFlow<LocalModelMeta?> = _embedder.asStateFlow()
    val importProgress: StateFlow<ImportProgress?> = progressInput.asStateFlow()

    init {
        refreshSync()
    }

    /** Imports a primary `.gguf` file from [uri] into local storage. */
    suspend fun importModel(uri: Uri, asEmbedder: Boolean = false): LocalModelMeta =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val (fileName, declaredSize) = importSource.displayNameAndSize(uri)
                val tempFile = prepareStagingFile(declaredSize)
                try {
                    val copied = copyGgufStream(uri, fileName, declaredSize, tempFile)
                    val info = inspectGguf(tempFile, fileName)
                    if (info.architecture.equals(CLIP_ARCH, ignoreCase = true)) {
                        val hint =
                            if (asEmbedder) {
                                "所选文件是多模态投影文件（mmproj），不能用作嵌入模型。"
                            } else {
                                "所选文件是多模态投影文件（mmproj），请先导入主模型，再在模型详情页中关联它。"
                            }
                        throw LocalImportException(hint)
                    }
                    val meta = commitModel(tempFile, fileName, copied, info, asEmbedder)
                    refreshSync()
                    meta
                } finally {
                    progressInput.value = null
                    tempFile.delete()
                }
            }
        }

    /** Attaches or replaces the multimodal projector (`mmproj`) GGUF file for [key]. */
    suspend fun importMmproj(key: HfModel, uri: Uri): LocalModelMeta =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val existing = metaOf(key) ?: throw LocalImportException("未找到该本地模型。")
                val (fileName, declaredSize) = importSource.displayNameAndSize(uri)
                val tempFile = prepareStagingFile(declaredSize)
                try {
                    val copied = copyGgufStream(uri, fileName, declaredSize, tempFile)
                    val info = inspectGguf(tempFile, fileName)
                    val looksLikeClip =
                        info.architecture.equals(CLIP_ARCH, ignoreCase = true) ||
                            info.takesImages ||
                            info.takesAudio ||
                            fileName.contains("mmproj", ignoreCase = true)
                    if (!looksLikeClip) {
                        throw LocalImportException("所选文件不是有效的视觉/音频投影文件（mmproj）。")
                    }
                    val modelDir = File(rootDir, existing.id)
                    moveReplacing(tempFile, File(modelDir, MMPROJ_FILE))
                    val updated =
                        existing.copy(
                            mmprojFileName = fileName,
                            mmprojBytes = copied,
                            takesImages = info.takesImages,
                            takesAudio = info.takesAudio,
                        )
                    writeMeta(modelDir, updated)
                    refreshSync()
                    updated
                } finally {
                    progressInput.value = null
                    tempFile.delete()
                }
            }
        }

    /** Removes the multimodal projector (`mmproj`) attached to [key], if any. */
    suspend fun removeMmproj(key: HfModel): LocalModelMeta? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val existing = metaOf(key) ?: return@withLock null
                val modelDir = File(rootDir, existing.id)
                File(modelDir, MMPROJ_FILE).delete()
                val updated =
                    existing.copy(
                        mmprojFileName = null,
                        mmprojBytes = 0L,
                        takesImages = false,
                        takesAudio = false,
                    )
                writeMeta(modelDir, updated)
                refreshSync()
                updated
            }
        }

    /** Deletes the local model identified by [key] from disk. */
    suspend fun delete(key: HfModel): Boolean =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val existing = metaOf(key) ?: return@withLock false
                val removed = File(rootDir, existing.id).deleteRecursively()
                refreshSync()
                removed
            }
        }

    /** Returns the [ModelSource] for [key], or null if [key] is not an imported local model. */
    fun source(key: HfModel): ModelSource? {
        val meta = metaOf(key) ?: return null
        val dir = File(rootDir, meta.id)
        val modelFile = File(dir, MODEL_FILE).takeIf { it.isFile } ?: return null
        val mmprojFile = File(dir, MMPROJ_FILE).takeIf { it.isFile && meta.mmprojBytes > 0 }
        return ModelSource.file(modelFile.absolutePath) { mmproj = mmprojFile?.absolutePath }
    }

    /** Lists all imported models (including the local embedder if present) as [CachedModel] entries. */
    fun cachedModels(): List<CachedModel> =
        (_models.value + listOfNotNull(_embedder.value)).map { meta ->
            CachedModel(meta.hfModel(), meta.sizeBytes)
        }

    /** Returns GGUF header senses for [key], or null if [key] is not a local model. */
    fun senses(key: HfModel): ModelSenses? {
        val meta = metaOf(key) ?: return null
        return ModelSenses(
            thinks = meta.thinks,
            sees = meta.takesImages,
            hears = meta.takesAudio,
            chats = !meta.isEmbedder && meta.hasChatTemplate,
        )
    }

    /** Returns sampling defaults from [key]'s GGUF header, if any were stored. */
    fun cardSampling(key: HfModel): CardSampling? {
        val s = metaOf(key)?.sampling ?: return null
        val knobs =
            Knobs.None
                .with(Knob.Temperature, s.temperature)
                .with(Knob.TopP, s.topP)
                .with(Knob.TopK, s.topK?.toFloat())
                .with(Knob.MinP, s.minP)
                .with(Knob.PresencePenalty, s.presencePenalty)
        return if (knobs.isEmpty) null else CardSampling(knobs)
    }

    /** Finds the stored metadata for [key], matching case-insensitively on canonical key string. */
    fun metaOf(key: HfModel): LocalModelMeta? {
        val target = key.toString()
        return _models.value.firstOrNull { it.key.equals(target, ignoreCase = true) }
            ?: _embedder.value?.takeIf { it.key.equals(target, ignoreCase = true) }
    }

    private fun prepareStagingFile(declaredSize: Long?): File {
        rootDir.mkdirs()
        if (declaredSize != null && declaredSize > importSource.availableBytes(rootDir)) {
            throw LocalImportException("手机剩余存储空间不足，无法导入该模型。")
        }
        val stagingDir = File(rootDir, STAGING_DIR).apply { mkdirs() }
        return File(stagingDir, "import-${clock()}.gguf.tmp")
    }

    private fun copyGgufStream(uri: Uri, fileName: String, declaredSize: Long?, target: File): Long {
        val input =
            importSource.openInputStream(uri)
                ?: throw LocalImportException("无法读取所选文件「$fileName」。")
        return input.use { stream ->
            val prefix = LocalGgufReader.readMagicPrefix(stream)
            if (!LocalGgufReader.hasMagic(prefix)) {
                throw LocalImportException("「$fileName」不是有效的 GGUF 模型文件。")
            }
            val copied = writeStreamToFile(stream, prefix, fileName, declaredSize, target)
            progressInput.value = ImportProgress(fileName, copied, declaredSize ?: copied)
            copied
        }
    }

    private fun writeStreamToFile(
        stream: InputStream,
        prefix: ByteArray,
        fileName: String,
        declaredSize: Long?,
        target: File,
    ): Long {
        var copied = prefix.size.toLong()
        progressInput.value = ImportProgress(fileName, copied, declaredSize)
        try {
            target.outputStream().use { out ->
                out.write(prefix)
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                var lastReport = 0L
                var read = stream.read(buffer)
                while (read >= 0) {
                    out.write(buffer, 0, read)
                    copied += read
                    if (copied - lastReport >= PROGRESS_STEP_BYTES) {
                        lastReport = copied
                        progressInput.value = ImportProgress(fileName, copied, declaredSize)
                    }
                    read = stream.read(buffer)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw LocalImportException("导入「$fileName」时写入失败：${e.message ?: "请检查剩余空间"}", e)
        }
        return copied
    }

    private fun inspectGguf(file: File, fileName: String): LocalGgufInfo =
        try {
            LocalGgufReader.inspect(file)
        } catch (e: IllegalArgumentException) {
            throw LocalImportException("「$fileName」的 GGUF 文件头损坏或不受支持：${e.message.orEmpty()}", e)
        } catch (e: IOException) {
            throw LocalImportException("无法解析「$fileName」：${e.message.orEmpty()}", e)
        }

    private fun commitModel(
        tempFile: File,
        fileName: String,
        sizeBytes: Long,
        info: LocalGgufInfo,
        asEmbedder: Boolean,
    ): LocalModelMeta {
        val id = if (asEmbedder) EMBEDDER_DIR else allocateModelId(fileName)
        val modelDir = File(rootDir, id).apply { mkdirs() }
        moveReplacing(tempFile, File(modelDir, MODEL_FILE))
        val displayName = displayNameOf(fileName, info.name)
        val key = if (asEmbedder) EMBEDDER_KEY else uniqueKeyFor(fileName, info)
        val meta =
            LocalModelMeta(
                id = id,
                key = key.toString(),
                name = displayName,
                fileName = fileName,
                sizeBytes = sizeBytes,
                architecture = info.architecture,
                hasChatTemplate = info.chatTemplate != null,
                takesImages = info.takesImages,
                takesAudio = info.takesAudio,
                thinks = Thinking.canThink(info.chatTemplate, emptyMap(), null),
                parameters = info.parameters ?: Guess.namedParameters(displayName),
                sampling = info.sampling,
                isEmbedder = asEmbedder,
                importedAt = clock(),
            )
        writeMeta(modelDir, meta)
        return meta
    }

    private fun uniqueKeyFor(fileName: String, info: LocalGgufInfo): HfModel {
        val stem = stripExtension(fileName)
        val tag = QUANT_REGEX.find(stem)?.value?.uppercase() ?: DEFAULT_TAG
        val rawBase = stem.replace(QUANT_REGEX, "").trim('-', '_', '.', ' ')
        val slugSource = rawBase.ifBlank { info.name.orEmpty() }
        val baseSlug = sanitizeSlug(slugSource, fileName)
        val existing = _models.value.map { it.key.lowercase() }.toSet()
        var candidate = HfModel.parse("$LOCAL_OWNER/$baseSlug:$tag")
        var suffix = 2
        while (candidate.toString().lowercase() in existing) {
            candidate = HfModel.parse("$LOCAL_OWNER/${baseSlug}_$suffix:$tag")
            suffix++
        }
        return candidate
    }

    private fun allocateModelId(fileName: String): String {
        val base = sanitizeSlug(stripExtension(fileName), fileName)
        var candidate = base
        var index = 2
        while (File(rootDir, candidate).exists()) {
            candidate = "${base}_$index"
            index++
        }
        return candidate
    }

    private fun refreshSync() {
        val loaded =
            rootDir
                .listFiles()
                .orEmpty()
                .filter { it.isDirectory && it.name != STAGING_DIR }
                .mapNotNull(::readMeta)
        val chatModels = loaded.filter { !it.isEmbedder }.sortedByDescending { it.importedAt }
        val embedderModel = loaded.firstOrNull { it.isEmbedder }
        _models.value = chatModels
        _embedder.value = embedderModel
        Names.setLocalNames((chatModels + listOfNotNull(embedderModel)).associate { it.key to it.name })
    }

    private fun readMeta(dir: File): LocalModelMeta? {
        val file = File(dir, META_FILE)
        val model = File(dir, MODEL_FILE)
        if (!file.isFile || !model.isFile) return null
        return runCatching { META_JSON.decodeFromString<LocalModelMeta>(file.readText()) }.getOrNull()
    }

    private fun writeMeta(dir: File, meta: LocalModelMeta) {
        val tmp = File(dir, "$META_FILE.tmp")
        tmp.writeText(META_JSON.encodeToString(LocalModelMeta.serializer(), meta))
        moveReplacing(tmp, File(dir, META_FILE))
    }

    private fun moveReplacing(source: File, target: File) {
        if (target.exists() && !target.delete()) {
            throw LocalImportException("无法覆盖已有文件「${target.name}」。")
        }
        if (!source.renameTo(target)) {
            source.copyTo(target, overwrite = true)
            source.delete()
        }
    }

    companion object {
        val EMBEDDER_KEY: HfModel = HfModel.parse("local/library-embedder:LOCAL")
        private const val LOCAL_OWNER = "local"
        private const val DEFAULT_TAG = "LOCAL"
        private const val DEFAULT_FILE_NAME = "model.gguf"
        private const val MODEL_FILE = "model.gguf"
        private const val MMPROJ_FILE = "mmproj.gguf"
        private const val META_FILE = "meta.json"
        private const val STAGING_DIR = ".importing"
        private const val EMBEDDER_DIR = "_embedder"
        private const val CLIP_ARCH = "clip"
        private const val COPY_BUFFER_BYTES = 256 * 1024
        private const val PROGRESS_STEP_BYTES = 512 * 1024L
        private const val HASH_LEN = 8
        private const val HEX_RADIX = 16
        private val META_JSON = Json { ignoreUnknownKeys = true }
        private val QUANT_REGEX =
            Regex("(?<![A-Za-z0-9])(?:I?Q\\d+(?:_[A-Z0-9]+)*|BF16|F16|FP8)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
        private val INVALID_SLUG = Regex("[^A-Za-z0-9_]+")

        private fun stripExtension(fileName: String): String =
            if (fileName.endsWith(".gguf", ignoreCase = true)) {
                fileName.dropLast(".gguf".length)
            } else {
                fileName
            }

        private fun displayNameOf(fileName: String, ggufName: String?): String {
            val stem = stripExtension(fileName)
            val cleaned = Names.display(stem)
            val hasUsefulStem = cleaned.isNotBlank() && !stem.equals("model", ignoreCase = true)
            return when {
                hasUsefulStem -> cleaned
                !ggufName.isNullOrBlank() -> Names.display(ggufName).ifBlank { ggufName }
                else -> stem.ifBlank { DEFAULT_FILE_NAME }
            }
        }

        private fun sanitizeSlug(raw: String, seed: String): String {
            val collapsed = raw.replace(INVALID_SLUG, "_").trim('_')
            if (collapsed.isNotEmpty() && collapsed.any { it.isLetterOrDigit() }) return collapsed
            val hash =
                MessageDigest
                    .getInstance("SHA-256")
                    .digest(seed.toByteArray())
                    .joinToString("") { it.toUByte().toString(HEX_RADIX).padStart(2, '0') }
                    .take(HASH_LEN)
            return "model_$hash"
        }
    }
}
