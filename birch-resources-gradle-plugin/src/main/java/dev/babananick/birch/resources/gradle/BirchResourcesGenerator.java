package dev.babananick.birch.resources.gradle;

import dev.babananick.birch.resources.PlaceholderAstKt;
import dev.babananick.birch.resources.PluralCategory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Pure JVM Stage 1 scanner + Kotlin emitter; Gradle wiring lives in {@link BirchResourcesPlugin}. */
public final class BirchResourcesGenerator {
    private BirchResourcesGenerator() { }

    public record ScanResult(
            Map<String, Map<String, String>> strings,
            Map<String, Map<String, Map<PluralCategory, String>>> plurals,
            Map<String, Map<String, List<String>>> stringArrays) {
        public static ScanResult empty() {
            return new ScanResult(new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        }
    }

    public static ScanResult scan(Path resourceRoot) {
        return scan(resourceRoot, "en");
    }

    public static ScanResult scan(Path resourceRoot, String fallbackLocale) {
        ScanResult result = ScanResult.empty();
        if (resourceRoot == null || !Files.isDirectory(resourceRoot)) return result;

        List<Path> valueDirs;
        try (var stream = Files.list(resourceRoot)) {
            valueDirs = stream.filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().equals("values")
                            || p.getFileName().toString().startsWith("values-"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        for (Path valueDir : valueDirs) {
            String directoryName = valueDir.getFileName().toString();
            String locale = directoryName.equals("values") ? fallbackLocale : localeFromValuesDirectory(directoryName);
            Path stringsXml = valueDir.resolve("strings.xml");
            if (!Files.isRegularFile(stringsXml)) continue;
            Element resources = readResourcesRoot(stringsXml);
            readStrings(resources, locale, result);
            readPlurals(resources, locale, result);
            readStringArrays(resources, locale, result);
        }
        return result;
    }

    public static List<String> validate(ScanResult scanResult, String fallbackLocale) {
        List<String> diagnostics = new ArrayList<>();

        for (var resourceEntry : scanResult.strings.entrySet()) {
            String key = resourceEntry.getKey();
            Map<String, String> translations = resourceEntry.getValue();
            String base = translations.get(fallbackLocale);
            if (base == null) continue;
            for (var localized : translations.entrySet()) {
                if (localized.getKey().equals(fallbackLocale)) continue;
                diagnostics.addAll(PlaceholderAstKt.validatePlaceholderCompatibility(
                        base,
                        localized.getValue(),
                        key + " [" + localized.getKey() + "]"));
            }
        }

        for (var resourceEntry : scanResult.plurals.entrySet()) {
            String key = resourceEntry.getKey();
            Map<String, Map<PluralCategory, String>> translations = resourceEntry.getValue();
            Map<PluralCategory, String> base = translations.get(fallbackLocale);
            if (base == null) continue;
            String keyPrefix = key + " [" + fallbackLocale + "]";
            if (!base.containsKey(PluralCategory.Other)) {
                diagnostics.add(keyPrefix + ": missing required 'other' plural");
            }
            String baseOther = base.get(PluralCategory.Other);
            if (baseOther == null) baseOther = base.values().stream().findFirst().orElse(null);
            if (baseOther == null) continue;

            for (var category : base.entrySet()) {
                if (category.getKey() == PluralCategory.Other) continue;
                diagnostics.addAll(PlaceholderAstKt.validatePlaceholderCompatibility(
                        baseOther,
                        category.getValue(),
                        key + " [" + fallbackLocale + "] plural " + category.getKey().name().toLowerCase(Locale.ROOT)));
            }

            for (var localized : translations.entrySet()) {
                if (localized.getKey().equals(fallbackLocale)) continue;
                Map<PluralCategory, String> categories = localized.getValue();
                if (!categories.containsKey(PluralCategory.Other)) {
                    diagnostics.add(key + " [" + localized.getKey() + "]: missing required 'other' plural");
                }
                for (var category : categories.entrySet()) {
                    String baseTemplate = base.getOrDefault(category.getKey(), baseOther);
                    diagnostics.addAll(PlaceholderAstKt.validatePlaceholderCompatibility(
                            baseTemplate,
                            category.getValue(),
                            key + " [" + localized.getKey() + "] plural " + category.getKey().name().toLowerCase(Locale.ROOT)));
                }
            }
            // Validate non-other base categories against themselves only when no localization overrides them;
            // their signatures are checked against base `other` by generated CLDR authoring rules.
        }
        return diagnostics;
    }

    public static String generateKotlin(
            ScanResult scanResult,
            String packageName,
            String objectName) {
        return generateKotlin(scanResult, packageName, objectName, "public");
    }

    public static String generateKotlin(
            ScanResult scanResult,
            String packageName,
            String objectName,
            String visibility) {
        StringBuilder out = new StringBuilder();
        out.append("package ").append(packageName).append("\n\n");
        out.append("import dev.babananick.birch.resources.PluralCategory\n");
        out.append("import dev.babananick.birch.resources.PluralResource\n");
        out.append("import dev.babananick.birch.resources.ResourceCatalog\n");
        out.append("import dev.babananick.birch.resources.StringArrayResource\n");
        out.append("import dev.babananick.birch.resources.StringResource\n\n");
        out.append("// GENERATED by dev.babananick.birch.resources; DO NOT EDIT.\n");
        out.append(visibility).append(" object ").append(objectName).append(" {\n");
        out.append("    ").append(visibility).append(" val catalog: ResourceCatalog = ResourceCatalog(\n");

        appendStringsCatalog(out, scanResult.strings, "        ", "strings");
        appendPluralsCatalog(out, scanResult.plurals, "        ", "plurals");
        appendStringArraysCatalog(out, scanResult.stringArrays, "        ", "stringArrays");

        out.append("    )\n\n");
        appendDescriptors(out, "string", "StringResource", scanResult.strings.keySet(), visibility);
        appendDescriptors(out, "plural", "PluralResource", scanResult.plurals.keySet(), visibility);
        appendDescriptors(out, "stringArray", "StringArrayResource", scanResult.stringArrays.keySet(), visibility);
        out.append("}\n");
        return out.toString();
    }

    public static Path writeKotlin(
            ScanResult scanResult,
            Path outputDirectory,
            String packageName,
            String objectName) throws IOException {
        Path outputFile = outputDirectory.resolve(objectName + ".kt");
        Files.createDirectories(outputDirectory);
        Files.writeString(outputFile, generateKotlin(scanResult, packageName, objectName), StandardCharsets.UTF_8);
        return outputFile;
    }

    // ---------- XML ----------

    private static Element readResourcesRoot(Path path) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            Document document = factory.newDocumentBuilder().parse(path.toFile());
            Element root = document.getDocumentElement();
            if (root == null || !root.getTagName().equals("resources")) {
                throw new IllegalArgumentException("Expected <resources> root in " + path);
            }
            return root;
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not parse " + path + ": " + e.getMessage(), e);
        }
    }

    private static void readStrings(Element resources, String locale, ScanResult result) {
        for (Element element : directChildren(resources, "string")) {
            String key = requiredName(element);
            String value = unescapeAndroid(extractText(element)).trim();
            putString(result.strings.computeIfAbsent(key, k -> new LinkedHashMap<>()), key, locale, value);
        }
    }

    private static void readPlurals(Element resources, String locale, ScanResult result) {
        for (Element element : directChildren(resources, "plurals")) {
            String key = requiredName(element);
            Map<PluralCategory, String> categories = result.plurals
                    .computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .computeIfAbsent(locale, k -> new EnumMap<>(PluralCategory.class));
            for (Element item : directChildren(element, "item")) {
                String quantity = item.getAttribute("quantity");
                PluralCategory category = pluralCategory(quantity, key);
                if (categories.containsKey(category)) throw new IllegalArgumentException("Duplicate plural category " + quantity + " for " + key + " in " + locale);
                categories.put(category, unescapeAndroid(extractText(item)).trim());
            }
        }
    }

    private static void readStringArrays(Element resources, String locale, ScanResult result) {
        for (Element element : directChildren(resources, "string-array")) {
            String key = requiredName(element);
            Map<String, List<String>> byLocale = result.stringArrays.computeIfAbsent(key, k -> new LinkedHashMap<>());
            if (byLocale.containsKey(locale)) throw new IllegalArgumentException("Duplicate string-array " + key + " for locale " + locale);
            List<String> values = new ArrayList<>();
            for (Element item : directChildren(element, "item")) values.add(unescapeAndroid(extractText(item)).trim());
            byLocale.put(locale, List.copyOf(values));
        }
    }

    private static PluralCategory pluralCategory(String quantity, String key) {
        return switch (quantity) {
            case "zero" -> PluralCategory.Zero;
            case "one" -> PluralCategory.One;
            case "two" -> PluralCategory.Two;
            case "few" -> PluralCategory.Few;
            case "many" -> PluralCategory.Many;
            case "other" -> PluralCategory.Other;
            default -> throw new IllegalArgumentException("Unknown plural quantity '" + quantity + "' for " + key);
        };
    }

    private static List<Element> directChildren(Element parent, String tagName) {
        List<Element> children = new ArrayList<>();
        Node node = parent.getFirstChild();
        while (node != null) {
            if (node instanceof Element element && element.getTagName().equals(tagName)) children.add(element);
            node = node.getNextSibling();
        }
        return children;
    }

    private static String requiredName(Element element) {
        String name = element.getAttribute("name").trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Missing name attribute on <" + element.getTagName() + ">");
        return name;
    }

    private static String extractText(Element element) {
        StringBuilder text = new StringBuilder();
        Node node = element.getFirstChild();
        while (node != null) {
            text.append(textForNode(node));
            node = node.getNextSibling();
        }
        return text.toString();
    }

    private static String textForNode(Node node) {
        if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE) return node.getNodeValue();
        if (node instanceof Element) return extractText((Element) node); // baseline: nested inline markup contributes text
        return "";
    }

