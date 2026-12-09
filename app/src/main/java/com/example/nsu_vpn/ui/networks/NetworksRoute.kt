package com.example.nsu_vpn.ui.networks

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.nsu_vpn.AppContainer
import com.example.nsu_vpn.session.SessionState
import com.example.nsu_vpn.vpn.VpnConnectionState
import com.example.nsu_vpn.vpn.VpnController

/** Connects the presentation to its dependencies and composition lifecycle. */
@Composable
fun NetworksRoute(avatar: Bitmap?, onOpenProfile: () -> Unit, requestVpnPermission: (((Boolean) -> Unit) -> Unit)) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val token = SessionState.authToken
    val controller = remember(token) {
        NetworksController(AppContainer.networks(token), VpnController(context, AppContainer.vpnDevices),
            token, scope, requestVpnPermission) { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(token, VpnConnectionState.isConnected, VpnConnectionState.isStopping) {
        if (!VpnConnectionState.isStopping) controller.refreshLoop()
    }
    LaunchedEffect(controller, VpnConnectionState.activeConnection) {
        controller.clearPingsForPreviousConnection()
    }
    LaunchedEffect(VpnConnectionState.error) {
        VpnConnectionState.error?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            VpnConnectionState.error = null
        }
    }
    NetworksScreen(
        username = SessionState.username,
        avatar = avatar,
        viewerId = SessionState.userId,
        state = controller.state,
        onOpenProfile = onOpenProfile,
        onConnect = controller::connect,
        onDisconnect = controller::disconnect,
        onSelectNetwork = controller::selectNetwork,
        onExpandNetwork = { controller.expandedNetworkId = it },
        onCreateNetwork = controller::createNetwork,
        onJoinNetwork = controller::joinNetwork,
        onRemoveNetwork = controller::removeNetwork,
        onShowInvitation = controller::showInvitation,
        onRotateInvitation = controller::rotateInvitation,
        onDismissInvitation = controller::dismissInvitation,
        onRemoveMember = controller::removeMember,
        onRenameDevice = controller::renameDevice,
        onPing = controller::ping
    )
}
