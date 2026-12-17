package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

class FileResourcesJvmTest {
    @Test
    fun readsPackagedClasspathFileResources() = runTest {
        assertEquals(
            """{"step":1}""",
            FileResource("onboarding.json").readBytes().decodeToString().trim(),
        )
        assertEquals(
            "anchored-payload",
            FileResource(key = "anchored.txt", moduleAnchor = "com.example.demo").readBytes().decodeToString().trim(),
        )
    }

    @Test
    fun rejectsAbsolutePathsAndTraversal() = runTest {
        assertFailsWith<IllegalStateException> {
            FileResource("/etc/passwd").readBytes()
        }
        assertFailsWith<IllegalStateException> {
            FileResource("../secret.txt").readBytes()
        }
    }

    @Test
    fun missingFileResourceFailsClearly() = runTest {
        assertFailsWith<IllegalStateException> {
            FileResource("definitely-missing-birch-file").readBytes()
        }
    }
}
