package birch.sample.views

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import birch.android.setBirchContent
import birch.showcase.views.ViewsShowcaseApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setBirchContent {
            ViewsShowcaseApp()
        }
    }
}
