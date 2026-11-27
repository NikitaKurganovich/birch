package birch.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import birch.compose.BirchRenderMode
import birch.compose.BirchView as ComposeBirchView
import birch.core.BirchComposable
import birch.core.style.BirchTheme

/**
 * Compatibility facade over [birch.compose.BirchView] using direct `UiApplier`
 * rendering (zero node mirroring).
 */
@Composable
@UiComposable
public fun BirchView(content: @Composable @BirchComposable () -> Unit) {
    ComposeBirchView(
        modifier = Modifier.fillMaxSize(),
        renderMode = BirchRenderMode.ComposeDirect,
        content = content,
    )
}

/**
 * Hosts a Birch UI subtree inside an Android Compose UI hierarchy with an
 * explicit [modifier] and optional [theme] override.
 */
@Composable
@UiComposable
public fun BirchView(
    modifier: Modifier = Modifier,
    theme: BirchTheme? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    ComposeBirchView(
        modifier = modifier,
        renderMode = BirchRenderMode.ComposeDirect,
        theme = theme,
        content = content,
    )
}

/**
 * Hosts the shared Birch UI in this activity. Wraps in [MaterialTheme] so the
 * Material-backed widgets (`Button`) resolve sensible fallback colors. Apply
 * `enableEdgeToEdge()` beforehand if the root should draw under system bars.
 */
public fun ComponentActivity.setBirchContent(content: @Composable @BirchComposable () -> Unit) {
    setContent {
        MaterialTheme {
            BirchView(content)
        }
    }
}
