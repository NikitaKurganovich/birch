package dev.babananick.birch.resources.gradle

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue
import org.gradle.testkit.runner.GradleRunner
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * R4 verification: the generated ESM facade (`birch-resources.mjs` +
 * `birch-resources.d.ts`) passes `tsc --noEmit` against a strict TypeScript
 * consumer and runs correctly under Node (inlined strings, typed formatters,
 * CSS vars, image light/dark selector, fonts, files, and async locale-chunk
 * preloading). Skips when `tsc`/`node` are unavailable; override discovery
 * with `-Dbirch.tsc=<path>` and `-Dbirch.node=<path>`.
 */
class WebFacadeTypeScriptTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun webFacadePassesTscNoEmitAndNodeRuntimeCheck() {
        val tsc = resolveTool("birch.tsc", "BIRCH_TSC", "tsc", "--version")
        val node = resolveTool("birch.node", "BIRCH_NODE", "node", "--version")
        assumeTrue("tsc/node unavailable on this machine: skipping TS facade verification", tsc != null && node != null)

        val projectDir = temp.newFolder("kmp-ts").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"ts-facade\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { jvm(); js(IR) { browser() } }
            birchResources {
                packageName.set("com.example.ts.res")
                web { inlineThresholdKb.set(0) }
            }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/commonMain/birchResources")
        resources.resolve("values/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources>" +
                "<string name=\"app_name\">Birch</string>" +
                "<string name=\"welcome_message\">Hello, %1\$s! (%2\$d pts)</string>" +
                "<string name=\"implicit\">%s has %d</string>" +
                "<string name=\"plain_float\">%1\$f</string>" +
                "<string name=\"precise_float\">%1\$.2f</string>" +
                "</resources>",
        )
        resources.resolve("values-fr/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><string name=\"app_name\">Bouleau</string></resources>",
        )
        resources.resolve("values/colors.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><color name=\"brand_accent\">#3D5AFE</color></resources>",
        )
        resources.resolve("values-night/colors.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><color name=\"brand_accent\">#7C93FF</color></resources>",
        )
        resources.resolve("drawable/app_logo.svg").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"24\" height=\"24\"/>",
        )
        resources.resolve("drawable-night/app_logo.svg").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"24\" height=\"24\"/>",
        )
        for (dir in listOf("drawable-mdpi", "drawable-xhdpi", "drawable-night-mdpi", "drawable-night-xhdpi")) {
            resources.resolve("$dir/app_logo.png").apply { parent.toFile().mkdirs() }.toFile()
                .writeBytes(byteArrayOf(1, 2, 3))
        }
        resources.resolve("drawable/light_only.svg").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"24\" height=\"24\"/>",
        )
        resources.resolve("drawable-mdpi/light_only.png").apply { parent.toFile().mkdirs() }.toFile()
            .writeBytes(byteArrayOf(4, 5, 6))
        for (dir in listOf("drawable", "drawable-mdpi", "drawable-xhdpi", "drawable-night")) {
            resources.resolve("$dir/universal_dark.png").apply { parent.toFile().mkdirs() }.toFile()
                .writeBytes(byteArrayOf(7, 8, 9))
        }
        resources.resolve("font/inter_semibold.ttf").apply { parent.toFile().mkdirs() }.toFile().writeBytes(byteArrayOf(0, 1, 0, 0))
        resources.resolve("files/onboarding.json").apply { parent.toFile().mkdirs() }.toFile().writeText("{}")

        GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":generateBirchResourcesWeb")
            .build()

        val checkRoot = temp.newFolder("ts-check").toPath()
        val distribution = checkRoot.resolve("birch-resources")
        copyTree(projectDir.resolve("build/generated/birchResources/commonMain/web/birch-resources"), distribution)
        // TypeScript resolves `import ... from "./birch-resources.mjs"` against a
        // `.d.mts` twin (real apps map types via package.json "exports"; the
        // generated artifact keeps the plan's `birch-resources.d.ts` name).
        val types = distribution.resolve(BirchWebResourcesEmitter.TYPES_NAME)
        if (Files.isRegularFile(types)) {
            Files.copy(types, distribution.resolve("birch-resources.d.mts"))
        }

        checkRoot.resolve("tsconfig.json").toFile().writeText(
            """
            {
              "compilerOptions": {
                "strict": true,
                "noEmit": true,
                "target": "es2020",
                "module": "esnext",
                "moduleResolution": "bundler",
                "skipLibCheck": true
              },
              "include": ["conformance.ts"]
            }
            """.trimIndent(),
        )
        checkRoot.resolve("conformance.ts").toFile().writeText(CONFORMANCE_TS)
        checkRoot.resolve("runtime-check.mjs").toFile().writeText(RUNTIME_CHECK_MJS)

        runTool(tsc!! + listOf("--noEmit", "-p", checkRoot.resolve("tsconfig.json").toString()), "tsc --noEmit")
        val nodeOutput = runTool(node!! + listOf(checkRoot.resolve("runtime-check.mjs").toString()), "node runtime check")
        assertTrue(nodeOutput.contains("RUNTIME_OK"), nodeOutput)
    }

    private fun runTool(command: List<String>, label: String): String {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        assertTrue(code == 0, "$label failed (exit $code):\n$output")
        return output
    }

    private fun resolveTool(property: String, envVar: String, name: String, vararg versionArgs: String): List<String>? {
        val explicit = System.getenv(envVar) ?: System.getProperty(property)
        explicit?.let { path ->
            val tool = if (path.endsWith(".js")) {
                // A TypeScript compiler entry point (lib/tsc.js) runs under node.
                val node = resolveTool("birch.node", "BIRCH_NODE", "node", "--version") ?: return null
                node + path
            } else {
                listOf(path)
            }
            return tool.takeIf { runs(it + versionArgs.toList()) }
        }
        val which = ProcessBuilder("which", name).redirectErrorStream(true).start()
        val found = which.inputStream.bufferedReader().readText().trim()
        if (which.waitFor() != 0 || found.isEmpty()) return null
        return listOf(found).takeIf { runs(it + versionArgs.toList()) }
    }

    private fun runs(command: List<String>): Boolean = try {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        process.inputStream.readAllBytes() // consume
        process.waitFor() == 0
    } catch (_: Exception) {
        false
    }

    private fun copyTree(source: java.nio.file.Path, target: java.nio.file.Path) {
        Files.walk(source).use { stream ->
            for (path in stream) {
                val destination = target.resolve(source.relativize(path).toString())
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination)
                } else {
                    Files.createDirectories(destination.parent)
                    Files.copy(path, destination)
                }
            }
        }
    }

    private fun testKitClasspath(): List<File> {
        val metadata = File(System.getProperty("user.dir"), "build/pluginUnderTestMetadata/plugin-under-test-metadata.properties")
        val properties = java.util.Properties().apply { metadata.inputStream().use { load(it) } }
        val injected = properties.getProperty("implementation-classpath").orEmpty().split(File.pathSeparator).map(::File)
        val runtime = System.getProperty("java.class.path").orEmpty().split(File.pathSeparator).map(::File)
        return (injected + runtime).filter { it.exists() }.distinct()
    }
}

