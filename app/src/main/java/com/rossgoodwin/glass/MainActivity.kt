package com.rossgoodwin.glass

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    private var glass: GlassView? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        val book = Book.of(this)
        val g = GlassView(this, book); glass = g
        setContent { AndroidView(factory = { g }, modifier = Modifier.fillMaxSize()) }
    }
    override fun onResume() { super.onResume(); glass?.resume() }
    override fun onPause() { glass?.pause(); super.onPause() }
}
