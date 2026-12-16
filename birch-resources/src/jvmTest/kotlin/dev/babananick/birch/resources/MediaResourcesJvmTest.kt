package dev.babananick.birch.resources

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest

class MediaResourcesJvmTest {
    @Test
    fun fileBytesResourceNeverExposesPreviousKeyBytesAfterKeyChange() = runTest {
        val directory = Files.createTempDirectory("birch-resources-file-identity")
        val firstFile = directory.resolve("first.bin")
        val secondFile = directory.resolve("second.bin")
        Files.write(firstFile, byteArrayOf(1, 2, 3))
        Files.write(secondFile, byteArrayOf(4, 5, 6))

        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = FileBytesNoOpFrameClock,
        )
        val resourceKey = mutableStateOf(firstFile.toString())
        val observed = mutableListOf<Pair<String, List<Byte>?>>()
        val mount = try {
            runtime.mount(FileBytesNoOpWidgetFactory) {
                val key = resourceKey.value
                val bytes = fileBytesResource(FileResource(key))
                observed += key to bytes?.toList()
            }
        } catch (t: Throwable) {
            Files.deleteIfExists(firstFile)
            Files.deleteIfExists(secondFile)
            Files.deleteIfExists(directory)
            throw t
        }
        try {
            awaitCondition { observed.lastOrNull()?.second == listOf<Byte>(1, 2, 3) }
            assertEquals(listOf<Byte>(1, 2, 3), observed.last().second)

            resourceKey.value = secondFile.toString()
            awaitCondition { observed.lastOrNull()?.second == listOf<Byte>(4, 5, 6) }

            val underSecondKey = observed.filter { it.first == secondFile.toString() }
            assertTrue(underSecondKey.isNotEmpty(), "expected at least one composition under the new key")
            // The composition that first observed the new key must not have
            // rendered the old resource's retained async bytes.
            assertFalse(
                underSecondKey.any { it.second == listOf<Byte>(1, 2, 3) },
                "stale bytes from the previous file key surfaced: $underSecondKey",
            )
            assertTrue(underSecondKey.first().second == null)
        } finally {
            mount.dispose()
            Files.deleteIfExists(firstFile)
            Files.deleteIfExists(secondFile)
            Files.deleteIfExists(directory)
        }
    }

    private suspend fun awaitCondition(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000
        while (!condition()) {
            if (System.nanoTime() > deadline) {
                throw AssertionError("Timed out waiting for asynchronous file read")
            }
            kotlinx.coroutines.yield()
            Thread.sleep(5)
        }
    }
}

private object FileBytesNoOpFrameClock : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0L)
}

private object FileBytesNoOpWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = object : BirchRootNode() {}
    override fun box(): BirchBoxNode = object : BirchBoxNode() {}
    override fun column(): BirchColumnNode = object : BirchColumnNode() {}
    override fun row(): BirchRowNode = object : BirchRowNode() {}
    override fun scrollColumn(): BirchScrollNode = object : BirchScrollNode() {}
    override fun lazyList(): BirchLazyListNode = object : BirchLazyListNode() {}
    override fun text(): BirchTextNode = object : BirchTextNode() {}
    override fun button(): BirchButtonNode = object : BirchButtonNode() {}
    override fun switch(): BirchSwitchNode = object : BirchSwitchNode() {}
    override fun checkbox(): BirchCheckboxNode = object : BirchCheckboxNode() {}
    override fun radioButton(): BirchRadioButtonNode = object : BirchRadioButtonNode() {}
    override fun spacer(): BirchSpacerNode = object : BirchSpacerNode() {}
}
