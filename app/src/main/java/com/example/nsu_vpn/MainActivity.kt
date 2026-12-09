package com.example.nsu_vpn

import android.app.Activity
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.nsu_vpn.session.Session

class MainActivity : ComponentActivity() {

    // лямбда-функция, которая вызовется после разрешения пользователя
    private var onPermissionGranted: ((Boolean) -> Unit)? = null

    // Регистрируем обработчик результата запроса разрешения
    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        onPermissionGranted?.invoke(result.resultCode == Activity.RESULT_OK)
        onPermissionGranted = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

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

    private fun requestVpnPermission(onGranted: (Boolean) -> Unit) {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            // Разрешения ещё нет — показываем системный диалог
            onPermissionGranted = onGranted
            vpnPermissionLauncher.launch(intent)
        } else {
            // Разрешение уже есть — сразу запускаем
            onGranted(true)
        }
    }
}
