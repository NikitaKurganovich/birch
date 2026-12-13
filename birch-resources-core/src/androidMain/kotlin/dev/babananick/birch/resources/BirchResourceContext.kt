package dev.babananick.birch.resources

import android.content.Context
import android.content.res.Configuration
import androidx.startup.Initializer

/**
 * Process-wide Android application [Context] used by resource resolution that
 * happens outside Compose UI: ViewModels, repositories, background workers,
 * and host code that resolves resources without a `Composable` frame.
 *
 * [BirchResourcesInitializer] populates this automatically at process startup
 * when `androidx.startup` is enabled. Hosts that disable startup initialization
 * can call [initialize] from `Application.onCreate()` instead. The context is
 * always the application context, so holding it for the process lifetime does
 * not leak an Activity.
 */
public object BirchResourceContext {
    @Volatile
    private var applicationContext: Context? = null

    /**
     * Stores the application context behind [context]. Safe to call repeatedly
     * and from any thread; the most recent application context wins.
     */
    public fun initialize(context: Context) {
        applicationContext = context.applicationContext ?: context
    }

    /** The stored application context, or `null` if initialization never ran. */
    public val currentOrNull: Context?
        get() = applicationContext

    /**
     * The stored application context.
     *
     * @throws IllegalStateException when neither `androidx.startup` nor
     * [initialize] has provided a context yet.
     */
    public fun requireContext(): Context =
        applicationContext ?: error(
            "birch-resources Android context is not initialized. " +
                "Enable androidx.startup provider merging, or call " +
                "BirchResourceContext.initialize(context) from Application.onCreate().",
        )

    /** Test hook: clears the stored context between isolated test cases. */
    internal fun reset() {
        applicationContext = null
    }
}

/**
 * Resolves [resId] into a configuration-specific `Drawable` when [darkMode]
 * is explicitly requested, falling back to the raw [resId] when unavailable.
 */
public fun resolveAndroidDrawableHandle(resId: Int, darkMode: Boolean? = null): Any {
    if (darkMode == null) return resId
    val ctx = BirchResourceContext.currentOrNull ?: return resId
    return try {
        val baseConfig = ctx.resources.configuration
        val overrideConfig = Configuration(baseConfig).apply {
            val nightBits = if (darkMode) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightBits
        }
        ctx.createConfigurationContext(overrideConfig).resources.getDrawable(resId, null) ?: resId
    } catch (_: Exception) {
        resId
    }
}

/**
 * `androidx.startup` initializer that installs [BirchResourceContext] before
 * any UI or application code resolves a resource. The library manifest merges
 * the `InitializationProvider` metadata entry; apps that manage startup
 * themselves can opt out with `tools:node="remove"` on the provider and call
 * [BirchResourceContext.initialize] instead.
 *
 * Dependencies are intentionally empty: resource resolution needs only the
 * application context, so initialization stays allocation-free and cheap.
 */
public class BirchResourcesInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        BirchResourceContext.initialize(context)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
