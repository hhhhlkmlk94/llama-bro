package com.suhel.llamabro.demo.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suhel.llamabro.demo.library.EmbedderDoesNotFit
import com.suhel.llamabro.demo.library.EmbedderFit
import com.suhel.llamabro.demo.library.ImportRefused
import com.suhel.llamabro.demo.library.LibraryBusy
import com.suhel.llamabro.demo.library.LibraryWork
import com.suhel.llamabro.demo.library.Mismatch
import com.suhel.llamabro.demo.models.Format
import com.suhel.llamabro.demo.models.LocalImportException
import com.suhel.llamabro.rag.DocumentInfo
import com.suhel.llamabro.rag.IndexMismatch
import com.suhel.llamabro.rag.IngestProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

/** Where the embedder's file stands: not on the phone, importing, or ready. */
sealed interface EmbedderDownload {
    data object Absent : EmbedderDownload

    data class Downloading(val progress: Float?) : EmbedderDownload

    data object OnPhone : EmbedderDownload
}

/**
 * The library as the Library page reads and drives it.
 */
interface LibraryControl {
    val documents: Flow<List<DocumentInfo>?>
    val mismatch: Flow<Mismatch?>
    val embedder: Flow<EmbedderDownload>
    val embedderLabel: Flow<String?> get() = flowOf(null)
    val work: StateFlow<LibraryWork?>

    suspend fun fit(): EmbedderFit

    fun getEmbedder() = Unit

    suspend fun importEmbedder(uri: Uri) = Unit

    fun import(uri: Uri): Flow<IngestProgress>

    suspend fun remove(id: String)

    fun rebuild(): Flow<IngestProgress>
}

data class LibraryPage(
    val embedder: EmbedderLine,
    val documents: List<DocumentRow>,
    val work: WorkLine? = null,
    val mismatch: MismatchLine? = null,
    val notice: String? = null,
) {
    val canImport: Boolean get() = embedder is EmbedderLine.Ready && work == null && mismatch == null
}

sealed interface EmbedderLine {
    data class Missing(val name: String, val size: String) : EmbedderLine

    data class Downloading(val name: String, val progress: Float?) : EmbedderLine

    data object Checking : EmbedderLine

    data class DoesNotFit(val text: String) : EmbedderLine

    data class Ready(val name: String) : EmbedderLine
}

data class WorkLine(val text: String, val progress: Float?)

data class MismatchLine(val text: String, val action: String)

data class DocumentRow(val id: String, val title: String, val detail: String)

/**
 * The Library page's state: manages imported documents and the local embedding GGUF model.
 */
