package dev.babananick.birch.resources

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

class FileResourcesJvmTest {
    @Test
    fun readsFileResourceFromPath() = runTest {
        val directory = Files.createTempDirectory("birch-resources-file")
        val file = directory.resolve("onboarding.json")
        Files.writeString(file, """{"step":1}""")
        try {
            assertEquals("""{"step":1}""", FileResource(file.toString()).readBytes().decodeToString())
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun missingFileResourceFailsClearly() = runTest {
        assertFailsWith<IllegalStateException> {
            FileResource("definitely-missing-birch-file").readBytes()
        }
    }
}
