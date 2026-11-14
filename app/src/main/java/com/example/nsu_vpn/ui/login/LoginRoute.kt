package com.example.nsu_vpn.ui.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.example.nsu_vpn.AppContainer
import com.example.nsu_vpn.model.AuthSession

@Composable
fun LoginRoute(onLoggedIn: (AuthSession, String) -> Unit) {
    val scope = rememberCoroutineScope()
    val controller = remember { LoginController(AppContainer.auth, scope, onLoggedIn) }
    LoginScreen(busy = controller.busy, error = controller.error, onSubmit = controller::submit)
}
