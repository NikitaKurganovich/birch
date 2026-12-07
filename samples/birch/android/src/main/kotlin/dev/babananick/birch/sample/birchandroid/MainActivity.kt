package dev.babananick.birch.sample.birchandroid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import dev.babananick.birch.android.setBirchContent
import dev.babananick.birch.example.samples.DemoSelection

/**
 * Hosts the shared Birch demo gallery through the Android renderer.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setBirchContent {
            DemoSelection()
        }
    }
}
