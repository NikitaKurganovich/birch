@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.web

import org.w3c.dom.events.Event

private fun navigatorLanguagesJoined(): String = js(
    "(typeof navigator !== 'undefined' && navigator.languages ? navigator.languages.join(',') : '')"
)

private fun navigatorLanguageString(): String = js(
    "(typeof navigator !== 'undefined' ? (navigator.language || '') : '')"
)

internal actual fun readNavigatorLanguages(): List<String> =
    navigatorLanguagesJoined().split(',').filter { it.isNotBlank() }

internal actual fun readNavigatorLanguage(): String? =
    navigatorLanguageString().takeIf { it.isNotBlank() }

private fun createAbortJs(): JsAny? = js("(typeof window !== 'undefined') ? new AbortController() : null")

private fun addLanguageChangeListenerJs(cb: (Event) -> Unit, controller: JsAny): Unit =
    js("window.addEventListener('languagechange', cb, { signal: controller.signal })")

private fun abortControllerJs(controller: JsAny): Unit = js("controller.abort()")

internal actual fun observeWindowLanguageChange(cb: (Event) -> Unit): () -> Unit {
    val controller = createAbortJs() ?: return {}
    addLanguageChangeListenerJs(cb, controller)
    return { abortControllerJs(controller) }
}
