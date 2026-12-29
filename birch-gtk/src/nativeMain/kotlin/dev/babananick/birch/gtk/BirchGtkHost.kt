@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.gtk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchComposition
import dev.babananick.birch.core.BirchRoot
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.gtk.cinterop.GdkDisplay
import dev.babananick.birch.gtk.cinterop.GtkApplication
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.gtk.cinterop.birch_gtk_application_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_application_on_activate
import dev.babananick.birch.gtk.cinterop.birch_gtk_application_run
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_signal_disconnect
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_css_class
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_display
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_expand
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_on_close_request
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_present
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_set_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_set_default_size
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_set_title
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.interop.mountScreen
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.staticCFunction

private val activateCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<() -> Unit>()?.get()?.invoke()
    Unit
}

private val closeRequestCallback = staticCFunction { ptr: COpaquePointer? ->
    val fn = ptr?.asStableRef<() -> Boolean>()?.get()
    if (fn != null && fn()) 1 else 0
}

/**
 * Process-level shared runtime for embedded `BirchGtk.mountWidget` mounts:
 * shares one `GlibMainDispatcher`, one `SharedGtkFrameClock`, one
 * `GtkDeviceThemeObserver`, one `Recomposer`, and one global snapshot observer.
 */
internal object BirchGtkRuntime {
    private val dispatcher = SharedGlibMainDispatcher
    val clock = SharedGtkFrameClock()
    private val deviceThemeState = mutableStateOf(DeviceTheme.Light)
    private val deviceLocaleState = mutableStateOf(readDesktopDeviceLocale())
    private var themeObserver: GtkDeviceThemeObserver? = null
    private var localeObserver: GtkDeviceLocaleLease? = null
    private var localeListener: (() -> Unit)? = null
    private val autoThemeMounts = mutableListOf<Pair<GtkStyleSheetManager, () -> Boolean>>()

    val runtime: BirchRuntime = BirchRuntime(
        mainDispatcher = dispatcher,
        frameClock = clock,
        deviceTheme = deviceThemeState,
        deviceLocale = deviceLocaleState,
        onStart = { start() },
        onStop = { stop() },
    )

    val currentDeviceTheme: DeviceTheme
        get() = deviceThemeState.value

    fun registerAutoThemeListener(styleSheets: GtkStyleSheetManager, isAuto: () -> Boolean): () -> Unit {
        val entry = styleSheets to isAuto
        autoThemeMounts.add(entry)
        return { autoThemeMounts.remove(entry) }
    }

    private fun start() {
        clock.start()
        val observer = GtkDeviceThemeObserver { next ->
            deviceThemeState.value = next
            for ((sheets, isAuto) in autoThemeMounts.toList()) {
                if (isAuto()) {
                    sheets.updateDeviceTheme(next)
                }
            }
        }
        themeObserver = observer
        deviceThemeState.value = observer.state.value
        // One process-wide locale poll; forward changes into the runtime state.
        localeObserver = GtkDeviceLocaleObserverShared.acquire()
        localeListener = localeObserver?.addListener { next -> deviceLocaleState.value = next }
        deviceLocaleState.value = localeObserver?.state?.value ?: deviceLocaleState.value
    }

    private fun stop() {
        autoThemeMounts.clear()
        themeObserver?.dispose()
        themeObserver = null
        localeListener?.invoke()
        localeListener = null
        localeObserver?.let { GtkDeviceLocaleObserverShared.release(it) }
        localeObserver = null
        clock.stop()
    }
}

/**
 * Embeddable GTK4 widget host returned by [BirchGtk.mountWidget].
 * Exposes the root [widget], typed [BirchScreenHandle] lifecycle controls, and
 * native `GtkWidget*` reverse-interop slot registration via [setSlot].
 */
