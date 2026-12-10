package com.nuvio.tv.ui.screens.apps

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
    var apk by remember { mutableStateOf<Pair<String, Uri>?>(null) }
    val title = stringResource(R.string.file_transfer_title)
    val folder = FileTransferServer.FOLDER
    val ip = remember { DeviceIpAddress.get(context) }

    val server = remember {
        if (ip == null) null else FileTransferServer.startOnAvailablePort(
            context = context,
            pageHtml = { FileTransferWebPage.html(title, folder) },
            onReceived = { name, _, uri ->
                // Runs on the server thread; Compose snapshot state is safe to write from there.
                count += 1
                last = name
                if (name.endsWith(".apk", ignoreCase = true)) apk = name to uri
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
        onDismiss = onDismiss,
        actionLabel = apk?.let { stringResource(R.string.file_transfer_install, it.first) },
        onAction = apk?.let { (_, uri) -> { installApk(context, uri) } }
    )
}

/**
 * Hands a received APK to Android's installer. When this app may not install apps yet, opens the
 * "Install unknown apps" screen for it first; the person allows it once, then taps Install again.
 * The installer itself shows its confirmation and checks the signature.
 */
private fun installApk(context: Context, uri: Uri) {
    val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
    val intent = if (needsPermission) {
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
    } else {
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No installer or settings screen on this device: the file is still in Downloads / Nuvio AT.
    }
}
