package dev.babananick.birch.resources.gradle

import java.nio.file.Path
import org.w3c.dom.Element
import org.w3c.dom.Node

/** Hardened XML helpers shared by the string and asset scanners. */
internal object XmlResources {
    private val builderLocal: ThreadLocal<javax.xml.parsers.DocumentBuilder> = ThreadLocal.withInitial {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        factory.isXIncludeAware = false
        factory.isExpandEntityReferences = false
        factory.newDocumentBuilder()
    }

    /** Parses [path] and returns the `<resources>` root; doctype/entities are rejected. */
    fun readResourcesRoot(path: Path): Element {
        try {
            val builder = builderLocal.get()
            builder.reset()
            val document = builder.parse(path.toFile())
            val root = document.documentElement ?: throw IllegalArgumentException("Missing root")
            require(root.tagName == "resources") { "Expected <resources> root in $path" }
            return root
        } catch (e: org.xml.sax.SAXParseException) {
            throw IllegalArgumentException(
                "Could not parse $path at line ${e.lineNumber}, column ${e.columnNumber}: ${e.message}",
                e,
            )
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not parse $path: ${e.message}", e)
        }
    }
}

/** Direct `<tagName>` children of [parent] (ignores nested wrappers). */
internal fun Element.directChildren(tagName: String): List<Element> {
    val children = mutableListOf<Element>()
    var node = firstChild
    while (node != null) {
        if (node is Element && node.tagName == tagName) children += node
        node = node.nextSibling
    }
    return children
}

/** Trimmed `name` attribute; throws when missing/blank. */
internal fun Element.requiredName(): String {
    val name = getAttribute("name").trim()
    require(name.isNotEmpty()) { "Missing name attribute on <${tagName}>" }
    return name
}

/** Concatenated text content; nested inline markup contributes its text. */
internal fun Element.textContentOrNull(): String {
    val text = StringBuilder()
    var node = firstChild
    while (node != null) {
        when (node.nodeType) {
            Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> text.append(node.nodeValue)
            Node.ELEMENT_NODE -> text.append((node as Element).textContentOrNull())
            else -> {}
        }
        node = node.nextSibling
    }
    return text.toString()
}
