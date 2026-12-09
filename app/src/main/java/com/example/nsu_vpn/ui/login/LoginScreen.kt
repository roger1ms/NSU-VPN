package com.example.nsu_vpn.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.R
import com.example.nsu_vpn.ui.components.GlassButton
import com.example.nsu_vpn.ui.components.PrimaryButtonTint
import com.example.nsu_vpn.ui.components.SpaceBackground
import com.example.nsu_vpn.ui.components.TwinklingStars
import com.example.nsu_vpn.ui.theme.AppFontFamily

/**
 * Экран входа и регистрации.
 *
 * Отображает форму и передаёт введённые данные обработчику onSubmit.
 */
@Composable
fun LoginScreen(
    busy: Boolean,//идет ли запрос. блокирует кнопки
    error: String?,
    onSubmit: (username: String, password: String, signup: Boolean) -> Unit
) {

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Box(modifier = Modifier.fillMaxSize()) {//контейнер на весь экран
        SpaceBackground()
        TwinklingStars()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(R.drawable.star_vpn_logo),
                contentDescription = "Star VPN",
                modifier = Modifier.width(224.dp).height(150.dp),
                contentScale = ContentScale.Fit
            )

            Spacer(modifier = Modifier.height(16.dp))

            TextField(
                value = username,
                onValueChange = { username = it },//обновляем состояние
                singleLine = true,//одна строка
                placeholder = { Text("Username") },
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
                placeholder = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),//скрываем символы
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

            error?.let {//если ошибка не ноль
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = it,
                    style = TextStyle(
                        fontFamily = AppFontFamily,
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
                onClick = { onSubmit(username, password, false) }//отправляем без регистрации
            )

            Spacer(modifier = Modifier.height(10.dp))

            AuthButton(
                text = "CREATE ACCOUNT",
                primary = false,
                enabled = !busy,
                onClick = { onSubmit(username, password, true) }//отправляем с регистрацией
            )
        }
    }
}

/** Кнопка на экране входа. */
@Composable
private fun AuthButton(
    text: String,
    primary: Boolean,//основная или вторичная
    enabled: Boolean,
    onClick: () -> Unit//обработчик клика
) {
    GlassButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        enabled = enabled,
        tint = if (primary) PrimaryButtonTint else Color.White
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = AppFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White.copy(alpha = if (enabled) 1f else 0.45f)
            )
        )
    }
}
