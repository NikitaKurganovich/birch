@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.gtk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import birch.core.BirchComposable
import birch.core.BirchComposition
import birch.core.BirchRoot
import birch.core.style.DeviceTheme
import birch.core.style.LocalDeviceTheme
import birch.gtk.cinterop.GdkDisplay
import birch.gtk.cinterop.GtkApplication
import birch.gtk.cinterop.GtkWidget
import birch.gtk.cinterop.birch_gtk_application_new
import birch.gtk.cinterop.birch_gtk_application_on_activate
import birch.gtk.cinterop.birch_gtk_application_run
import birch.gtk.cinterop.birch_gtk_display_get_default
import birch.gtk.cinterop.birch_gtk_object_unref
import birch.gtk.cinterop.birch_gtk_signal_disconnect
import birch.gtk.cinterop.birch_gtk_widget_add_css_class
import birch.gtk.cinterop.birch_gtk_widget_get_display
import birch.gtk.cinterop.birch_gtk_window_on_close_request
import birch.gtk.cinterop.birch_gtk_window_present
import birch.gtk.cinterop.birch_gtk_window_set_child
import birch.gtk.cinterop.birch_gtk_window_set_default_size
import birch.gtk.cinterop.birch_gtk_window_set_title
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.staticCFunction

private val hostDisposeCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<Any>()?.dispose()
    Unit
}

private val activateCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<() -> Unit>()?.get()?.invoke()
    Unit
}

private val closeRequestCallback = staticCFunction { ptr: COpaquePointer? ->
    val fn = ptr?.asStableRef<() -> Boolean>()?.get()
    if (fn != null && fn()) 1 else 0
}

/**
 * Standalone native desktop host powered by GTK4.
 *
 * Uses a hybrid architecture: containers (`Column`, `Row`, `Box`, `Root`,
 * `ScrollableColumn` content) use a custom `GtkWidget` (`birch-node`) backed
 * by [birch.core.layout.FlexLiteLayoutEngine], while leaf widgets (`GtkLabel`,
 * `GtkButton`, `GtkScrolledWindow`) remain real native GTK4 controls with AT-SPI
 * accessibility, Wayland/X11 IME, and GTK4 CSS overrides (`.birch-*` classes and
 * `@define-color birch_*` tokens).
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
            birch_gtk_window_set_child(window, session.factory.rootNode.widget)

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
                hostDisposeCallback,
            )

            birch_gtk_window_present(window)
        }

        val activateRef = StableRef.create(onActivate)
        val activateHandlerId = birch_gtk_application_on_activate(
            app,
            activateCallback,
            activateRef.asCPointer(),
            hostDisposeCallback,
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
}

private fun birch_gtk_application_window_new_checked(app: CPointer<GtkApplication>): CPointer<GtkWidget> =
    birch.gtk.cinterop.birch_gtk_application_window_new(app)
        ?: error("Failed to create GtkApplicationWindow")

internal class GtkHostSession(
    val birchRoot: BirchRoot,
    val context: GtkHostContext,
    val factory: GtkWidgetFactory,
    val styleSheets: GtkStyleSheetManager,
    val frameClock: GtkFrameClock?,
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
    styleSheets = GtkStyleSheetManager(
        display = display,
        defaultStyles = defaultStyles,
        initialDeviceTheme = initialDeviceTheme,
        userCss = userCss,
        userCssPath = userCssPath,
    )

    var frameClock: GtkFrameClock? = null
    val hostContext = GtkHostContext(
        styleSheets = styleSheets,
        onTreeDirty = { frameClock?.requestUpdate() },
    )
    val factory = GtkWidgetFactory(hostContext)
    if (hostWidget != null && externalClock == null) {
        frameClock = GtkFrameClock(hostWidget) {
            hostContext.flushPendingUpdates()
        }
    }
    val clock: MonotonicFrameClock = externalClock ?: frameClock!!
    val dispatcher = GlibMainDispatcher()
    val themeState = themeObserver?.state ?: mutableStateOf(initialDeviceTheme)

    val root = BirchComposition(
        widgetFactory = factory,
        mainDispatcher = dispatcher,
        frameClock = clock,
        onDispose = {
            frameClock?.stop()
            themeObserver?.dispose()
            onAfterDispose?.invoke()
            factory.rootNode.disposePeer()
            styleSheets.dispose()
        },
    ) {
        CompositionLocalProvider(LocalDeviceTheme provides themeState.value) {
            if (defaultStyles) {
                ThemeGtkCssSync(styleSheets, content)
            } else {
                content()
            }
        }
    }

    // Flush initial composition inline rules before the window is presented.
    hostContext.flushPendingUpdates()

    return GtkHostSession(
        birchRoot = root,
        context = hostContext,
        factory = factory,
        styleSheets = styleSheets,
        frameClock = frameClock,
        dispatcher = dispatcher,
    )
}
