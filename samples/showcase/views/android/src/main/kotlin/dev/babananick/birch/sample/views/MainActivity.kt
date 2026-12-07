package dev.babananick.birch.sample.views

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import dev.babananick.birch.android.setBirchContent
import dev.babananick.birch.showcase.views.ViewsShowcaseApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setBirchContent {
            ViewsShowcaseApp()
        }
    }
}
