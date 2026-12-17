package dev.babananick.birch.web

import kotlinx.browser.window
import org.w3c.dom.events.Event

private fun navigatorLanguagesJoined(): String =
    js("(typeof navigator !== 'undefined' && navigator.languages ? navigator.languages.join(',') : '')")

private fun navigatorLanguageString(): String =
    js("(typeof navigator !== 'undefined' ? (navigator.language || '') : '')")

internal actual fun readNavigatorLanguages(): List<String> =
    navigatorLanguagesJoined().split(',').filter { it.isNotBlank() }

internal actual fun readNavigatorLanguage(): String? =
    navigatorLanguageString().takeIf { it.isNotBlank() }

internal actual fun observeWindowLanguageChange(cb: (Event) -> Unit): () -> Unit {
    if (js("typeof window === 'undefined'")) return {}
    window.addEventListener("languagechange", cb)
    return { window.removeEventListener("languagechange", cb) }
}