private const val CONFORMANCE_TS = """
import { BirchRes } from "./birch-resources/birch-resources.mjs";

// Inlined base locale renders synchronously - no fetch, 0 ms first frame.
const appName: string = BirchRes.strings.appName();
// Typed formatters are compile-time checked across all languages:
const welcome: string = BirchRes.strings.welcomeMessage("Alice", 42);
// Colors map to CSS custom properties (light/dark via the stylesheet):
const accent: string = BirchRes.colors.brandAccent;
// Images expose url / darkUrl / srcSet / darkSrcSet and light-dark selectors:
const darkLogo: string = BirchRes.images.appLogo.forDarkMode(true);
const darkSrcSet: string | null = BirchRes.images.appLogo.darkSrcSet;
const themedSrcSet: string | null = BirchRes.images.appLogo.forDarkModeSrcSet(true);
// Fonts resolve to the emitted `@font-face` families and asset URLs:
const family: string = BirchRes.fonts.interSemibold.family;
// Files map to static asset URLs:
const onboardingUrl: string = BirchRes.files["onboarding.json"];
// Float formatting defaults to 6 decimals, matching Kotlin's `formatFixed`.
const plainFloat: string = BirchRes.strings.plainFloat(1.5);
const preciseFloat: string = BirchRes.strings.preciseFloat(1.5);
// Hybrid locale metadata and the async preload contract:
const locales: readonly string[] = BirchRes.locales.inlined;
const asyncLocales: readonly string[] = BirchRes.locales.async;
async function preload(): Promise<void> {
  await BirchRes.preloadLocale("fr");
}
console.log(appName, welcome, accent, darkLogo, darkSrcSet, themedSrcSet, family, onboardingUrl, locales, asyncLocales, preload);
"""