public class BirchGtkHost<Props : Any> internal constructor(
    public val widget: CPointer<GtkWidget>,
    private val handle: BirchScreenHandle<Props>,
    private val slotRegistry: GtkSlotRegistry,
    private val context: GtkHostContext,
    private val styleSheets: GtkStyleSheetManager,
    private val setDeviceThemeOverrideFlag: (DeviceTheme?) -> Unit,
    internal val retirement: GtkHostRetirement,
) : BirchScreenHandle<Props> by handle {

    internal val sessionId: Long get() = styleSheets.sessionId

    private val disposed: Boolean get() = retirement.isRetired

    /** Dynamically mounts or replaces a native `GtkWidget*` in Birch `NativeSlot(name)`. */
    public fun setSlot(name: String, widget: CPointer<GtkWidget>?) {
        if (disposed) return
        slotRegistry.setSlot(name, widget)
        context.flushPendingUpdates()
    }

    override fun setDeviceTheme(theme: DeviceTheme?) {
        if (disposed) return
        setDeviceThemeOverrideFlag(theme)
        styleSheets.updateDeviceTheme(theme ?: BirchGtkRuntime.currentDeviceTheme)
        handle.setDeviceTheme(theme)
        context.flushPendingUpdates()
    }

    override fun setTheme(theme: BirchTheme?) {
        if (disposed) return
        handle.setTheme(theme)
        context.flushPendingUpdates()
    }

    override fun update(props: Props) {
        if (disposed) return
        handle.update(props)
    }

    override fun dispatchBack(): Boolean = if (disposed) false else handle.dispatchBack()

    override fun dispose() {
        if (disposed) return
        retirement.retire()
        try {
            handle.dispose()
        } finally {
            slotRegistry.clear()
        }
    }

    /** Flushes pending CSS and layout updates synchronously (useful for tests/C-ABI callers). */
    public fun flushPendingUpdates(): Boolean = !disposed && context.flushPendingUpdates()
}

/** Shared by the public host and its runtime mount so terminal teardown retires both. */
internal class GtkHostRetirement {
    var isRetired: Boolean = false
        private set

    fun retire() { isRetired = true }
}

/**
 * Native desktop host powered by GTK4.
 *
 * Supports both standalone windows ([runWindow]) and embedded multi-mount
 * widgets inside existing GTK4 / libadwaita applications ([mountWidget]).
 */
public object BirchGtk {

    public fun runWindow(
        title: String,
        width: Int,
        height: Int,
        applicationId: String? = null,
        defaultStyles: Boolean = true,
        userCss: String? = null,
        userCssPath: String? = null,
        deviceTheme: DeviceTheme? = null,
        content: @Composable @BirchComposable () -> Unit,
    ): Int {
        val app: CPointer<GtkApplication> = birch_gtk_application_new(applicationId)
            ?: error("Failed to create GtkApplication")

        var birchRoot: BirchRoot? = null
        var activeWindow: CPointer<GtkWidget>? = null

        val onActivate: () -> Unit = onActivate@{
            activeWindow?.let { existing ->
                birch_gtk_window_present(existing)
                return@onActivate
            }
            val window = birch_gtk_application_window_new_checked(app)
            activeWindow = window
            birch_gtk_widget_add_css_class(window, "birch-window")
            birch_gtk_window_set_title(window, title)
            birch_gtk_window_set_default_size(window, width, height)

            val session = startWindowSession(
                hostWidget = window,
                display = birch_gtk_widget_get_display(window) ?: birch_gtk_display_get_default(),
                defaultStyles = defaultStyles,
                userCss = userCss,
                userCssPath = userCssPath,
                fixedDeviceTheme = deviceTheme,
                onAfterDispose = {
                    birch_gtk_window_set_child(window, null)
                },
                content = content,
            )
            birchRoot = session.birchRoot
            birch_gtk_window_set_child(window, session.factory.rootNode.gtkWidget)

            val onCloseRef = StableRef.create<() -> Boolean>({
                birchRoot?.dispose()
                birchRoot = null
                activeWindow = null
                false // allow GTK to close and destroy window
            })
            birch_gtk_window_on_close_request(
                window,
                closeRequestCallback,
                onCloseRef.asCPointer(),
                gtkDisposeStableRefCallback,
            )

            birch_gtk_window_present(window)
        }

        val activateRef = StableRef.create(onActivate)
        val activateHandlerId = birch_gtk_application_on_activate(
            app,
            activateCallback,
            activateRef.asCPointer(),
            gtkDisposeStableRefCallback,
        )

        return try {
            birch_gtk_application_run(app)
        } finally {
            birchRoot?.dispose()
            birchRoot = null
            activeWindow = null
            birch_gtk_signal_disconnect(app, activateHandlerId)
            birch_gtk_object_unref(app)
        }
    }

