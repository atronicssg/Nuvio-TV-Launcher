package com.nuvio.tv.ui.screens.apps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.FileTransferServer
import com.nuvio.tv.core.server.FileTransferWebPage
import com.nuvio.tv.ui.components.marquee.MarqueeQrPanel

/**
 * "Receive files": starts a [FileTransferServer] while open and shows its QR. The server stops when
 * the panel closes, and the screen stays awake meanwhile so a long transfer is not interrupted.
 */
@Composable
internal fun ReceiveFilesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    var count by remember { mutableIntStateOf(0) }
    var last by remember { mutableStateOf("") }
    val title = stringResource(R.string.file_transfer_title)
    val folder = FileTransferServer.FOLDER
    val ip = remember { DeviceIpAddress.get(context) }

    val server = remember {
        if (ip == null) null else FileTransferServer.startOnAvailablePort(
            context = context,
            pageHtml = { FileTransferWebPage.html(title, folder) },
            onReceived = { name, _ ->
                // Runs on the server thread; Compose snapshot state is safe to write from there.
                count += 1
                last = name
            }
        )
    }
    DisposableEffect(server) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            server?.stop()
        }
    }

    val url = if (server != null && ip != null) server.url(ip) else ""
    val body = when {
        ip == null -> stringResource(R.string.file_transfer_no_network)
        server == null -> stringResource(R.string.file_transfer_no_port)
        count == 0 -> stringResource(R.string.file_transfer_body, folder)
        else -> stringResource(R.string.file_transfer_received, count, last, folder)
    }
    MarqueeQrPanel(
        eyebrow = stringResource(R.string.file_transfer_eyebrow),
        url = url,
        hostLabel = if (server != null && ip != null) "$ip:${server.listeningPort}" else "",
        body = body,
        onDismiss = onDismiss
    )
}
