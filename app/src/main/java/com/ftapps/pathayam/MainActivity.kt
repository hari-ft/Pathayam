package com.ftapps.pathayam

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.ftapps.pathayam.ui.RootScreen
import com.ftapps.pathayam.ui.theme.PathayamTheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            PathayamTheme {
                RootScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra(EXTRA_CONSUMED, false)) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val container = (application as PathayamApp).container
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { container.pendingShareText.value = it }
        }
        intent.getStringExtra(EXTRA_ROUTE)?.let { container.pendingRoute.value = it }
        intent.putExtra(EXTRA_CONSUMED, true)
    }

    companion object {
        const val EXTRA_ROUTE = "route"
        private const val EXTRA_CONSUMED = "com.ftapps.pathayam.intent_consumed"
    }
}