    /**
     * Mounts a typed [BirchScreen] into an embeddable native `GtkWidget*` backed
     * by the shared [BirchGtkRuntime], display-ref-counted CSS, and session-scoped
     * theme rules (`.birch-s<id>`).
     */
    public fun <Props : Any, Events : Any> mountWidget(
        screen: BirchScreen<Props, Events>,
        initialProps: Props,
        events: Events,
        display: CPointer<GdkDisplay>? = birch_gtk_display_get_default(),
        defaultStyles: Boolean = true,
        userCss: String? = null,
        userCssPath: String? = null,
        theme: BirchTheme? = null,
        deviceTheme: DeviceTheme? = null,
        expand: Boolean = true,
        slots: Map<String, CPointer<GtkWidget>> = emptyMap(),
    ): BirchGtkHost<Props> {
        var explicitDeviceTheme: DeviceTheme? = deviceTheme
        val initialDeviceTheme = deviceTheme ?: BirchGtkRuntime.currentDeviceTheme
        val styleSheets = GtkStyleSheetManager(
            display = display,
            defaultStyles = defaultStyles,
            initialDeviceTheme = initialDeviceTheme,
            userCss = userCss,
            userCssPath = userCssPath,
            scopedTokens = true,
        )
        val slotRegistry = GtkSlotRegistry(slots)
        val retirement = GtkHostRetirement()
        var clockEntry: SharedGtkFrameClock.WidgetEntry? = null
        val hostContext = GtkHostContext(
            styleSheets = styleSheets,
            onTreeDirty = {
                clockEntry?.let { BirchGtkRuntime.clock.requestUpdate(it) }
            },
            slotRegistry = slotRegistry,
        )
        val factory = GtkWidgetFactory(hostContext)
        val rootWidget = factory.rootNode.gtkWidget
        if (expand) {
            birch_gtk_widget_set_expand(rootWidget, 1, 1)
        }

        clockEntry = BirchGtkRuntime.clock.registerWidget(rootWidget) {
            hostContext.flushPendingUpdates()
        }
        val unregisterThemeListener = BirchGtkRuntime.registerAutoThemeListener(styleSheets) {
            explicitDeviceTheme == null
        }

        val mounted = try {
            BirchGtkRuntime.runtime.mountScreen(
                screen = screen,
                widgetFactory = factory,
                initialProps = initialProps,
                events = events,
                initialTheme = theme,
                initialDeviceTheme = deviceTheme,
                onDispose = {
                    retirement.retire()
                    unregisterThemeListener()
                    clockEntry?.let { BirchGtkRuntime.clock.unregisterWidget(it) }
                    clockEntry = null
                    slotRegistry.clear()
                    factory.rootNode.disposeGtkPeer()
                    styleSheets.dispose()
                },
                wrapContent = if (defaultStyles) {
                    { body ->
                        ThemeGtkCssSync(styleSheets, body)
                    }
                } else {
                    null
                },
            )
        } catch (t: Throwable) {
            unregisterThemeListener()
            clockEntry?.let { BirchGtkRuntime.clock.unregisterWidget(it) }
            clockEntry = null
            slotRegistry.clear()
            factory.rootNode.disposeGtkPeer()
            styleSheets.dispose()
            throw t
        }

        hostContext.flushPendingUpdates()
        return BirchGtkHost(
            widget = rootWidget,
            handle = mounted.handle,
            slotRegistry = slotRegistry,
            context = hostContext,
            styleSheets = styleSheets,
            setDeviceThemeOverrideFlag = { explicitDeviceTheme = it },
            retirement = retirement,
        )
    }
}

