package dev.babananick.birch.resources.gradle;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BirchResourcesGeneratorTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void scansBaseAndLocalizedStringsPluralsArraysWithPlaceholderValidation() throws IOException {
        Path root = temp.newFolder("birchResources").toPath();
        write(root.resolve("values/strings.xml"), """
                <resources>
                    <string name="welcome">Hello, %1$s! (%2$d pts)</string>
                    <plurals name="apples">
                        <item quantity="one">%1$d apple</item>
                        <item quantity="other">%1$d apples</item>
                    </plurals>
                    <string-array name="colors"><item>Red</item><item>Blue</item></string-array>
                </resources>
                """);
        write(root.resolve("values-fr/strings.xml"), """
                <resources>
                    <string name="welcome">%2$d pts pour %1$s</string>
                    <plurals name="apples">
                        <item quantity="one">%1$d pomme</item>
                        <item quantity="other">%1$d pommes</item>
                    </plurals>
                    <string-array name="colors"><item>Rouge</item><item>Bleu</item></string-array>
                </resources>
                """);
        write(root.resolve("values-fr-rCA/strings.xml"), """
                <resources><string name="welcome">%2$d pts pour %1$s, eh</string></resources>
                """);

        BirchResourcesGenerator.ScanResult scan = BirchResourcesGenerator.scan(root, "en");
        assertEquals("Hello, %1$s! (%2$d pts)", scan.strings().get("welcome").get("en"));
        assertEquals("%2$d pts pour %1$s", scan.strings().get("welcome").get("fr"));
        assertEquals("%2$d pts pour %1$s, eh", scan.strings().get("welcome").get("fr-CA"));
        assertEquals(List.of("Rouge", "Bleu"), scan.stringArrays().get("colors").get("fr"));
        assertEquals(Map.of(
                dev.babananick.birch.resources.PluralCategory.One, "%1$d apple",
                dev.babananick.birch.resources.PluralCategory.Other, "%1$d apples"),
                scan.plurals().get("apples").get("en"));
        assertEquals(List.of(), BirchResourcesGenerator.validate(scan, "en"));
    }

    @Test
    public void generatedKotlinContainsCatalogAndTypedDescriptorNamespaces() throws IOException {
        Path root = temp.newFolder("resources").toPath();
        write(root.resolve("values/strings.xml"), """
                <resources>
                    <string name="app_name">Birch</string>
                    <string name="welcome.user">Hello %1$s</string>
                    <plurals name="apples"><item quantity="other">%1$d apples</item></plurals>
                    <string-array name="colors"><item>Red</item></string-array>
                </resources>
                """);
        BirchResourcesGenerator.ScanResult scan = BirchResourcesGenerator.scan(root, "en");
        String kotlin = BirchResourcesGenerator.generateKotlin(scan, "com.example.shared.res", "Res");
        assertTrue(kotlin, kotlin.contains("package com.example.shared.res"));
        assertTrue(kotlin, kotlin.contains("public object Res"));
        assertTrue(kotlin, kotlin.contains("public val catalog: ResourceCatalog = ResourceCatalog("));
        assertTrue(kotlin, kotlin.contains("public object string"));
        assertTrue(kotlin, kotlin.contains("public val `app_name`: StringResource = StringResource(\"app_name\")"));
        assertTrue(kotlin, kotlin.contains("public val `welcome_user`: StringResource = StringResource(\"welcome.user\")"));
        assertTrue(kotlin, kotlin.contains("public object plural"));
        assertTrue(kotlin, kotlin.contains("public val `apples`: PluralResource = PluralResource(\"apples\")"));
        assertTrue(kotlin, kotlin.contains("public object stringArray"));
        assertTrue(kotlin, kotlin.contains("public val `colors`: StringArrayResource = StringArrayResource(\"colors\")"));
        assertTrue(kotlin, kotlin.contains("PluralCategory.Other to \"%1\\$d apples\""));
    }

    @Test
    public void kotlinEscapingAndAndroidEscaping() throws IOException {
        Path root = temp.newFolder("escape").toPath();
        write(root.resolve("values/strings.xml"), """
                <resources><string name="x">  Hello\\nWorld \\'x\\' &amp; "q" $safe </string></resources>
                """);
        BirchResourcesGenerator.ScanResult scan = BirchResourcesGenerator.scan(root, "en");
        String value = scan.strings().get("x").get("en");
        assertTrue(value.contains("Hello\nWorld"));
        assertTrue(value.contains("'x'"));
        assertTrue(value.contains("&"));
        String kotlin = BirchResourcesGenerator.generateKotlin(scan, "x", "Res");
        assertTrue(kotlin, kotlin.contains("\\n")); // Kotlin escape, not literal newline inside generated string
        assertTrue(kotlin, kotlin.contains("\\$safe"));
        assertTrue(kotlin, kotlin.contains("\\\""));
    }

    @Test
    public void invalidLocalizedPlaceholderSignaturesFailWithDiagnostics() throws IOException {
        Path root = temp.newFolder("invalid").toPath();
        write(root.resolve("values/strings.xml"), """
                <resources><string name="welcome">Hello %1$s %2$d</string></resources>
                """);
        write(root.resolve("values-fr/strings.xml"), """
                <resources><string name="welcome">Bonjour %1$s %2$s %3$d</string></resources>
                """);
        write(root.resolve("values-de/strings.xml"), """
                <resources><string name="welcome">Hallo %1$s</string></resources>
                """);
        BirchResourcesGenerator.ScanResult scan = BirchResourcesGenerator.scan(root, "en");
        List<String> diagnostics = BirchResourcesGenerator.validate(scan, "en");
        assertTrue(diagnostics.toString(), diagnostics.stream().anyMatch(d -> d.contains("argument 2 type mismatch")));
        assertTrue(diagnostics.toString(), diagnostics.stream().anyMatch(d -> d.contains("extra argument 3")));
        assertTrue(diagnostics.toString(), diagnostics.stream().anyMatch(d -> d.contains("missing argument 2")));
    }

    @Test
    public void invalidBasePluralSignaturesFail() throws IOException {
        Path root = temp.newFolder("invalid-base-plural").toPath();
        write(root.resolve("values/strings.xml"), """
                <resources><plurals name="apples"><item quantity="one">%1$s apple</item><item quantity="other">%1$d apples</item></plurals></resources>
                """);
        BirchResourcesGenerator.ScanResult scan = BirchResourcesGenerator.scan(root, "en");
        List<String> diagnostics = BirchResourcesGenerator.validate(scan, "en");
        assertTrue(diagnostics.toString(), diagnostics.stream().anyMatch(d -> d.contains("plural one") && d.contains("mismatch")));
    }

    @Test
    public void invalidPluralSignaturesAndConflictsFail() throws IOException {
        Path root = temp.newFolder("invalid-plural").toPath();
        write(root.resolve("values/strings.xml"), """
                <resources><plurals name="apples"><item quantity="one">%1$d apple</item><item quantity="other">%1$d apples</item></plurals></resources>
                """);
        write(root.resolve("values-fr/strings.xml"), """
                <resources><plurals name="apples"><item quantity="one">%1$s pomme</item><item quantity="other">%1$d pommes</item></plurals></resources>
                """);
        BirchResourcesGenerator.ScanResult scan = BirchResourcesGenerator.scan(root, "en");
        List<String> diagnostics = BirchResourcesGenerator.validate(scan, "en");
        assertTrue(diagnostics.toString(), diagnostics.stream().anyMatch(d -> d.contains("plural one") && d.contains("mismatch")));
    }

    @Test
    public void localeQualifierNormalizationAndUnsupportedQualifiers() {
        assertEquals("fr-CA", BirchResourcesGenerator.localeFromValuesDirectory("values-fr-rCA"));
        assertEquals("zh-TW", BirchResourcesGenerator.localeFromValuesDirectory("values-zh-rTW"));
        assertEquals("zh-Hans", BirchResourcesGenerator.localeFromValuesDirectory("values-zh-Hans"));
        assertEquals("sr-Latn", BirchResourcesGenerator.localeFromValuesDirectory("values-b+sr+Latn"));
        assertEquals("sr-Latn-RS", BirchResourcesGenerator.localeFromValuesDirectory("values-b+sr+Latn+RS"));
        assertThrows(IllegalArgumentException.class, () -> BirchResourcesGenerator.localeFromValuesDirectory("values-night"));
        assertThrows(IllegalArgumentException.class, () -> BirchResourcesGenerator.localeFromValuesDirectory("values-xhdpi"));
        assertThrows(IllegalArgumentException.class, () -> BirchResourcesGenerator.localeFromValuesDirectory("values-sw600dp"));
        assertThrows(IllegalArgumentException.class, () -> BirchResourcesGenerator.localeFromValuesDirectory("values-land"));
    }

    private static void write(Path path, String contents) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, contents, StandardCharsets.UTF_8);
    }
}
