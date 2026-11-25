package com.ftapps.pathayam.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.ui.auth.AuthFlow
import com.ftapps.pathayam.ui.auth.RegistrationScreen
import com.ftapps.pathayam.ui.auth.VerifyEmailScreen
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.gate.AppGates
import com.ftapps.pathayam.ui.household.HouseholdSetupScreen
import com.ftapps.pathayam.ui.main.MainShell

@Composable
fun RootScreen() {
    val container = appContainer()
    val raw by container.session.state.collectAsStateWithLifecycle()
    var lastReady by remember { mutableStateOf<SessionState.Ready?>(null) }
    val state = when (val current = raw) {
        is SessionState.Ready -> current.also { lastReady = it }
        SessionState.Loading -> lastReady ?: current
        else -> current.also { lastReady = null }
    }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AppGates(signedIn = state !is SessionState.SignedOut && state !is SessionState.Loading) {
            when (val s = state) {
                SessionState.Loading -> Splash()
                SessionState.SignedOut -> AuthFlow()
                is SessionState.NeedsVerification -> VerifyEmailScreen(s.email)
                is SessionState.NeedsProfile -> RegistrationScreen()
                is SessionState.NoHousehold -> HouseholdSetupScreen()
                is SessionState.Ready -> MainShell(s)
            }
        }
    }
}

@Composable
fun Splash() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.brand_mark), contentDescription = null, modifier = Modifier.size(96.dp))
    }
}
