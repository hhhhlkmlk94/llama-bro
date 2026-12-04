package com.suhel.llamabro.demo.ui.models

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.DeviceKind
import com.suhel.llamabro.demo.models.DeviceFacts
import com.suhel.llamabro.demo.models.ImportProgress
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.models.LocalImportException
import com.suhel.llamabro.demo.models.LocalModelMeta
import com.suhel.llamabro.demo.models.ModelRepository
import com.suhel.llamabro.demo.models.installed
import com.suhel.llamabro.demo.ui.keepAlive
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.ZoneOffset
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The Models page state: local library browse, storage display, local search filtering,
 * local GGUF import + error handling, and removing models.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
internal class ModelsViewModelTest : ModelsViewModelFixture() {
    private val localSwift = HfModel.parse("local/qwen3-5-0-8b:LOCAL")
    private val localDeep = HfModel.parse("local/qwen3-5-4b:LOCAL")

    @Test fun browseIsNullUntilTheLibraryIsRead() =
        runTest {
            val read = CompletableDeferred<Unit>()
            val slow =
                ModelRepository(
                    hub,
                    settings,
                    scheduler,
                    CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                    installed = {
                        read.await()
                        hub.installed()
                    },
                )
            val vm = viewModel(repository = slow)
            runCurrent()
            assertNull("nothing is known yet", vm.browse.value)
            read.complete(Unit)
            assertNotNull(vm.browse.arrives { it != null })
        }

    @Test fun anEmptyPhoneHasNoStorageLineAndNoSuggestions() =
        runTest {
            val browse = viewModel().ready()
            assertNull(browse.storage)
            assertTrue(browse.onPhone.isEmpty())
            assertTrue(browse.suggested.isEmpty())
            assertTrue(browse.downloading.isEmpty())
            assertNull(browse.shortOnMemory)
        }

    @Test fun storageIsTheLocalModelsAndWhatIsFree() =
        runTest {
            testHub.install(localSwift)
            val used = hub.cached().sumOf { it.sizeBytes }
            val storage = viewModel(free = 120_000_000_000L).browse.arrives { it?.storage != null }!!.storage!!
            assertEquals(StorageInfo(used, 120_000_000_000L), storage)
        }

    @Test fun theIntroShowsUntilTheFirstRunIsSeen() =
        runTest {
            assertTrue(viewModel(seen = false).ready().intro)
            assertFalse(viewModel(seen = true).ready().intro)
        }

    @Test fun searchFiltersImportedModelsByNameAndRepo() =
        runTest {
            val fake = FakeModelLibrary()
            fake.shelf.value =
                listOf(
                    LibraryModel(localSwift, "Qwen3.5 0.8B", 700_000_000, null, isDefault = true),
                    LibraryModel(localDeep, "DeepSeek R1", 3_400_000_000, null, isDefault = false),
                )
            val vm =
                ModelsViewModel(
                    hub = cache,
                    models = fake,
                    facts = { phone },
                    freeBytes = { 120_000_000_000L },
                    firstRunSeen = MutableStateFlow(true),
                    clock = { now },
                    zone = ZoneOffset.UTC,
                    io = EmptyCoroutineContext,
                    savedState = SavedStateHandle(),
                ).also {
                    viewModels += it
                    it.browse.keepAlive(backgroundScope)
                    it.search.keepAlive(backgroundScope)
                }
            vm.ready()
            vm.setQuery("deepseek")
            val match = vm.search.arrives { it.query == "deepseek" && it.onPhone.size == 1 }
            assertEquals(listOf("DeepSeek R1"), match.onPhone.map { it.name })

            vm.setQuery("")
            val all = vm.search.arrives { it.query == "" && it.onPhone.size == 2 }
            assertEquals(2, all.onPhone.size)
        }

