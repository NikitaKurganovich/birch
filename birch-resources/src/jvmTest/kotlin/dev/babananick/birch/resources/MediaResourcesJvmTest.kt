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
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class MediaResourcesJvmTest {
    @Test
    fun fileBytesResourceNeverExposesPreviousKeyBytesAfterKeyChange() = runBlocking {
        val runtime = BirchRuntime(
            // Resume composition on this event loop after the real Dispatchers.IO read.
            mainDispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher,
            frameClock = FileBytesNoOpFrameClock,
        )
        val resourceKey = mutableStateOf("onboarding.json")
        val observed = Channel<Pair<String, List<Byte>?>>(Channel.UNLIMITED)
        val mount = runtime.mount(FileBytesNoOpWidgetFactory) {
            val key = resourceKey.value
            val bytes = fileBytesResource(FileResource(key))
            observed.trySend(key to bytes?.toList())
        }
        try {
            withTimeout(5_000) {
                assertEquals("""{"step":1}""".encodeToByteArray().toList(), observed.receiveBytes("onboarding.json"))
                resourceKey.value = "second.json"
                val (key, bytes) = observed.receive()
                assertEquals("second.json", key)
                assertNull(bytes, "The first composition under the new key must not retain old bytes")
                assertEquals("""{"step":2}""".encodeToByteArray().toList(), observed.receiveBytes(key))
            }
        } finally {
            mount.dispose()
        }
    }

    private suspend fun Channel<Pair<String, List<Byte>?>>.receiveBytes(expectedKey: String): List<Byte> {
        while (true) {
            val (key, bytes) = receive()
            assertEquals(expectedKey, key)
            if (bytes != null) return bytes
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
