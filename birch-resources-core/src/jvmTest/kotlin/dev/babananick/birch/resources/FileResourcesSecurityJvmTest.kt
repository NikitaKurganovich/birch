package dev.babananick.birch.resources

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFailsWith

class FileResourcesSecurityJvmTest {

    @Test
    fun rejectsAbsoluteAndTraversalKeys() = runTest {
        assertFailsWith<IllegalStateException> {
            FileResource("/etc/passwd").readBytes()
        }
        assertFailsWith<IllegalStateException> {
            FileResource("../secret.txt").readBytes()
        }
        assertFailsWith<IllegalStateException> {
            FileResource("a\\b.txt").readBytes()
        }
        assertFailsWith<IllegalStateException> {
            FileResource("").readBytes()
        }
        assertFailsWith<IllegalStateException> {
            FileResource("a\u0000b.txt").readBytes()
        }
    }
}
