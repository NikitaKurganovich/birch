package birch.example.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import birch.android.BirchView
import birch.example.samples.CounterApp

/**
 * Hosts the Birch UI inside a regular Jetpack Compose tree: [BirchView] subcomposes
 * the shared CounterApp into a Birch node tree, then mirrors it into Compose UI.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BirchView {
                CounterApp()
            }
        }
    }
}
