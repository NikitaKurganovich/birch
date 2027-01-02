@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchRoot
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.FramePulseClock
import dev.babananick.birch.core.asBirchRoot
import dev.babananick.birch.core.devtools.FrameMonitor
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.BirchThemeSync
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalBirchThemeSyncController
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLLinkElement
import org.w3c.dom.MediaQueryList
import org.w3c.dom.events.Event
import kotlin.coroutines.CoroutineContext

/**
 * Microtask-backed main-thread dispatcher for Web (`js(IR)` and `wasmJs`).
 * Dispatching snapshot apply notifications and recomposer wakeups via
 * `queueMicrotask` instead of `Dispatchers.Default` (`setTimeout`) eliminates
 * browser macrotask timer clamping between state writes and the next
 * `requestAnimationFrame`.
 */
internal object WebMicrotaskDispatcher : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) {
        scheduleMicrotask { block.run() }
    }
}

/** Frame clock driven by requestAnimationFrame (js(IR) and wasmJs). */
internal object RafFrameClock : FramePulseClock() {

    private var scheduled = false
    private var lastFrameTimeMs = -1.0

    private fun schedule() {
        if (scheduled) return
        scheduled = true
        window.requestAnimationFrame { timeMs ->
            scheduled = false
            val nanos = (timeMs * 1_000_000).toLong()
            if (lastFrameTimeMs >= 0) FrameMonitor.recordFrame(((timeMs - lastFrameTimeMs) * 1_000_000).toLong())
            lastFrameTimeMs = timeMs
            pulse(nanos)
        }
    }

    override fun onWaiterRegistered() {
        schedule()
    }
}

/**
 * Shared page-level Birch runtime for Web (`birch-web`): all mounted screens
 * share one `Recomposer`, one `RafFrameClock`, one global snapshot write observer,
 * and one `prefers-color-scheme` listener.
 */
internal object BirchWebRuntime {
    private val mutableDeviceTheme = mutableStateOf(DeviceTheme.Light)
    private val mutableDeviceLocale = mutableStateOf(readBrowserDeviceLocale())
    private var mediaQuery: MediaQueryList? = null
    private var listener: ((Event) -> Unit)? = null
    private var localeCleanup: (() -> Unit)? = null

    val deviceTheme: State<DeviceTheme>
        get() = mutableDeviceTheme

    val runtime: BirchRuntime = BirchRuntime(
        mainDispatcher = WebMicrotaskDispatcher,
        frameClock = RafFrameClock,
        deviceTheme = mutableDeviceTheme,
        deviceLocale = mutableDeviceLocale,
        onStart = { startObservers() },
        onStop = { stopObservers() },
    )

    private fun startObservers() {
        val mq = window.matchMedia("(prefers-color-scheme: dark)")
        mutableDeviceTheme.value = if (mq.matches) DeviceTheme.Dark else DeviceTheme.Light
        val cb: (Event) -> Unit = {
            mutableDeviceTheme.value = if (mq.matches) DeviceTheme.Dark else DeviceTheme.Light
        }
        mq.addEventListener("change", cb)
        mediaQuery = mq
        listener = cb

        val localeCb: (Event) -> Unit = { mutableDeviceLocale.value = readBrowserDeviceLocale() }
        localeCleanup = observeWindowLanguageChange(localeCb)
        // Re-read right after attaching so a change that landed between the
        // values above and the listener registration is not missed.
        mutableDeviceLocale.value = readBrowserDeviceLocale()
    }

    private fun stopObservers() {
        val mq = mediaQuery
        val cb = listener
        if (mq != null && cb != null) {
            mq.removeEventListener("change", cb)
        }
        val cleanup = localeCleanup
        localeCleanup = null
        if (cleanup != null) cleanup()
        mediaQuery = null
        listener = null
    }
}

private fun navigatorLanguagesJoined(): String = js(
    "(typeof navigator !== 'undefined' && navigator.languages ? navigator.languages.join(',') : '')"
)

private fun navigatorLanguageString(): String = js(
    "(typeof navigator !== 'undefined' ? (navigator.language || '') : '')"
)

private fun createAbortJs(): JsAny? = js("(typeof window !== 'undefined') ? new AbortController() : null")

private fun addLanguageChangeListenerJs(cb: (Event) -> Unit, controller: JsAny): Unit =
    js("window.addEventListener('languagechange', cb, { signal: controller.signal })")

private fun abortControllerJs(controller: JsAny): Unit = js("controller.abort()")

