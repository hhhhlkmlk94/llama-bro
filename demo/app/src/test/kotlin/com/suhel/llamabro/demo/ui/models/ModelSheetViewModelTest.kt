package com.suhel.llamabro.demo.ui.models

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.DeviceKind
import com.suhel.llamabro.demo.models.Capability
import com.suhel.llamabro.demo.models.DeviceFacts
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.models.LocalImportException
import com.suhel.llamabro.demo.models.LocalModelMeta
import com.suhel.llamabro.demo.models.LocalModelStore
import com.suhel.llamabro.demo.ui.shutDown
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Local model detail card ViewModel: reflects local GGUF metadata, capabilities, fit,
 * `mmproj` attachment/removal, and non-chat embedder state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ModelSheetViewModelTest {
    private val hub = FakeHubCard()
    private val models = FakeModelLibrary()
    private val viewModels = mutableListOf<ModelSheetViewModel>()
    private val phone = DeviceFacts(budgetBytes = 8L shl 30, chip = DeviceKind.Npu)
    private val key = HfModel.parse("local/qwen3-5-4b:LOCAL")
    private val baseMeta =
        LocalModelMeta(
            id = "qwen3-5-4b",
            key = key.toString(),
            name = "Qwen3.5 4B",
            fileName = "Qwen3.5-4B-Q4_K_M.gguf",
            sizeBytes = 2_740_937_888L,
            architecture = "qwen2",
            parameters = 4_000_000_000L,
            hasChatTemplate = true,
            thinks = true,
        )
    private val libraryModel = LibraryModel(key, "Qwen3.5 4B", 2_740_937_888L, null, isDefault = false)
    private val main = kotlinx.coroutines.test.UnconfinedTestDispatcher()

    @Before fun setUpMain() = Dispatchers.setMain(main)

    @After fun stop() {
        shutDown(main, viewModels)
    }

    private fun viewModel(entry: ModelEntry = ModelEntry.of(libraryModel, baseMeta)): ModelSheetViewModel =
        ModelSheetViewModel(entry, hub, models, { phone }, {}, null, EmptyCoroutineContext)
            .also { viewModels += it }

    @Test fun installedLocalModelShowsFilesCapabilitiesAndOnPhoneFoot() =
        runTest {
            models.localMetas[key] = baseMeta
            models.shelf.value = listOf(libraryModel)
            val view = checkNotNull(viewModel().view.value)
            assertEquals("Qwen3.5 4B", view.header.name)
            assertEquals(listOf(Capability.Thinks), view.header.capabilities)
            assertTrue(
                view.state.text
                    .orEmpty()
                    .startsWith("已导入本机"),
            )
            assertEquals(CardFoot.OnPhone(another = false), view.foot)
            assertEquals(
                LocalFilesView("Qwen3.5-4B-Q4_K_M.gguf", 2_740_937_888L, null, 0L, null),
                view.localFiles,
            )
            assertEquals(key, viewModel().onPhone())
        }

    @Test fun importAndRemoveMmprojUpdatesCardMetadata() =
        runTest {
            models.localMetas[key] = baseMeta
            models.shelf.value = listOf(libraryModel)
            val uri = Uri.parse("content://files/mmproj.gguf")
            models.onImportMmproj = { _, _ ->
                val updated =
                    baseMeta.copy(
                        mmprojFileName = "mmproj.gguf",
                        mmprojBytes = 600_000_000L,
                        takesImages = true,
                    )
                models.localMetas[key] = updated
                models.shelf.value = listOf(libraryModel.copy(readerBytes = 600_000_000L))
                updated
            }

            val vm = viewModel()
            vm.importMmproj(uri)
            runCurrent()
            val afterImport = checkNotNull(vm.view.value)
            assertEquals("mmproj.gguf", afterImport.localFiles?.mmprojFileName)
            assertTrue(Capability.SeesImages in afterImport.header.capabilities)

            vm.removeMmproj()
            runCurrent()
            assertEquals(listOf(key), models.removedMmproj)
            assertNull(
                vm.view.value
                    ?.localFiles
                    ?.mmprojFileName,
            )
        }

    @Test fun importMmprojSurfacesLocalAndIoErrors() =
        runTest {
            models.localMetas[key] = baseMeta
            models.shelf.value = listOf(libraryModel)
            val vm = viewModel()
            val uri = Uri.parse("content://files/bad.gguf")

            models.onImportMmproj = { _, _ -> throw LocalImportException("所选文件不是 mmproj。") }
            vm.importMmproj(uri)
            runCurrent()
            assertEquals("所选文件不是 mmproj。", vm.problem.value)

            vm.dismissProblem()
            assertNull(vm.problem.value)

            models.onImportMmproj = { _, _ -> throw IOException("read error") }
            vm.importMmproj(uri)
            runCurrent()
            assertTrue(
                vm.problem.value
                    .orEmpty()
                    .contains("read error"),
            )
        }

    @Test fun embedderModelShowsCantChatFootAndLine() =
        runTest {
            val embedKey = LocalModelStore.EMBEDDER_KEY
            val embedMeta =
                LocalModelMeta(
                    id = "library-embedder",
                    key = embedKey.toString(),
                    name = "BGE Small",
                    fileName = "bge.gguf",
                    sizeBytes = 36_000_000L,
                    architecture = "bert",
                    hasChatTemplate = false,
                    isEmbedder = true,
                )
            val embedModel = LibraryModel(embedKey, "BGE Small", 36_000_000L, null, isDefault = false)
            models.localMetas[embedKey] = embedMeta
            models.shelf.value = listOf(embedModel)
            val vm = viewModel(ModelEntry.of(embedModel, embedMeta))
            val view = checkNotNull(vm.view.value)
            assertEquals(CardFoot.CantChat, view.foot)
            assertEquals("不可用于对话：这是一个文本嵌入模型", view.state.text)
            assertTrue(view.header.capabilities.isEmpty())
        }
}
