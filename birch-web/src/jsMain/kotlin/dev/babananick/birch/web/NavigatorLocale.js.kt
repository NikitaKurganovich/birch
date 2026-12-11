package dev.babananick.birch.web

import kotlinx.browser.window

internal actual fun readNavigatorLanguages(): List<String> =
    window.navigator.languages.toList()

internal actual fun readNavigatorLanguage(): String? =
    window.navigator.language.takeIf { it.isNotBlank() }
