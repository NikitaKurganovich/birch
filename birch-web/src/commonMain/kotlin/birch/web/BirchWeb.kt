package birch.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import birch.core.BirchComposable
import birch.core.BirchComposition
import birch.core.BirchRoot
import birch.core.FramePulseClock
import birch.core.devtools.FrameMonitor
import birch.core.style.BirchTheme
import birch.core.style.DeviceTheme
import birch.core.style.LocalBirchTheme
import birch.core.style.LocalBirchThemeSync
import birch.core.ui.Color
import birch.core.ui.Dp
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.Dispatchers
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event

/** Frame clock driven by requestAnimationFrame (js(IR) and wasmJs). */
internal object RafFrameClock : FramePulseClock() {

    // DevTools (ROADMAP D1): one rAF per display frame, all waiters resumed from it,
    // and the inter-frame delta recorded for FrameMonitor.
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

    // Waiter list + cancellation cleanup are inherited from [FramePulseClock];
    // this side only guarantees an rAF is in flight for the registered waiter.
    // `scheduled` guards against duplicate requests.
    override fun onWaiterRegistered() {
        schedule()
    }
}

private const val BASE_STYLE_ID = "birch-base-styles"
private const val BODY_STYLE_ID = "birch-body-styles"

/**
 * Ensures Birch's neutral-modern `.birch-*` default stylesheet and `--birch-*`
 * theme variables are installed in `<head>`. When [injectGlobalBodyStyles] is
 * `true` (standalone page hosts), also installs global `body` margin/background
 * rules; embedded islands pass `false` to avoid mutating host page styles.
 */
public fun ensureBirchWebBaseStyles(injectGlobalBodyStyles: Boolean = false) {
    if (document.getElementById(BASE_STYLE_ID) == null) {
        val style = document.createElement("style") as HTMLElement
        style.id = BASE_STYLE_ID
        style.textContent = """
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
            .birch-root, .birch-root *, .birch-root *::before, .birch-root *::after {
                box-sizing: border-box;
            }
            .birch-root {
                display: flex; flex-direction: column; width: 100%; height: 100vh;
                background: var(--birch-surface); color: var(--birch-on-surface);
                font-family: system-ui, -apple-system, "Segoe UI", sans-serif;
                -webkit-font-smoothing: antialiased;
            }
            .birch-root.birch-embedded {
                width: 100%; height: 100%;
            }
            .birch-column { display: flex; flex-direction: column; }
            .birch-row { display: flex; flex-direction: row; }
            .birch-scroll { overflow-y: auto; }
            .birch-lazy-list { position: relative; }
            .birch-lazy-canvas { position: relative; flex-shrink: 0; }
            .birch-lazy-item { position: absolute; left: 0; top: 0; box-sizing: border-box; display: flex; }
            .birch-host { display: block; position: relative; }
            /* Overlay children are placed by the Box sync (single-cell grid). */
            .birch-text { display: block; }
            .birch-button {
                border: none; cursor: pointer; display: inline-flex; align-items: center;
                justify-content: center; font: inherit;
                background: var(--birch-accent); color: var(--birch-on-accent);
                border-radius: var(--birch-radius);
                padding: 8px 16px; font-weight: 500;
                transition: filter 120ms ease, opacity 120ms ease;
            }
            .birch-button:hover:not(:disabled) { filter: brightness(1.08); }
            .birch-button:active:not(:disabled) { filter: brightness(0.92); }
            .birch-button:focus-visible { outline: 2px solid var(--birch-accent); outline-offset: 2px; }
            .birch-button:disabled { opacity: 0.5; cursor: default; }
            .birch-spacer { flex: 0 0 auto; }
        """.trimIndent()
        document.head?.appendChild(style)
    }

    if (injectGlobalBodyStyles && document.getElementById(BODY_STYLE_ID) == null) {
        val bodyStyle = document.createElement("style") as HTMLElement
        bodyStyle.id = BODY_STYLE_ID
        bodyStyle.textContent = "body { margin: 0; background: var(--birch-surface); }"
        document.head?.appendChild(bodyStyle)
    }
}

private fun cssTokenName(name: String): String =
    name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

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
    // Drop variables a previous theme set that the current one no longer declares.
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
    val latestThemeHolder = remember(targetElement) { arrayOf(outerTheme) }
    latestThemeHolder[0] = outerTheme

    val onThemeResolved = remember(targetElement) {
        { resolved: BirchTheme ->
            if (resolved !== BirchTheme.Empty || latestThemeHolder[0] === BirchTheme.Empty) {
                latestThemeHolder[0] = resolved
            }
        }
    }

    if (content != null) {
        CompositionLocalProvider(LocalBirchThemeSync provides onThemeResolved) {
            content()
        }
    }

    SideEffect {
        syncThemeVars(targetElement, latestThemeHolder[0], appliedThemeVars)
    }

    DisposableEffect(targetElement) {
        onDispose {
            clearThemeVars(targetElement, appliedThemeVars)
        }
    }
}

/** Observes the OS color scheme; live-updates [LocalDeviceTheme] (ROADMAP C2). */
private fun observeDeviceTheme(): Pair<State<DeviceTheme>, () -> Unit> {
    val mq = window.matchMedia("(prefers-color-scheme: dark)")
    val state = mutableStateOf(if (mq.matches) DeviceTheme.Dark else DeviceTheme.Light)
    val listener: (Event) -> Unit = {
        state.value = if (mq.matches) DeviceTheme.Dark else DeviceTheme.Light
    }
    mq.addEventListener("change", listener)
    return state to { mq.removeEventListener("change", listener) }
}

/**
 * Starts a Birch composition directly inside [hostElement].
 *
 * When [embedded] is `true` (default for embedded widgets/islands), `.birch-embedded`
 * is added to [hostElement] (`height: 100%` instead of `100vh`) and theme CSS
 * variables are scoped onto [hostElement] instead of `:root`.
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
    val (deviceTheme, stopThemeObserver) = observeDeviceTheme()
    val factory = DomWidgetFactory(embedded = embedded).apply { this.host = hostElement }
    val cssTarget = if (embedded) hostElement else null
    return BirchComposition(
        widgetFactory = factory,
        deviceTheme = deviceTheme,
        mainDispatcher = Dispatchers.Default,
        frameClock = RafFrameClock,
        onDispose = {
            stopThemeObserver()
            onDispose?.invoke()
        },
    ) {
        if (defaultStyles) {
            ThemeCssSync(targetElement = cssTarget, content = content)
        } else {
            content()
        }
    }
}

/**
 * Starts a Birch composition into the DOM. The tree mounts inside the element with
 * id [containerId] (falling back to `document.body`), rendering via native DOM elements.
 * Recomposition is pumped by [Dispatchers.Default]; frames come from requestAnimationFrame.
 *
 * [defaultStyles] injects the neutral default stylesheet + theme-variable sync;
 * pass `false` for a fully custom CSS setup (the class names remain the contract).
 * Hosts report the OS color scheme through [LocalDeviceTheme]; applying a preset
 * theme is the app's decision (see `rememberPresetTheme`).
 */
public fun startBirchWeb(
    containerId: String = "birch-root",
    defaultStyles: Boolean = true,
    content: @Composable @BirchComposable () -> Unit,
): BirchRoot {
    // Required for env(safe-area-inset-*) to report real values on notched
    // devices; only injected when the page doesn't declare its own viewport —
    // a custom meta must include `viewport-fit=cover` for Modifier.safeArea().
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
