package dev.babananick.birch.resources.gradle;

import static org.junit.Assert.*;

import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.Test;

public class BirchResourcesPluginTest {
    @Test
    public void registersCacheableTaskAndDslDefaults() {
        Project project = ProjectBuilder.builder().withName("shared-ui").build();
        project.setGroup("com.example");
        project.getPluginManager().apply("dev.babananick.birch.resources");

        assertNotNull(project.getExtensions().findByName("birchResources"));
        assertNotNull(project.getTasks().findByName("generateBirchResources"));
        BirchResourcesExtension extension = project.getExtensions().getByType(BirchResourcesExtension.class);
        assertEquals("Res", extension.getObjectName().get());
        assertEquals("commonMain", extension.getSourceSet().get());
        assertEquals("en", extension.getFallbackLocale().get());
        assertEquals("public", extension.getVisibility().get());
        assertEquals("com.example.shared.ui.resources", extension.getPackageName().get());
    }

    @Test
    public void runsGenerationForProjectWithoutResources() {
        Project project = ProjectBuilder.builder().build();
        project.getPluginManager().apply("dev.babananick.birch.resources");
        BirchResourcesExtension extension = project.getExtensions().getByType(BirchResourcesExtension.class);
        extension.getPackageName().set("com.example.res");
        GenerateBirchResourcesTask task = (GenerateBirchResourcesTask) project.getTasks().getByName("generateBirchResources");
        try {
            task.generate();
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        // No `birchResources` directory scans to empty; generated `Res` still emitted.
    }
}
