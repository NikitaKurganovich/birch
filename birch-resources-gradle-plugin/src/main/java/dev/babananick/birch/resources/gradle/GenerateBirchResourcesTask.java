package dev.babananick.birch.resources.gradle;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

@CacheableTask
public abstract class GenerateBirchResourcesTask extends DefaultTask {
    @InputDirectory
    @Optional
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getInputDir();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDir();

    @Input public abstract Property<String> getPackageName();
    @Input public abstract Property<String> getObjectName();
    @Input public abstract Property<String> getFallbackLocale();
    @Input public abstract Property<String> getVisibility();

    @TaskAction
    public void generate() throws IOException {
        Path input = getInputDir().isPresent() ? getInputDir().getAsFile().get().toPath() : null;
        BirchResourcesGenerator.ScanResult scan = BirchResourcesGenerator.scan(input, getFallbackLocale().get());
        List<String> diagnostics = BirchResourcesGenerator.validate(scan, getFallbackLocale().get());
        if (!diagnostics.isEmpty()) {
            throw new GradleException(
                    "Birch resource validation failed:\n - " + String.join("\n - ", diagnostics));
        }
        Path output = getOutputDir().getAsFile().get().toPath();
        if (Files.isDirectory(output)) {
            try (var stream = Files.list(output)) {
                for (Path stale : stream.filter(p -> p.getFileName().toString().endsWith(".kt")).toList()) {
                    Files.deleteIfExists(stale); // our output dir; generated `<objectName>.kt` replacement
                }
            }
        }
        Path outputFile = output.resolve(getObjectName().get() + ".kt");
        Files.createDirectories(output);
        String source = BirchResourcesGenerator.generateKotlin(
                scan,
                getPackageName().get(),
                getObjectName().get(),
                getVisibility().get());
        Files.writeString(outputFile, source, StandardCharsets.UTF_8);
    }
}
