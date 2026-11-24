package com.example.nsu_vpn.ui.networks

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.model.parseJoinToken
import com.example.nsu_vpn.ui.theme.Orbitron

/**
 * Диалог ввода имени новой сети.
 *
 * @param onConfirm получает введённое имя (уже без лишних пробелов)
 */
@Composable
fun NameNetworkDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    val canCreate = name.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15121F),
        title = {
            Text(
                text = "NEW NETWORK",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )
        },
        text = {
            TextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("Network name") },
                modifier = Modifier.fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.10f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color(0xFF4A90E2)
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = canCreate
            ) {
                Text(
                    text = "CREATE",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (canCreate) Color(0xFF4A90E2) else Color.White.copy(alpha = 0.3f)
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CANCEL",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        }
    )
}


/**
 * Диалог подключения к чужой сети по ссылке-приглашению.
 *
 * @param onConfirm получает введённую строку (ссылка или секретный код)
 */
@Composable
fun JoinNetworkDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var link by remember { mutableStateOf("") }
    val canJoin = parseJoinToken(link) != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15121F),
        title = {
            Text(
                text = "JOIN NETWORK",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )
        },
        text = {
            Column {
                Text(
                    text = "Paste the invite link shared by the network owner.",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                TextField(
                    value = link,
                    onValueChange = { link = it },
                    singleLine = true,
                    placeholder = { Text("nsuvpn://join/<invitation-code>") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.10f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = Color(0xFF4A90E2)
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(link.trim()) },
                enabled = canJoin
            ) {
                Text(
                    text = "JOIN",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (canJoin) Color(0xFF4A90E2) else Color.White.copy(alpha = 0.3f)
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CANCEL",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        }
    )
}


/**
 * Диалог со ссылкой-приглашением в свою сеть: её можно скопировать
 * или отправить через системную шторку «Поделиться».
 *
 * @param link готовая ссылка вида nsuvpn://join/<invitation-code>
 */
@Composable
fun ShareNetworkDialog(
    networkName: String,
    link: String,
    enabled: Boolean,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onRotate: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmRotation by remember(link) { mutableStateOf(false) }
    if (confirmRotation) {
        NetworkActionDialog(
            title = "Generate new link?",
            message = "The previous invite link will stop working.",
            action = "Generate",
            enabled = enabled,
            onDismiss = { confirmRotation = false },
            onConfirm = {
                confirmRotation = false
                onRotate()
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15121F),
        title = {
            Text(
                text = "INVITE TO NETWORK",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )
        },
        text = {
            Column {
                Text(
                    text = "Share this link with anyone you want to invite to “$networkName”.",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Ссылка только для чтения — чтобы её нельзя было случайно стереть.
                TextField(
                    value = link,
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.10f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                        focusedTextColor = Color(0xFF4ADE80),
                        unfocusedTextColor = Color(0xFF4ADE80),
                        cursorColor = Color(0xFF4ADE80)
                    )
                )

                Spacer(modifier = Modifier.height(4.dp))

                TextButton(onClick = onCopy, enabled = enabled) {
                    Text(
                        text = "COPY",
                        style = TextStyle(
                            fontFamily = Orbitron,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF4A90E2)
                        )
                    )
                }
                TextButton(onClick = { confirmRotation = true }, enabled = enabled) {
                    Text("Generate new link", color = Color(0xFF9CC5FF))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onShare, enabled = enabled) {
                Text(
                    text = "SHARE",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF4ADE80)
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CLOSE",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        }
    )
}

@Composable
fun NetworkActionDialog(
    title: String,
    message: String,
    action: String,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    MaterialTheme(colorScheme = NetworkActionColors) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = onConfirm, enabled = enabled) { Text(action) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
        )
    }
}

@Composable
fun RenameDeviceDialog(
    currentName: String,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    val updatedName = name.trim()
    MaterialTheme(colorScheme = NetworkActionColors) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Rename device") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Device name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onConfirm(updatedName) },
                    enabled = enabled && updatedName.length in 1..100 && updatedName != currentName
                ) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
        )
    }
}

private val NetworkActionColors = darkColorScheme(primary = Color(0xFF9CC5FF))

/**
 * Подтверждение удаления сети. Действие разрушительное:
 * вместе с сетью пропадут все её устройства.
 *
 * @param deviceCount сколько устройств сейчас в сети — чтобы предупредить
 */
@Composable
fun DeleteNetworkDialog(
    networkName: String,
    deviceCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15121F),
        title = {
            Text(
                text = "DELETE NETWORK?",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )
        },
        text = {
            Text(
                text = if (deviceCount > 0) {
                    "This will permanently delete “$networkName” and its device registrations ($deviceCount)."
                } else {
                    "This will permanently delete “$networkName”."
                },
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.8f)
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = "DELETE",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFF87171)
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CANCEL",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        }
    )
}
