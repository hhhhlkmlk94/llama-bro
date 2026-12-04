package com.suhel.llamabro.demo.ui.models

import com.suhel.llamabro.DeviceKind
import com.suhel.llamabro.demo.models.DeviceFacts
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.models.LinkTarget
import com.suhel.llamabro.demo.ui.shutDown
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import kotlin.coroutines.EmptyCoroutineContext

/** Links emitted from [ModelSheetViewModel] open in the browser directly without Hugging Face lookups. */
@OptIn(ExperimentalCoroutinesApi::class)
class ModelSheetViewModelLinksTest {
    private val viewModels = mutableListOf<ModelSheetViewModel>()
    private val phone = DeviceFacts(budgetBytes = 8L shl 30, chip = DeviceKind.Npu)
    private val main = UnconfinedTestDispatcher()
    private val key = HfModel.parse("local/qwen3-5-4b:LOCAL")
    private val entry = ModelEntry.of(LibraryModel(key, "Qwen3.5 4B", 3_000_000_000, null, isDefault = false))

    @Before fun setUpMain() = Dispatchers.setMain(main)

    @After fun stop() {
        shutDown(main, viewModels)
    }

    private fun TestScope.opened(vm: ModelSheetViewModel, block: () -> Unit): List<LinkTarget> {
        val seen = mutableListOf<LinkTarget>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.opened.collect { seen += it } }
        block()
        job.cancel()
        return seen
    }

    @Test fun aBrowserTargetEmitsTheUrl() =
        runTest {
            val vm =
                ModelSheetViewModel(
                    entry,
                    FakeHubCard(),
                    FakeModelLibrary(),
                    { phone },
                    work = EmptyCoroutineContext,
                ).also { viewModels += it }
            val page = "https://example.org/model-info"
            assertEquals(listOf(LinkTarget.Browser(page)), opened(vm) { vm.openLink(page) })
            assertNull(vm.opening.value)
        }
}