class LibraryViewModel(
    private val library: LibraryControl,
    private val embedderName: String,
    private val embedderBytes: Long,
    private val background: CoroutineScope,
) : ViewModel() {
    private val notice = MutableStateFlow<String?>(null)
    private val refused = MutableStateFlow<EmbedderFit.DoesNotFit?>(null)
    private val importingEmbedder = MutableStateFlow(false)

    private val fit: Flow<EmbedderFit?> =
        library.embedder
            .map { it == EmbedderDownload.OnPhone }
            .distinctUntilChanged()
            .map { onPhone -> if (onPhone) library.fit() else null }

    private val embedder: Flow<EmbedderLine> =
        combine(
            library.embedder,
            library.embedderLabel,
            fit.onStart { emit(null) },
            refused,
        ) { download, label, fit, refused ->
            val shownName = label ?: embedderName
            when (download) {
                EmbedderDownload.Absent -> EmbedderLine.Missing(shownName, Format.size(embedderBytes))
                is EmbedderDownload.Downloading -> EmbedderLine.Downloading(shownName, download.progress)
                EmbedderDownload.OnPhone -> line(shownName, refused ?: fit)
            }
        }

    val page: StateFlow<LibraryPage?> =
        combine(
            embedder,
            library.documents,
            library.mismatch,
            library.work,
            notice,
        ) { embedder, documents, mismatch, work, notice ->
            documents?.let {
                LibraryPage(
                    embedder,
                    it.map(::row),
                    work?.let(::workLine),
                    mismatch?.takeIf { work == null }?.let { m -> mismatchLine(m, it.size) },
                    notice,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    fun import(uri: Uri) {
        if (library.work.value != null) return
        refused.value = null
        notice.value = null
        run(IMPORTING, library.import(uri))
    }

    /** Imports a local `.gguf` embedding model from [uri]. */
    fun importEmbedder(uri: Uri) {
        if (importingEmbedder.value) return
        refused.value = null
        notice.value = null
        importingEmbedder.value = true
        background.launch {
            try {
                library.importEmbedder(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LocalImportException) {
                notice.value = e.message ?: "导入嵌入模型失败。"
            } catch (e: IOException) {
                notice.value = failure("无法读取嵌入模型", e)
            } finally {
                importingEmbedder.value = false
            }
        }
    }

    fun rebuild() {
        if (library.work.value != null) return
        notice.value = null
        run(REBUILDING, library.rebuild())
    }

    fun remove(id: String) {
        background.launch {
            try {
                library.remove(id)
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                notice.value = failure("无法移除文档", e)
            }
        }
    }

    fun getEmbedder() = library.getEmbedder()

    fun dismissNotice() {
        notice.value = null
    }

    private fun run(what: String, progress: Flow<IngestProgress>) {
        background.launch {
            try {
                progress.collect()
            } catch (e: CancellationException) {
                throw e
            } catch (_: LibraryBusy) {
                Unit
            } catch (e: ImportRefused) {
                notice.value = e.message
            } catch (e: EmbedderDoesNotFit) {
                refused.value = e.fit
            } catch (_: IndexMismatch) {
                Unit
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                notice.value = failure(if (what == IMPORTING) "无法添加文档" else "无法重建索引", e)
            }
        }
    }

    private fun line(name: String, fit: EmbedderFit?): EmbedderLine =
        when (fit) {
            null -> EmbedderLine.Checking
            EmbedderFit.Fits -> EmbedderLine.Ready(name)
            is EmbedderFit.DoesNotFit -> EmbedderLine.DoesNotFit(doesNotFit(name, fit))
        }

    private fun doesNotFit(name: String, fit: EmbedderFit.DoesNotFit): String {
        val where = fit.beside?.let { "与 $it 共存时" } ?: "在当前可用内存中"
        val free = fit.budgetBytes?.let { "，当前可用 ${Format.size(it)}" }.orEmpty()
        return "$name ${where}内存不足：需要 ${Format.size(fit.needBytes)}$free。"
    }

    private fun mismatchLine(mismatch: Mismatch, documents: Int): MismatchLine =
        MismatchLine(
            "当前知识库由 ${mismatch.built} 建立索引，${mismatch.wanted} 无法直接检索。" +
                "重新建立索引将对全部 ${documents} 篇文档重新向量化，不会删除任何文档。",
            "使用 ${mismatch.wanted} 重建索引",
        )

    private companion object {
        const val STOP_TIMEOUT = 5_000L
        const val IMPORTING = "正在添加文档"
        const val REBUILDING = "正在重建知识库"

        fun row(document: DocumentInfo) =
            DocumentRow(
                document.id,
                document.title,
                listOfNotNull("${document.chunks} 个片段", document.source).joinToString(" · "),
            )

        fun workLine(work: LibraryWork): WorkLine? {
            val what = if (work.kind == LibraryWork.Kind.Import) IMPORTING else REBUILDING
            return when (val step = work.progress) {
                null -> WorkLine(what, null)
                is IngestProgress.Chunked -> passages(what, 0, step.chunks)
                is IngestProgress.Embedded -> passages(what, step.done, step.of)
                IngestProgress.Saved -> null
            }
        }

        fun passages(what: String, done: Int, of: Int) =
            WorkLine("$what：$done / $of 个片段", if (of > 0) done.toFloat() / of else null)

        fun failure(what: String, e: Exception) =
            "$what：${e.message?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName}。"
    }
}
