package com.shelfie.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.shelfie.app.ui.navigation.ShelfieApp
import com.shelfie.app.ui.theme.ShelfieTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ShelfieApplication).container
        setContent {
            ShelfieTheme {
                ShelfieApp(container = container)
            }
        }
    }
}