internal fun readNavigatorLanguages(): List<String> =
    navigatorLanguagesJoined().split(',').filter { it.isNotBlank() }

/** Subscribe to `languagechange`; returns an unsubscribe lambda. No-op when `window` is unavailable. */
internal fun observeWindowLanguageChange(cb: (Event) -> Unit): () -> Unit {
    val controller = createAbortJs() ?: return {}
    addLanguageChangeListenerJs(cb, controller)
    return { abortControllerJs(controller) }
}

internal fun readNavigatorLanguage(): String? =
    navigatorLanguageString().takeIf { it.isNotBlank() }

/** Current browser locale preference (`navigator.languages` + `navigator.language`). */
public fun currentBrowserDeviceLocale(): DeviceLocale {
    val preferred = readNavigatorLanguages().filter { it.isNotBlank() }
    val language = readNavigatorLanguage()?.takeIf { it.isNotBlank() }
    val tags = buildList {
        addAll(preferred)
        if (language != null && language !in this) add(language)
    }
    return if (tags.isEmpty()) DeviceLocale.Default else DeviceLocale(tags)
}

internal fun readBrowserDeviceLocale(): DeviceLocale = currentBrowserDeviceLocale()

private const val BASE_STYLE_ID = "birch-base-styles"
private const val BODY_STYLE_ID = "birch-body-styles"
private const val RESOURCE_STYLESHEET_ID = "birch-resources-styles"

/**
 * Links the `birch-resources` distribution stylesheet (`birch-resources.css`,
 * emitted by the Web resource exporter) into the document `<head>` —
 * **document-level, never inside a Shadow DOM root**, because browsers ignore
 * `@font-face` inside shadow roots. Linking it in `<head>` makes the emitted
 * `@font-face` declarations apply document-wide, so resource fonts render
 * correctly inside Birch shadow hosts, and the `--res-color-*` custom
 * properties resolve for native CSS consumers.
 *
 * Idempotent: an existing `#birch-resources-styles` link is reused. Call once
 * during web bootstrap (before or with `startBirchWebIn`).
 */
public fun ensureBirchResourceStyles(stylesheetUrl: String = "birch-resources/birch-resources.css") {
    if (document.getElementById(RESOURCE_STYLESHEET_ID) != null) return
    val head = document.head ?: return
    val link = document.createElement("link") as HTMLLinkElement
    link.id = RESOURCE_STYLESHEET_ID
    link.rel = "stylesheet"
    // The DOM resolves relative hrefs against the document base automatically.
    link.href = stylesheetUrl
    head.appendChild(link)
}

// Structural insets also apply to hosts that opt out of Birch's theme stylesheet.
private const val DIRECTIONAL_PADDING_CSS = """
    .birch-layout > * { --_birch-parent-rtl: 0; }
    .birch-layout:dir(rtl) > * { --_birch-parent-rtl: 1; }
    [data-birch-pad] {
        --_birch-pad-left: var(--_birch-ltr-left);
        --_birch-pad-right: var(--_birch-ltr-right);
    }
    [data-birch-pad]:dir(rtl) {
        --_birch-pad-left: var(--_birch-rtl-left);
        --_birch-pad-right: var(--_birch-rtl-right);
    }
"""

internal fun ensureDirectionalPaddingStyles(el: HTMLElement) {
    val root = el.getRootNode()
    val id = "birch-directional-padding"
    val host = when (root) {
        is org.w3c.dom.ShadowRoot -> root
        else -> el.ownerDocument?.head ?: return
    }
    if (host.querySelector("#$id") != null) return
    val style = document.createElement("style")
    style.id = id
    style.textContent = DIRECTIONAL_PADDING_CSS
    host.appendChild(style)
}