private const val RUNTIME_CHECK_MJS = """
import assert from "node:assert";
import { BirchRes } from "./birch-resources/birch-resources.mjs";

// Inlined locale: synchronous, zero-fetch resolution.
assert.strictEqual(BirchRes.strings.appName(), "Birch");
assert.strictEqual(BirchRes.strings.welcomeMessage("Alice", 42), "Hello, Alice! (42 pts)");
// Implicit (`%s`) placeholders must render their arguments, not `NaN`.
assert.strictEqual(BirchRes.strings.implicit("Alice", 3), "Alice has 3");
assert.strictEqual(BirchRes.strings.plainFloat(1.5), "1.500000");
assert.strictEqual(BirchRes.strings.preciseFloat(1.5), "1.50");
assert.strictEqual(BirchRes.colors.brandAccent, "var(--res-color-brand-accent)");
// Every image URL (including srcSet candidates) resolves against the ESM module URL.
const distModuleUrl = new URL("./birch-resources/birch-resources.mjs", import.meta.url);
const imageUrl = (path) => new URL(path, distModuleUrl).href;
const logo = BirchRes.images.appLogo;
assert.strictEqual(logo.url, imageUrl("images/app_logo.svg"));
assert.strictEqual(logo.darkUrl, imageUrl("images/night/app_logo.svg"));
assert.strictEqual(logo.forDarkMode(false), imageUrl("images/app_logo.svg"));
assert.strictEqual(logo.forDarkMode(true), imageUrl("images/night/app_logo.svg"));
const lightSrcSet =
  imageUrl("images/app_logo-mdpi.png") + " 1x, " + imageUrl("images/app_logo-xhdpi.png") + " 2x";
const darkSrcSet =
  imageUrl("images/night/app_logo-mdpi.png") + " 1x, " + imageUrl("images/night/app_logo-xhdpi.png") + " 2x";
assert.strictEqual(logo.srcSet, lightSrcSet);
assert.strictEqual(logo.darkSrcSet, darkSrcSet);
assert.strictEqual(logo.forDarkModeSrcSet(false), lightSrcSet);
assert.strictEqual(logo.forDarkModeSrcSet(true), darkSrcSet);
// Missing dark density set falls back to the light set (and light URL).
const lightOnly = BirchRes.images.lightOnly;
assert.strictEqual(lightOnly.darkUrl, null);
assert.strictEqual(lightOnly.darkSrcSet, null);
assert.strictEqual(lightOnly.forDarkMode(true), imageUrl("images/light_only.svg"));
assert.strictEqual(lightOnly.forDarkModeSrcSet(true), imageUrl("images/light_only-mdpi.png") + " 1x");
// Universal dark asset without dark density variants returns dark URL and null srcSet in dark mode.
const universalDark = BirchRes.images.universalDark;
const universalDarkLightSrcSet =
  imageUrl("images/universal_dark-mdpi.png") + " 1x, " + imageUrl("images/universal_dark-xhdpi.png") + " 2x";
assert.strictEqual(universalDark.srcSet, universalDarkLightSrcSet);
assert.strictEqual(universalDark.darkUrl, imageUrl("images/night/universal_dark.png"));
assert.strictEqual(universalDark.darkSrcSet, null);
assert.strictEqual(universalDark.forDarkMode(true), imageUrl("images/night/universal_dark.png"));
assert.strictEqual(universalDark.forDarkModeSrcSet(false), universalDarkLightSrcSet);
assert.strictEqual(universalDark.forDarkModeSrcSet(true), null);
assert.strictEqual(BirchRes.fonts.interSemibold.family, "inter_semibold");
assert.strictEqual(BirchRes.fonts.interSemibold.url, imageUrl("fonts/inter_semibold.ttf"));
assert.strictEqual(BirchRes.files["onboarding.json"], imageUrl("com/example/ts/res/files/onboarding.json"));
assert.strictEqual(BirchRes.strings.welcomeMessage("Birch", -3.7), "Hello, Birch! (-3 pts)");
assert.deepStrictEqual(BirchRes.locales.inlined, ["en"]);
assert.deepStrictEqual(BirchRes.locales.async, ["fr"]);

console.log("RUNTIME_OK");
"""
