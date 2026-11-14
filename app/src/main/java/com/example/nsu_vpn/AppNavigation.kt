package com.example.nsu_vpn

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.nsu_vpn.session.Session
import com.example.nsu_vpn.session.SessionState
import com.example.nsu_vpn.ui.components.SpaceBackground
import com.example.nsu_vpn.ui.login.LoginRoute
import com.example.nsu_vpn.ui.networks.NetworksRoute
import com.example.nsu_vpn.ui.profile.ProfileScreen
import com.example.nsu_vpn.ui.theme.Orbitron
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AppNavigation(requestVpnPermission: (((Boolean) -> Unit) -> Unit)) {
    val token = SessionState.authToken
    LaunchedEffect(token) {
        if (token.isNotEmpty()) {
            delay(((SessionState.expiresAt - System.currentTimeMillis() / 1000) * 1000).coerceAtLeast(0))
            Session.invalidate(token)
        }
    }
    if (SessionState.userId == null) {
        val context = LocalContext.current
        LoginRoute { auth, name -> Session.start(context, auth, name) }
    } else {
        // Навигация и запомненные списки создаются заново при смене аккаунта.
        key(token) { SignedInNavigation(requestVpnPermission) }
    }
}

@Composable
private fun SignedInNavigation(requestVpnPermission: (((Boolean) -> Unit) -> Unit)) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loggingOut by remember { mutableStateOf(false) }
    if (loggingOut) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            SpaceBackground()
            androidx.compose.material3.Text("SIGNING OUT...", color = Color.White, fontFamily = Orbitron)
        }
        return
    }
    NavHost(navController = navController, startDestination = "main") {
        composable("main") {
            NetworksRoute(
                onOpenProfile = { navController.navigate("profile") },
                requestVpnPermission = requestVpnPermission
            )
        }
        composable("profile") {
            ProfileScreen(
                username = SessionState.username,
                onBack = { navController.popBackStack() },
                onLogout = {
                    if (!loggingOut) {
                        loggingOut = true
                        val token = SessionState.authToken
                        scope.launch {
                            try {
                                Session.signOut(context, AppContainer.auth, token)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(context, "Signed out locally. Server session could not be revoked.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            )
        }
    }
}