internal fun buildBirchWebBaseCss(forShadowDom: Boolean): String {
    val hostRule = if (forShadowDom) {
        """
        :host {
            display: block;
            box-sizing: border-box;
        }
        """.trimIndent() + "\n"
    } else {
        ""
    }
    return hostRule + """
        .birch-root, .birch-root *, .birch-root *::before, .birch-root *::after {
            box-sizing: border-box;
        }
        .birch-root {
            --_birch-surface: var(--birch-surface, #ffffff);
            --_birch-on-surface: var(--birch-on-surface, #1b1b1f);
            --_birch-accent: var(--birch-accent, #3d5afe);
            --_birch-on-accent: var(--birch-on-accent, #ffffff);
            --_birch-radius: var(--birch-radius, 10px);
            display: flex; flex-direction: column; width: 100%; height: 100vh;
            background: var(--_birch-surface); color: var(--_birch-on-surface);
            font-family: system-ui, -apple-system, "Segoe UI", sans-serif;
            -webkit-font-smoothing: antialiased;
        }
        @media (prefers-color-scheme: dark) {
            .birch-root {
                --_birch-surface: var(--birch-surface, #1b1d22);
                --_birch-on-surface: var(--birch-on-surface, #e5e9f0);
                --_birch-accent: var(--birch-accent, #7c93ff);
                --_birch-on-accent: var(--birch-on-accent, #10131a);
            }
        }
        .birch-root.birch-embedded {
            width: 100%; height: 100%;
        }
        .birch-root.birch-sizing-fill { width: 100%; height: 100%; }
        .birch-root.birch-sizing-intrinsic { width: 100%; height: auto; }
        .birch-root.birch-sizing-viewport { width: 100%; height: 100vh; }
        .birch-column { display: flex; flex-direction: column; }
        .birch-row { display: flex; flex-direction: row; }
        .birch-scroll { overflow-y: auto; }
        .birch-lazy-list { position: relative; }
        .birch-lazy-canvas { position: relative; flex-shrink: 0; }
        .birch-lazy-item { position: absolute; left: 0; top: 0; box-sizing: border-box; display: flex; }
        .birch-unplaced { display: none !important; }
        .birch-host { display: block; position: relative; }
        .birch-slot { display: block; position: relative; }
        .birch-text { display: block; }
        .birch-button {
            border: none; cursor: pointer; display: inline-flex; align-items: center;
            justify-content: center; font: inherit;
            background: var(--_birch-accent); color: var(--_birch-on-accent);
            border-radius: var(--_birch-radius);
            padding: 8px 16px; font-weight: 500;
            transition: filter 120ms ease, opacity 120ms ease;
        }
        .birch-button:hover:not(:disabled) { filter: brightness(1.08); }
        .birch-button:active:not(:disabled) { filter: brightness(0.92); }
        .birch-button:focus-visible { outline: 2px solid var(--_birch-accent); outline-offset: 2px; }
        .birch-button:disabled { opacity: 0.5; cursor: default; }
        .birch-checkbox, .birch-radio {
            margin: 0;
            width: 18px;
            height: 18px;
            cursor: pointer;
            accent-color: var(--_birch-accent);
        }
        .birch-switch {
            margin: 0;
            cursor: pointer;
            accent-color: var(--_birch-switch-accent, var(--_birch-accent));
        }
        .birch-switch:not(.birch-switch-native) {
            -webkit-appearance: none;
            appearance: none;
            position: relative;
            display: inline-block;
            width: 44px;
            height: 24px;
            border-radius: 9999px;
            background: rgba(128, 134, 148, 0.38);
            vertical-align: middle;
            transition: background-color 140ms ease, opacity 120ms ease;
        }
        .birch-switch:not(.birch-switch-native)::before {
            content: "";
            position: absolute;
            top: 2px;
            left: 2px;
            width: 20px;
            height: 20px;
            border-radius: 9999px;
            background: #ffffff;
            box-shadow: 0 1px 3px rgba(0, 0, 0, 0.28);
            transition: transform 140ms ease;
        }
        .birch-switch:not(.birch-switch-native):checked {
            background: var(--_birch-switch-accent, var(--_birch-accent));
        }
        .birch-switch:not(.birch-switch-native):checked::before {
            transform: translateX(20px);
        }
        .birch-switch:focus-visible,
        .birch-checkbox:focus-visible,
        .birch-radio:focus-visible {
            outline: 2px solid var(--_birch-accent);
            outline-offset: 2px;
        }
        .birch-switch:disabled,
        .birch-checkbox:disabled,
        .birch-radio:disabled {
            opacity: 0.5;
            cursor: default;
        }
        .birch-dialog,
        .birch-bottom-sheet {
            position: fixed;
            inset: 0;
            width: 100vw;
            height: 100vh;
            max-width: 100vw;
            max-height: 100vh;
            margin: 0;
            padding: 16px;
            border: none;
            background: transparent;
            color: inherit;
            overflow: hidden;
            box-sizing: border-box;
        }
        .birch-bottom-sheet {
            padding: 0;
        }
        .birch-dialog:not([open]),
        .birch-bottom-sheet:not([open]) {
            display: none;
        }
        .birch-dialog[open],
        .birch-bottom-sheet[open] {
            display: grid;
            grid-template-columns: minmax(0, 1fr);
            grid-template-rows: minmax(0, 1fr);
        }
        .birch-dialog::backdrop,
        .birch-bottom-sheet::backdrop {
            background: var(--_birch-scrim, transparent);
        }
        .birch-dialog-surface {
            display: flex;
            flex-direction: column;
            max-width: min(480px, calc(100vw - 32px));
            max-height: calc(100vh - 32px);
            overflow: auto;
            box-sizing: border-box;
        }
        .birch-bottom-sheet-surface {
            display: flex;
            flex-direction: column;
            width: 100%;
            max-width: 640px;
            max-height: 90vh;
            overflow: auto;
            align-self: end;
            justify-self: center;
            box-sizing: border-box;
        }
        .birch-popup {
            display: none;
            position: fixed;
            inset: 0;
            width: 100vw;
            height: 100vh;
            max-width: 100vw;
            max-height: 100vh;
            margin: 0;
            padding: 8px;
            border: none;
            background: transparent;
            color: inherit;
            pointer-events: none;
            overflow: visible;
            box-sizing: border-box;
        }
        .birch-popup[data-birch-open="true"] {
            display: grid;
            grid-template-columns: minmax(0, 1fr);
            grid-template-rows: minmax(0, 1fr);
        }
        .birch-popup:popover-open {
            display: grid;
            grid-template-columns: minmax(0, 1fr);
            grid-template-rows: minmax(0, 1fr);
        }
        .birch-popup-surface {
            display: flex;
            flex-direction: column;
            pointer-events: auto;
            max-width: calc(100vw - 16px);
            max-height: calc(100vh - 16px);
            overflow: auto;
            box-sizing: border-box;
        }
        .birch-spacer { flex: 0 0 auto; }
    """.trimIndent()
}

