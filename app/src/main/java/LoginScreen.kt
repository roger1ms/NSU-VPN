package com.example.nsu_vpn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Экран входа и регистрации.
 *
 * @param onLoggedIn вызывается после успешного входа: возвращает id и имя пользователя
 */
@Composable
fun LoginScreen(onLoggedIn: (Int, String) -> Unit) {

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    fun submit(isSignup: Boolean) {
        if (busy) return
        if (username.isBlank() || password.isBlank()) {
            error = "Введите логин и пароль"
            return
        }

        busy = true
        error = null
        scope.launch {
            try {
                val id = if (isSignup) {
                    RegistrationClient.signup(username, password)
                } else {
                    RegistrationClient.login(username, password)
                }
                onLoggedIn(id, username)
            } catch (e: Exception) {
                error = if (isSignup) "Не удалось зарегистрироваться: ${e.message}"
                else "Неверный логин или пароль"
            } finally {
                busy = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SpaceBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "NSU VPN",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White
                )
            )

            Spacer(modifier = Modifier.height(28.dp))

            TextField(
                value = username,
                onValueChange = { username = it },
                singleLine = true,
                placeholder = { Text("Логин") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.10f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color(0xFF4A90E2)
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            TextField(
                value = password,
                onValueChange = { password = it },
                singleLine = true,
                placeholder = { Text("Пароль") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.10f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color(0xFF4A90E2)
                )
            )

            error?.let {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = it,
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFF87171)
                    )
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            AuthButton(
                text = if (busy) "..." else "SIGN IN",
                primary = true,
                enabled = !busy,
                onClick = { submit(false) }
            )

            Spacer(modifier = Modifier.height(10.dp))

            AuthButton(
                text = "CREATE ACCOUNT",
                primary = false,
                enabled = !busy,
                onClick = { submit(true) }
            )
        }
    }
}

/** Кнопка на экране входа. */
@Composable
private fun AuthButton(
    text: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                if (primary) Color(0xFF4A90E2).copy(alpha = if (enabled) 0.85f else 0.4f)
                else Color.White.copy(alpha = 0.10f)
            )
            .border(
                width = 1.dp,
                color = if (primary) Color(0xFF4A90E2) else Color.White.copy(alpha = 0.20f),
                shape = RoundedCornerShape(24.dp)
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = Orbitron,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
        )
    }
}
