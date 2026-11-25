package com.ftapps.pathayam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ftapps.pathayam.ui.navigation.PathayamNavHost
import com.ftapps.pathayam.ui.theme.PathayamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PathayamTheme {
                PathayamNavHost()
            }
        }
    }
}