internal fun hasBirchWebBaseStyles(): Boolean = document.getElementById(BASE_STYLE_ID) != null

/**
 * Ensures Birch's neutral-modern `.birch-*` default stylesheet is installed in `<head>`.
 * When [injectGlobalBodyStyles] is `true` (standalone page hosts), also installs `:root`
 * fallback variables and global `body` margin/background rules; embedded islands pass
 * `false` to avoid mutating host page styles.
 */
public fun ensureBirchWebBaseStyles(injectGlobalBodyStyles: Boolean = false) {
    if (document.getElementById(BASE_STYLE_ID) == null) {
        val style = document.createElement("style") as HTMLElement
        style.id = BASE_STYLE_ID
        style.textContent = buildBirchWebBaseCss(forShadowDom = false)
        document.head?.appendChild(style)
    }

    if (injectGlobalBodyStyles && document.getElementById(BODY_STYLE_ID) == null) {
        val bodyStyle = document.createElement("style") as HTMLElement
        bodyStyle.id = BODY_STYLE_ID
        bodyStyle.textContent = """
            :root {
                --birch-surface: #ffffff;
                --birch-on-surface: #1b1b1f;
                --birch-accent: #3d5afe;
                --birch-on-accent: #ffffff;
                --birch-radius: 10px;
            }
            @media (prefers-color-scheme: dark) {
                :root {
                    --birch-surface: #1b1d22;
                    --birch-on-surface: #e5e9f0;
                    --birch-accent: #7c93ff;
                    --birch-on-accent: #10131a;
                }
            }
            body { margin: 0; background: var(--birch-surface); }
        """.trimIndent()
        document.head?.appendChild(bodyStyle)
    }
}

private val CSS_TOKEN_NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

internal fun cssTokenName(name: String): String =
    name.lowercase().replace(CSS_TOKEN_NON_ALNUM_REGEX, "-").trim('-')

private fun syncThemeVars(
    target: HTMLElement?,
    theme: BirchTheme,
    appliedThemeVars: MutableSet<String>,
) {
    val root = target ?: (document.documentElement as? HTMLElement) ?: return
    val vars = buildMap {
        for ((name, value) in theme.tokenValues) {
            when (value) {
                is Color -> put(cssTokenName(name), cssColor(value))
                is Dp -> put(cssTokenName(name), "${value.value}px")
                else -> {}
            }
        }
    }
    for (stale in appliedThemeVars - vars.keys) {
        root.style.removeProperty("--birch-$stale")
    }
    for ((name, value) in vars) root.style.setProperty("--birch-$name", value)
    appliedThemeVars.clear()
    appliedThemeVars.addAll(vars.keys)
}

