package com.example.nsu_vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

class MainActivity : ComponentActivity() {

    // лямбда-функция, которая вызовется после разрешения пользователя
    private var onPermissionGranted: (() -> Unit)? = null

    // Регистрируем обработчик результата запроса разрешения
    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            // Пользователь разрешил VPN
            onPermissionGranted?.invoke()
        } else {
            // Пользователь отказал - ничего не делаем
        }
        onPermissionGranted = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Восстанавливаем вход до первой отрисовки: иначе на миг мелькнёт экран логина.
        Session.restore(this)

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF05030F)
                ) {
                    AppNavigation(
                        requestVpnPermission = { onGranted ->
                            requestVpnPermission(onGranted)
                        }
                    )
                }
            }
        }
    }

    private fun requestVpnPermission(onGranted: () -> Unit) {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            // Разрешения ещё нет — показываем системный диалог
            onPermissionGranted = onGranted
            vpnPermissionLauncher.launch(intent)
        } else {
            // Разрешение уже есть — сразу запускаем
            onGranted()
        }
    }
}

@Composable
fun AppNavigation(requestVpnPermission: ((() -> Unit) -> Unit)) {
    val navController = rememberNavController()
    val context = LocalContext.current

    // Пока пользователь не вошёл — показываем только экран входа.
    if (VpnNetworksState.userId == null) {
        LoginScreen(
            onLoggedIn = { id, name ->
                Session.start(context, id, name)
            }
        )
        return
    }

    NavHost(
        navController = navController,
        startDestination = "main"
    ) {
        composable("main") {
            SpaceVpnScreen(
                username = VpnNetworksState.username,
                onOpenProfile = { navController.navigate("profile") },
                requestVpnPermission = requestVpnPermission,
                // Включение: поднимаем наш VPN-сервис
                onStartVpn = {
                    val intent = Intent(context, NsuVpnService::class.java)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                },
                // Выключение: останавливаем сервис, он сам погасит туннель в onDestroy().
                onStopVpn = {
                    val intent = Intent(context, NsuVpnService::class.java)
                    context.stopService(intent)
                }
            )
        }

        composable("profile") {
            ProfileScreen(
                user = User(
                    email = "",
                    username = VpnNetworksState.username,
                    registeredAt = ""
                ),
                onBack = { navController.popBackStack() },
                onLogout = {
                    // Гасим туннель, иначе он останется поднятым без интерфейса.
                    context.stopService(Intent(context, NsuVpnService::class.java))
                    Session.clear(context)
                    VpnNetworksState.reset()
                    navController.popBackStack()
                }
            )
        }
    }
}
