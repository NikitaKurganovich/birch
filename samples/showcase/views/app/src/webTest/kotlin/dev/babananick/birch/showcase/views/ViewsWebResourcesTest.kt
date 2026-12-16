package dev.babananick.birch.showcase.views

import dev.babananick.birch.resources.readBytes
import dev.babananick.birch.showcase.views.resources.ViewsRes
import dev.babananick.birch.showcase.views.resources.ViewsResWeb
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains

class ViewsWebResourcesTest {
    @Test
    fun generatedFileLoadsFromTheModuleAssetUrl() = runTest {
        ViewsResWeb.registerRuntimeResources()
        val text = ViewsRes.file.about_resources_txt.readBytes().decodeToString()
        assertContains(text, "Birch Resources Pipeline")
    }
}
