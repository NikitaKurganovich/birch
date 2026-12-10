@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.web

private fun navigatorLanguagesJoined(): String = js("(navigator.languages || []).join(',')")

private fun navigatorLanguageString(): String = js("navigator.language || ''")

internal actual fun readNavigatorLanguages(): List<String> =
    navigatorLanguagesJoined().split(',').filter { it.isNotBlank() }

internal actual fun readNavigatorLanguage(): String? =
    navigatorLanguageString().takeIf { it.isNotBlank() }