private fun birch_gtk_application_window_new_checked(app: CPointer<GtkApplication>): CPointer<GtkWidget> =
    dev.babananick.birch.gtk.cinterop.birch_gtk_application_window_new(app)
        ?: error("Failed to create GtkApplicationWindow")

internal class GtkHostSession(
    val birchRoot: BirchRoot,
    val context: GtkHostContext,
    val factory: GtkWidgetFactory,
    val styleSheets: GtkStyleSheetManager,
    val frameClock: SharedGtkFrameClock?,
    val dispatcher: GlibMainDispatcher,
)

/**
 * Shared composition/host wiring used both by [BirchGtk.runWindow] and by headless
 * integration tests.
 */
internal fun startWindowSession(
    hostWidget: CPointer<GtkWidget>?,
    display: CPointer<GdkDisplay>?,
    defaultStyles: Boolean,
    userCss: String?,
    userCssPath: String?,
    fixedDeviceTheme: DeviceTheme?,
    externalClock: MonotonicFrameClock? = null,
    onAfterDispose: (() -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
): GtkHostSession {
    lateinit var styleSheets: GtkStyleSheetManager
    val themeObserver = if (fixedDeviceTheme == null) {
        GtkDeviceThemeObserver { next ->
            styleSheets.updateDeviceTheme(next)
        }
    } else {
        null
    }
    val initialDeviceTheme = fixedDeviceTheme ?: themeObserver!!.state.value
    val localeObserver = GtkDeviceLocaleObserverShared.acquire()
    try {
        styleSheets = GtkStyleSheetManager(
            display = display,
            defaultStyles = defaultStyles,
            initialDeviceTheme = initialDeviceTheme,
            userCss = userCss,
            userCssPath = userCssPath,
            scopedTokens = false,
        )

        var frameClock: SharedGtkFrameClock? = null
        var clockEntry: SharedGtkFrameClock.WidgetEntry? = null
        val hostContext = GtkHostContext(
            styleSheets = styleSheets,
            onTreeDirty = {
                val clk = frameClock
                val entry = clockEntry
                if (clk != null && entry != null) clk.requestUpdate(entry)
            },
        )
        val factory = GtkWidgetFactory(hostContext)
        if (hostWidget != null && externalClock == null) {
            val clk = SharedGtkFrameClock()
            frameClock = clk
            clockEntry = clk.registerWidget(hostWidget) {
                hostContext.flushPendingUpdates()
            }
        }
        val clock: MonotonicFrameClock = externalClock ?: frameClock!!
        val dispatcher = SharedGlibMainDispatcher
        val themeState = themeObserver?.state ?: mutableStateOf(initialDeviceTheme)

        val root = BirchComposition(
            widgetFactory = factory,
            mainDispatcher = dispatcher,
            frameClock = clock,
            onDispose = {
                frameClock?.stop()
                themeObserver?.dispose()
                GtkDeviceLocaleObserverShared.release(localeObserver)
                onAfterDispose?.invoke()
                factory.rootNode.disposeGtkPeer()
                styleSheets.dispose()
            },
        ) {
            CompositionLocalProvider(
                LocalDeviceTheme provides themeState.value,
                LocalDeviceLocale provides localeObserver.state.value,
            ) {
                if (defaultStyles) {
                    ThemeGtkCssSync(styleSheets, content)
                } else {
                    content()
                }
            }
        }

        hostContext.flushPendingUpdates()

        return GtkHostSession(
            birchRoot = root,
            context = hostContext,
            factory = factory,
            styleSheets = styleSheets,
            frameClock = frameClock,
            dispatcher = dispatcher,
        )
    } catch (t: Throwable) {
        GtkDeviceLocaleObserverShared.release(localeObserver)
        throw t
    }
}