    @Test fun importModelOpensFirstChatOnFreshInstallAndReportsErrors() =
        runTest {
            val fake = FakeModelLibrary()
            val firstRun = MutableStateFlow(false)
            val chats = mutableListOf<HfModel>()
            val vm =
                ModelsViewModel(
                    hub = cache,
                    models = fake,
                    facts = { DeviceFacts(8L shl 30, DeviceKind.Gpu) },
                    freeBytes = { 120_000_000_000L },
                    firstRunSeen = firstRun,
                    markFirstRunSeen = { firstRun.value = true },
                    startChat = {
                        chats += it
                        42L
                    },
                    clock = { now },
                    zone = ZoneOffset.UTC,
                    io = EmptyCoroutineContext,
                    savedState = SavedStateHandle(),
                ).also {
                    viewModels += it
                    it.browse.keepAlive(backgroundScope)
                    it.importing.let { _ -> }
                }
            val opened = mutableListOf<Long>()
            backgroundScope.launch { vm.chatOpened.collect { opened += it } }
            vm.ready()

            fake.onImportModel = {
                LocalModelMeta(
                    id = "qwen3-5-0-8b",
                    key = localSwift.toString(),
                    name = "Qwen3.5 0.8B",
                    fileName = "Qwen3.5-0.8B.gguf",
                    sizeBytes = 700_000_000,
                    architecture = "qwen2",
                    parameters = 800_000_000L,
                    hasChatTemplate = true,
                )
            }
            vm.importModel(Uri.parse("content://files/qwen.gguf"))
            runCurrent()
            assertEquals(listOf(localSwift), chats)
            assertEquals(listOf(42L), opened)
            assertTrue(firstRun.value)

            fake.onImportModel = { throw LocalImportException("所选文件不是有效的 GGUF 模型。") }
            vm.importModel(Uri.parse("content://files/bad.bin"))
            runCurrent()
            assertEquals("所选文件不是有效的 GGUF 模型。", vm.problem.value)

            vm.dismissProblem()
            assertNull(vm.problem.value)

            fake.onImportModel = { throw IOException("disk full") }
            vm.importModel(Uri.parse("content://files/io.gguf"))
            runCurrent()
            assertTrue(
                vm.problem.value
                    .orEmpty()
                    .contains("disk full"),
            )
        }

    @Test fun importIgnoresConcurrentRequestWhileImportProgressActive() =
        runTest {
            val fake = FakeModelLibrary()
            fake.importProgress.value = ImportProgress("model.gguf", 10L, 100L)
            var called = 0
            fake.onImportModel = {
                called++
                error("should not run")
            }
            val vm =
                ModelsViewModel(
                    hub = cache,
                    models = fake,
                    facts = { phone },
                    freeBytes = { 120_000_000_000L },
                    firstRunSeen = MutableStateFlow(true),
                    clock = { now },
                    zone = ZoneOffset.UTC,
                    io = EmptyCoroutineContext,
                    savedState = SavedStateHandle(),
                ).also { viewModels += it }
            val job = backgroundScope.launch { vm.importing.collect {} }
            runCurrent()
            vm.importModel(Uri.parse("content://files/other.gguf"))
            runCurrent()
            assertEquals(0, called)
            job.cancel()
        }

    @Test fun removeStopsServingIfNeededAndRemovesModel() =
        runTest {
            val fake = FakeModelLibrary()
            val served = MutableStateFlow<HfModel?>(localSwift)
            val model = LibraryModel(localSwift, "Qwen3.5 0.8B", 700_000_000, null, isDefault = false)
            fake.shelf.value = listOf(model)
            val vm =
                ModelsViewModel(
                    hub = cache,
                    models = fake,
                    facts = { phone },
                    freeBytes = { 120_000_000_000L },
                    firstRunSeen = MutableStateFlow(true),
                    clock = { now },
                    zone = ZoneOffset.UTC,
                    io = EmptyCoroutineContext,
                    savedState = SavedStateHandle(),
                    served = { served.value },
                    stopServing = { served.value = null },
                ).also {
                    viewModels += it
                    it.browse.keepAlive(backgroundScope)
                }
            vm.ready()
            vm.askRemove(model)
            assertEquals(model, vm.pendingStopServing.value)
            vm.confirmStopServing()
            runCurrent()
            assertNull(served.value)
            assertTrue(vm.ready().onPhone.isEmpty())
        }
}