    private static String unescapeAndroid(String value) {
        String result = value
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\'", "'")
                .replace("\\\"", "\"")
                .replace("\\@", "@")
                .replace("\\?", "?")
                .replace("\\ ", " ")
                .replace("\\\\", "\\");
        if (result.startsWith("\"") && result.endsWith("\"") && result.length() >= 2) {
            result = result.substring(1, result.length() - 1);
        }
        return result;
    }

    private static void putString(Map<String, String> target, String key, String locale, String value) {
        if (target.containsKey(locale)) throw new IllegalArgumentException("Duplicate string " + key + " for locale " + locale);
        target.put(locale, value);
    }

    // ---------- Locale qualifiers ----------

    static String localeFromValuesDirectory(String directoryName) {
        String suffix = directoryName.substring("values-".length());
        if (suffix.isEmpty()) throw unsupportedQualifier(directoryName);
        if (suffix.startsWith("b+") || suffix.startsWith("B+")) return bcp47FromAndroidB(suffix.substring(2), directoryName);
        if (suffix.contains("+")) throw unsupportedQualifier(directoryName);

        String[] parts = suffix.split("-");
        if (parts.length == 0 || parts[0].isEmpty()) throw unsupportedQualifier(directoryName);
        rejectUnsupportedLeadingQualifier(parts[0], directoryName);
        StringBuilder tag = new StringBuilder(parts[0].toLowerCase(Locale.ROOT));
        boolean scriptSeen = false;
        boolean regionSeen = false;
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i];
            if (!scriptSeen && !regionSeen && part.length() == 4 && part.chars().allMatch(Character::isLetter)) {
                tag.append('-').append(Character.toUpperCase(part.charAt(0))).append(part.substring(1).toLowerCase(Locale.ROOT));
                scriptSeen = true;
            } else if (!regionSeen && part.length() == 2 && part.chars().allMatch(Character::isLetter)) {
                tag.append('-').append(part.toUpperCase(Locale.ROOT));
                regionSeen = true;
            } else if (!regionSeen && part.length() == 3 && part.chars().allMatch(Character::isDigit)) {
                tag.append('-').append(part);
                regionSeen = true;
            } else if (!regionSeen && part.length() == 3 && part.charAt(0) == 'r'
                    && part.substring(1).chars().allMatch(Character::isLetter)) {
                tag.append('-').append(part.substring(1).toUpperCase(Locale.ROOT));
                regionSeen = true;
            } else {
                throw unsupportedQualifier(directoryName); // night, density, land, sw600dp, ... not silently misrouted
            }
        }
        return tag.toString();
    }

    private static void rejectUnsupportedLeadingQualifier(String part, String directoryName) {
        String normalized = part.toLowerCase(Locale.ROOT);
        if (normalized.equals("night") || normalized.equals("notnight")
                || normalized.equals("land") || normalized.equals("port")
                || normalized.equals("mdpi") || normalized.equals("hdpi")
                || normalized.equals("xhdpi") || normalized.equals("xxhdpi")
                || normalized.equals("xxxhdpi") || normalized.equals("nodpi")
                || normalized.equals("tvdpi") || normalized.equals("anydpi")
                || normalized.equals("small") || normalized.equals("normal")
                || normalized.equals("large") || normalized.equals("xlarge")
                || normalized.matches("(sw|w|h)\\d+(dp|px)")
                || normalized.startsWith("sw") && normalized.endsWith("dp")) {
            throw unsupportedQualifier(directoryName);
        }
    }

    private static String bcp47FromAndroidB(String rest, String directoryName) {
        String[] parts = rest.split("\\+");
        if (parts.length == 0 || parts[0].isEmpty()) throw unsupportedQualifier(directoryName);
        StringBuilder tag = new StringBuilder(parts[0].toLowerCase(Locale.ROOT));
        boolean scriptSeen = false;
        boolean regionSeen = false;
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i];
            if (!scriptSeen && !regionSeen && part.length() == 4 && part.chars().allMatch(Character::isLetter)) {
                tag.append('-').append(Character.toUpperCase(part.charAt(0))).append(part.substring(1).toLowerCase(Locale.ROOT));
                scriptSeen = true;
            } else if (!regionSeen && part.length() == 2 && part.chars().allMatch(Character::isLetter)) {
                tag.append('-').append(part.toUpperCase(Locale.ROOT));
                regionSeen = true;
            } else if (!regionSeen && part.length() == 3 && part.chars().allMatch(Character::isDigit)) {
                tag.append('-').append(part);
                regionSeen = true;
            } else {
                throw unsupportedQualifier(directoryName);
            }
        }
        return tag.toString();
    }

    private static IllegalArgumentException unsupportedQualifier(String directoryName) {
        return new IllegalArgumentException("Unsupported Android/resource qualifier on directory '" + directoryName + "' (v1 supports locale only)");
    }

    // ---------- Kotlin emission ----------

    private static void appendStringsCatalog(StringBuilder out, Map<String, Map<String, String>> values, String indent, String argumentName) {
        out.append(indent).append(argumentName).append(" = ");
        if (values.isEmpty()) { out.append("emptyMap(),\n"); return; }
        out.append("mapOf(\n");
        for (var resource : values.entrySet()) {
            out.append(indent).append("    ").append(kt(resource.getKey())).append(" to mapOf(\n");
            for (var localized : resource.getValue().entrySet()) {
                out.append(indent).append("        ").append(kt(localized.getKey())).append(" to ").append(kt(localized.getValue())).append(",\n");
            }
            out.append(indent).append("    ),\n");
        }
        out.append(indent).append("),\n");
    }

    private static void appendPluralsCatalog(
            StringBuilder out,
            Map<String, Map<String, Map<PluralCategory, String>>> values,
            String indent,
            String argumentName) {
        out.append(indent).append(argumentName).append(" = ");
        if (values.isEmpty()) { out.append("emptyMap(),\n"); return; }
        out.append("mapOf(\n");
        for (var resource : values.entrySet()) {
            out.append(indent).append("    ").append(kt(resource.getKey())).append(" to mapOf(\n");
            for (var localized : resource.getValue().entrySet()) {
                out.append(indent).append("        ").append(kt(localized.getKey())).append(" to mapOf(\n");
                for (var category : localized.getValue().entrySet()) {
                    out.append(indent).append("            PluralCategory.").append(category.getKey().name())
                            .append(" to ").append(kt(category.getValue())).append(",\n");
                }
                out.append(indent).append("        ),\n");
            }
            out.append(indent).append("    ),\n");
        }
        out.append(indent).append("),\n");
    }

    private static void appendStringArraysCatalog(StringBuilder out, Map<String, Map<String, List<String>>> values, String indent, String argumentName) {
        out.append(indent).append(argumentName).append(" = ");
        if (values.isEmpty()) { out.append("emptyMap(),\n"); return; }
        out.append("mapOf(\n");
        for (var resource : values.entrySet()) {
            out.append(indent).append("    ").append(kt(resource.getKey())).append(" to mapOf(\n");
            for (var localized : resource.getValue().entrySet()) {
                out.append(indent).append("        ").append(kt(localized.getKey())).append(" to listOf(");
                boolean first = true;
                for (String item : localized.getValue()) {
                    if (!first) out.append(", ");
                    first = false;
                    out.append(kt(item));
                }
                out.append("),\n");
            }
            out.append(indent).append("    ),\n");
        }
        out.append(indent).append("),\n");
    }

    private static void appendDescriptors(
            StringBuilder out,
            String objectName,
            String typeName,
            Iterable<String> keys,
            String visibility) {
        out.append("    ").append(visibility).append(" object ").append(objectName).append(" {\n");
        List<String> sortedKeys = new ArrayList<>();
        keys.forEach(sortedKeys::add);
        sortedKeys.sort(String::compareTo);
        List<String> usedIdentifiers = new ArrayList<>();
        for (String key : sortedKeys) {
            String identifier = kotlinIdentifier(key);
            if (usedIdentifiers.contains(identifier)) throw new IllegalArgumentException("Kotlin identifier collision for resource key " + key + " -> " + identifier);
            usedIdentifiers.add(identifier);
            out.append("        ").append(visibility).append(" val ").append(identifier).append(": ").append(typeName)
                    .append(" = ").append(typeName).append("(").append(kt(key)).append(")\n");
        }
        out.append("    }\n\n");
    }

    private static String kotlinIdentifier(String key) {
        String candidate = key.replaceAll("[^A-Za-z0-9_]", "_");
        if (candidate.isEmpty()) candidate = "_";
        if (Character.isDigit(candidate.charAt(0))) candidate = "_" + candidate;
        return '`' + candidate + '`';
    }

    private static String kt(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '$' -> out.append("\\$");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                default -> out.append(c);
            }
        }
        return out.append('"').toString();
    }
}
