package com.suhel.llamabro.demo.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.demo.library.EmbedderDoesNotFit
import com.suhel.llamabro.demo.library.EmbedderFit
import com.suhel.llamabro.demo.library.ImportRefused
import com.suhel.llamabro.demo.library.LibraryWork
import com.suhel.llamabro.demo.library.Mismatch
import com.suhel.llamabro.demo.ui.keepAlive
import com.suhel.llamabro.demo.ui.shutDown
import com.suhel.llamabro.rag.DocumentInfo
import com.suhel.llamabro.rag.IngestProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The Library page's state over a fake library, and what its buttons do. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class LibraryViewModelTest {
    private val main = UnconfinedTestDispatcher()
    private val background = CoroutineScope(SupervisorJob() + main)
    private val viewModels = mutableListOf<ViewModel>()

    @Before fun setUp() = Dispatchers.setMain(main)

    @After fun tearDown() {
        background.cancel()
        shutDown(main, viewModels)
    }

    private class FakeLibrary : LibraryControl {
        override val documents = MutableStateFlow<List<DocumentInfo>?>(emptyList())
        override val mismatch = MutableStateFlow<Mismatch?>(null)
        override val embedder = MutableStateFlow<EmbedderDownload>(EmbedderDownload.OnPhone)
        override val work = MutableStateFlow<LibraryWork?>(null)
        var fit: EmbedderFit = EmbedderFit.Fits
        var progress = Channel<IngestProgress>(Channel.UNLIMITED)
        var importing: Flow<IngestProgress> = progress.receiveAsFlow()
        val imported = mutableListOf<Uri>()
        val importedEmbedders = mutableListOf<Uri>()
        val removed = mutableListOf<String>()
        var rebuilds = 0
        var gets = 0

        override suspend fun fit(): EmbedderFit = fit

        override fun getEmbedder() {
            gets++
        }

        override suspend fun importEmbedder(uri: Uri) {
            importedEmbedders += uri
        }

        override fun import(uri: Uri): Flow<IngestProgress> {
            imported += uri
            return tracked(LibraryWork.Kind.Import, importing)
        }

        override suspend fun remove(id: String) {
            removed += id
            documents.value = documents.value.orEmpty().filter { it.id != id }
        }

        override fun rebuild(): Flow<IngestProgress> {
            rebuilds++
            return tracked(LibraryWork.Kind.Rebuild, progress.receiveAsFlow())
        }

        // as the repository keeps it: the work under way, app-wide, while its flow runs
        private fun tracked(kind: LibraryWork.Kind, steps: Flow<IngestProgress>): Flow<IngestProgress> =
            steps
                .onStart { work.value = LibraryWork(kind, null) }
                .onEach { work.value = LibraryWork(kind, it) }
                .onCompletion { work.value = null }
    }

    private val library = FakeLibrary()
    private val notes = Uri.parse("content://files/notes.md")

    private fun viewModel() = LibraryViewModel(library, EMBEDDER, EMBEDDER_BYTES, background).also(viewModels::add)

    private fun LibraryViewModel.page(): LibraryPage = page.keepAlive(background).value ?: error("no page yet")

    @Test fun emptyLibraryCanImport() {
        val page = viewModel().page()
        assertEquals(EmbedderLine.Ready(EMBEDDER), page.embedder)
        assertTrue(page.documents.isEmpty())
        assertTrue(page.canImport)
    }

    @Test fun importShowsProgressThenListsTheDocument() {
        val vm = viewModel()
        vm.import(notes)
        assertEquals(listOf(notes), library.imported)
        assertEquals(WorkLine("正在添加文档", null), vm.page().work)
        assertFalse("one import at a time", vm.page().canImport)

        runBlocking { library.progress.send(IngestProgress.Chunked(4)) }
        assertEquals(WorkLine("正在添加文档：0 / 4 个片段", 0f), vm.page().work)
        runBlocking { library.progress.send(IngestProgress.Embedded(3, 4)) }
        assertEquals(WorkLine("正在添加文档：3 / 4 个片段", 0.75f), vm.page().work)

        library.documents.value = listOf(DocumentInfo("n", "Trip notes", "Trip notes.md", 4))
        runBlocking { library.progress.send(IngestProgress.Saved) }
        library.progress.close()
        val page = vm.page()
        assertNull(page.work)
        assertEquals(listOf(DocumentRow("n", "Trip notes", "4 个片段 · Trip notes.md")), page.documents)
        assertTrue(page.canImport)
    }

    @Test fun progressSurvivesLeavingThePage() {
        library.documents.value = listOf(DocumentInfo("a", "Handbook", "a.md", 2))
        viewModel().import(notes)
        runBlocking { library.progress.send(IngestProgress.Chunked(4)) }

        // the person leaves and comes back: a new page, the same import
        val back = viewModel()
        assertEquals(WorkLine("正在添加文档：0 / 4 个片段", 0f), back.page().work)
        assertFalse("Add stays off while the import runs", back.page().canImport)
        back.import(Uri.parse("content://files/other.md"))
        assertEquals("no second import", listOf(notes), library.imported)

        library.mismatch.value = Mismatch(built = "bge-small-en-v1.5-f16", wanted = EMBEDDER)
        assertNull("no Rebuild while work runs", back.page().mismatch)
        back.rebuild()
        assertEquals(0, library.rebuilds)

        runBlocking { library.progress.send(IngestProgress.Saved) }
        library.progress.close()
        assertNull(back.page().work)
    }

    @Test fun removeDropsIt() {
        library.documents.value =
            listOf(DocumentInfo("a", "Handbook", "a.md", 1), DocumentInfo("b", "Notes", null, 12))
        val vm = viewModel()
        assertEquals(listOf("1 个片段 · a.md", "12 个片段"), vm.page().documents.map { it.detail })
        vm.remove("a")
        assertEquals(listOf("a"), library.removed)
        assertEquals(listOf("b"), vm.page().documents.map { it.id })
    }

    @Test fun mismatchOffersRebuild() {
        library.documents.value = listOf(DocumentInfo("a", "Handbook", "a.md", 2))
        library.mismatch.value = Mismatch(built = "bge-small-en-v1.5-f16", wanted = EMBEDDER)
        val vm = viewModel()
        val mismatch = vm.page().mismatch ?: error("no mismatch line")
        assertEquals("使用 BGE Small 重建索引", mismatch.action)
        assertEquals(
            "当前知识库由 bge-small-en-v1.5-f16 建立索引，BGE Small 无法直接检索。" +
                "重新建立索引将对全部 1 篇文档重新向量化，不会删除任何文档。",
            mismatch.text,
        )
        assertFalse("nothing goes into a library that can't be searched", vm.page().canImport)

        vm.rebuild()
        assertEquals(1, library.rebuilds)
        runBlocking { library.progress.send(IngestProgress.Chunked(2)) }
        assertEquals(WorkLine("正在重建知识库：0 / 2 个片段", 0f), vm.page().work)
        library.mismatch.value = null
        runBlocking { library.progress.send(IngestProgress.Saved) }
        assertNull(vm.page().work)
        assertNull(vm.page().mismatch)
    }

    @Test fun doesNotFitSaysSo() {
        library.fit = EmbedderFit.DoesNotFit("Gemma 3 4B", needBytes = 600_000_000, budgetBytes = 250_000_000)
        val page = viewModel().page()
        assertEquals(
            EmbedderLine.DoesNotFit(
                "BGE Small 与 Gemma 3 4B 共存时内存不足：需要 600 MB，当前可用 250 MB。",
            ),
            page.embedder,
        )
        assertFalse(page.canImport)
    }

    @Test fun anImportThatFindsNoRoomSaysSo() {
        library.importing = flow { throw EmbedderDoesNotFit(EmbedderFit.DoesNotFit(null, 600_000_000, null)) }
        val vm = viewModel()
        vm.import(notes)
        assertEquals(
            EmbedderLine.DoesNotFit("BGE Small 在当前可用内存中内存不足：需要 600 MB。"),
            vm.page().embedder,
        )
        assertNull(vm.page().work)
    }

    @Test fun refusedImportSaysWhy() {
        library.importing =
            flow { throw ImportRefused("Lease.pdf is a PDF: only text and Markdown files can be added for now.") }
        val vm = viewModel()
        vm.import(notes)
        val page = vm.page()
        assertEquals("Lease.pdf is a PDF: only text and Markdown files can be added for now.", page.notice)
        assertNull(page.work)
        assertTrue(page.canImport)
        vm.dismissNotice()
        assertNull(vm.page().notice)
    }

    @Test fun aFailedImportSaysWhy() {
        library.importing = flow { throw java.io.IOException("No space left on device") }
        val vm = viewModel()
        vm.import(notes)
        assertEquals("无法添加文档：No space left on device。", vm.page().notice)
    }

    @Test fun missingEmbedderOffersToImportIt() {
        library.embedder.value = EmbedderDownload.Absent
        val vm = viewModel()
        assertEquals(EmbedderLine.Missing(EMBEDDER, "36 MB"), vm.page().embedder)
        assertFalse(vm.page().canImport)
        val uri = Uri.parse("content://files/bge.gguf")
        vm.importEmbedder(uri)
        assertEquals(listOf(uri), library.importedEmbedders)

        library.embedder.value = EmbedderDownload.Downloading(0.5f)
        assertEquals(EmbedderLine.Downloading(EMBEDDER, 0.5f), vm.page().embedder)
        library.embedder.value = EmbedderDownload.OnPhone
        assertEquals(EmbedderLine.Ready(EMBEDDER), vm.page().embedder)
    }

    private companion object {
        const val EMBEDDER = "BGE Small"
        const val EMBEDDER_BYTES = 36_685_152L
    }
}