private fun clearThemeVars(
    target: HTMLElement?,
    appliedThemeVars: MutableSet<String>,
) {
    val root = target ?: (document.documentElement as? HTMLElement) ?: return
    for (name in appliedThemeVars) {
        root.style.removeProperty("--birch-$name")
    }
    appliedThemeVars.clear()
}

/**
 * Publishes the active theme's tokens as `--birch-<name>` CSS variables on
 * [targetElement] (or `:root` when `targetElement == null`), and cleans them up
 * on disposal. When wrapped around [content], also captures any inner theme
 * provided via `CompositionLocalProvider(LocalBirchTheme provides ...)` inside
 * [content] through [LocalBirchThemeSync].
 */
@Composable
@BirchComposable
public fun ThemeCssSync(
    targetElement: HTMLElement? = null,
    content: (@Composable @BirchComposable () -> Unit)? = null,
) {
    val outerTheme = LocalBirchTheme.current
    val appliedThemeVars = remember(targetElement) { mutableSetOf<String>() }
    val lastAppliedHolder = remember(targetElement) { arrayOf<BirchTheme?>(null) }

    val onThemeResolved = remember(targetElement) {
        object : BirchThemeSync {
            override fun needsSync(theme: BirchTheme): Boolean {
                val current = lastAppliedHolder[0]
                return (theme !== BirchTheme.Empty || current == null || current === BirchTheme.Empty) &&
                    current !== theme
            }

            override fun sync(theme: BirchTheme) {
                if (needsSync(theme)) {
                    lastAppliedHolder[0] = theme
                    syncThemeVars(targetElement, theme, appliedThemeVars)
                }
            }
        }
    }

    if (content != null) {
        CompositionLocalProvider(LocalBirchThemeSyncController provides onThemeResolved) {
            content()
        }
    }

    DisposableEffect(targetElement, outerTheme) {
        onThemeResolved.sync(outerTheme)
        onDispose {}
    }

    DisposableEffect(targetElement) {
        onDispose {
            lastAppliedHolder[0] = null
            clearThemeVars(targetElement, appliedThemeVars)
        }
    }
}

/**
 * Starts a Birch composition directly inside [hostElement] on the shared [BirchWebRuntime].
 *
 * When [embedded] is `true`, `.birch-embedded` is added to [hostElement] (`height: 100%`
 * instead of `100vh`) and theme CSS variables are scoped onto [hostElement] instead of `:root`.
 */
public fun startBirchWebIn(
    hostElement: HTMLElement,
    defaultStyles: Boolean = true,
    injectGlobalBodyStyles: Boolean = false,
    embedded: Boolean = true,
    onDispose: (() -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
): BirchRoot {
    if (defaultStyles) {
        ensureBirchWebBaseStyles(injectGlobalBodyStyles = injectGlobalBodyStyles)
    }
    val factory = DomWidgetFactory(embedded = embedded).apply { this.host = hostElement }
    val cssTarget = if (embedded) hostElement else null
    val mount = BirchWebRuntime.runtime.mount(
        widgetFactory = factory,
        onDispose = onDispose,
    ) {
        if (defaultStyles) {
            ThemeCssSync(targetElement = cssTarget, content = content)
        } else {
            content()
        }
    }
    return mount.asBirchRoot()
}

/**
 * Starts a standalone full-page Birch composition into the DOM.
 */
public fun startBirchWeb(
    containerId: String = "birch-root",
    defaultStyles: Boolean = true,
    content: @Composable @BirchComposable () -> Unit,
): BirchRoot {
    if (document.querySelectorAll("meta[name=viewport]").length == 0) {
        document.head?.appendChild(
            (document.createElement("meta") as HTMLElement).apply {
                setAttribute("name", "viewport")
                setAttribute("content", "width=device-width, initial-scale=1, viewport-fit=cover")
            },
        )
    }
    val host = document.createElement("div") as HTMLElement
    val mount = document.getElementById(containerId) as? HTMLElement ?: document.body
        ?: error("startBirchWeb: no element with id '$containerId' and no document.body")
    mount.appendChild(host)
    return startBirchWebIn(
        hostElement = host,
        defaultStyles = defaultStyles,
        injectGlobalBodyStyles = defaultStyles,
        embedded = false,
        onDispose = { host.parentNode?.removeChild(host) },
        content = content,
    )
}
