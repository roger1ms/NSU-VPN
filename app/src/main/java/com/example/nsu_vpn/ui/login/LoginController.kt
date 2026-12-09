package com.example.nsu_vpn.ui.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.nsu_vpn.data.repository.AuthRepository
import com.example.nsu_vpn.model.AuthSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** State and account actions for the login route. No Android view references. */
class LoginController(
    private val auth: AuthRepository,//источник авториации бд
    private val scope: CoroutineScope,
    private val onLoggedIn: (AuthSession, String) -> Unit//колбек полсе успешного выхода
) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun submit(username: String, password: String, signup: Boolean) {//отправить форму
        if (busy) return
        if (username.isBlank() || password.isBlank()) {
            error = "Enter your username and password"
            return
        }
        busy = true
        error = null//очищаем прошлую ошибку
        scope.launch {
            try {
                val session = if (signup) auth.signUp(username, password) else auth.signIn(username, password)//рег или взод
                onLoggedIn(session, username)//сообщаем об успехе
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (signup) "Could not create account: ${e.message}" else "Could not sign in: ${e.message}"
            } finally {
                busy = false
            }
        }
    }
}
