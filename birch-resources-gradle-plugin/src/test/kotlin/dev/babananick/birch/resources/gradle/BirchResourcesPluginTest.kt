package dev.babananick.birch.resources.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.gradle.testfixtures.ProjectBuilder

class BirchResourcesPluginTest {
    @Test fun registersCacheableTaskAndDslDefaults() {
        val project = ProjectBuilder.builder().withName("shared-ui").build()
        project.group = "com.example"
        project.pluginManager.apply("dev.babananick.birch.resources")

        assertNotNull(project.extensions.findByName("birchResources"))
        assertNotNull(project.tasks.findByName("generateBirchResources"))
        val extension = project.extensions.getByType(BirchResourcesExtension::class.java)
        assertEquals("Res", extension.objectName.get())
        assertEquals("commonMain", extension.sourceSet.get())
        assertEquals("en", extension.fallbackLocale.get())
        assertEquals("public", extension.visibility.get())
        assertEquals(true, extension.autoAddDependencies.get())
        assertEquals(BirchResourcesPluginCoordinates.VERSION, extension.runtimeVersion.get())
        assertEquals("com.example.shared.ui.resources", extension.packageName.get())
    }

    @Test fun runsGenerationForProjectWithoutResources() {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply("dev.babananick.birch.resources")
        val extension = project.extensions.getByType(BirchResourcesExtension::class.java)
        extension.packageName.set("com.example.res")
        val task = project.tasks.getByName("generateBirchResources") as GenerateBirchResourcesTask
        task.generate() // No `birchResources` directory scans to empty; generated `Res` still emitted.
    }
}
