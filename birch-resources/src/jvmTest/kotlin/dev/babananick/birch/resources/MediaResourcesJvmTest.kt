package dev.babananick.birch.resources

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.WidgetFactory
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

private object FileBytesNoOpWidgetFactory : WidgetFactory
