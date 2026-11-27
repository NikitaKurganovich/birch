package birch.sample.interop

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import birch.android.setBirchContent
import birch.showcase.interop.InteropShowcaseApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setBirchContent {
            InteropShowcaseApp()
        }
    }
}
