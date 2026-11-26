package birch.example.samples

import androidx.compose.runtime.Composable
import birch.core.BirchComposable

/**
 * Bidirectional Compose Multiplatform interop showcase on targets backed by
 * `:birch-compose` (`cmpMain`: Android, Web, iOS), with a pure-Birch status card
 * on native desktop targets (`nativeMain`: raylib, GTK4).
 */
@Composable
@BirchComposable
public expect fun InteropDemo()
