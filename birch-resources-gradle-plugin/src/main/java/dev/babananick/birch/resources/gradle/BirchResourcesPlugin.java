package dev.babananick.birch.resources.gradle;

import javax.inject.Inject;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.tasks.TaskProvider;

/** Gradle plugin `dev.babananick.birch.resources`; baseline KMP `commonMain` + Android `strings.xml`. */
public final class BirchResourcesPlugin implements Plugin<Project> {
    @Inject
    public BirchResourcesPlugin() { }

    @Override
    public void apply(Project project) {
        BirchResourcesExtension extension = project.getExtensions().create("birchResources", BirchResourcesExtension.class);
        extension.getPackageName().convention(defaultPackageName(project));
        extension.getObjectName().convention("Res");
        extension.getSourceSet().convention("commonMain");
        extension.getFallbackLocale().convention("en");
        extension.getVisibility().convention("public");

        TaskProvider<GenerateBirchResourcesTask> generate = project.getTasks().register(
                "generateBirchResources",
                GenerateBirchResourcesTask.class,
                task -> {
                    task.setGroup("birch resources");
                    task.setDescription("Generate Birch localized Res catalog + descriptors from src/<sourceSet>/birchResources/values*.");
                    task.getInputDir().set(extension.getSourceSet().map(sourceSet ->
                            project.getLayout().getProjectDirectory().dir("src/" + sourceSet + "/birchResources")));
                    task.getOutputDir().set(extension.getSourceSet().map(sourceSet ->
                            project.getLayout().getBuildDirectory().dir("generated/birchResources/" + sourceSet + "/kotlin").get()));
                    task.getPackageName().set(extension.getPackageName());
                    task.getObjectName().set(extension.getObjectName());
                    task.getFallbackLocale().set(extension.getFallbackLocale());
                    task.getVisibility().set(extension.getVisibility());
                });

        project.getPlugins().withId("org.jetbrains.kotlin.multiplatform", plugin -> {
            Object kotlin = project.getExtensions().getByName("kotlin");
            // Reflective source-dir registration keeps this baseline isolated from KGP API/version details;
            // generated sources are also safe to add explicitly in consumers. Full KGP transport is a later chunk.
            project.afterEvaluate(p -> {
                try {
                    Object sourceSets = kotlin.getClass().getMethod("getSourceSets").invoke(kotlin);
                    if (sourceSets instanceof org.gradle.api.NamedDomainObjectContainer<?> container) {
                        Object commonMain = container.getByName("commonMain");
                        Object kotlinSources = commonMain.getClass().getMethod("getKotlin").invoke(commonMain);
                        kotlinSources.getClass().getMethod("srcDir", Object.class).invoke(kotlinSources, generate);
                    }
                } catch (ReflectiveOperationException e) {
                    project.getLogger().warn("Birch resources generated source registration skipped: " + e.getMessage());
                }
            });
        });
    }

    private static String defaultPackageName(Project project) {
        String group = project.getGroup() == null ? "" : project.getGroup().toString().trim();
        String module = project.getName().replace('-', '.');
        String prefix = group.isEmpty() ? module : group + "." + module;
        return prefix + ".resources";
    }
}
