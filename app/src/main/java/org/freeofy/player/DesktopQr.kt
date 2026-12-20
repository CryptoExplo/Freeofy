// SPDX-License-Identifier: AGPL-3.0-only
@file:Suppress("DEPRECATION")

package org.freeofy.player

import android.hardware.Camera
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal data class DesktopQr(val addresses: List<String>, val key: String) {
    // Only the authenticated certificate fingerprint goes over UDP. The invitation
    // itself stays on the screens until the computer verifies the TLS peer.
    fun response(fingerprint: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(), "HmacSHA256"))
        return fingerprint + "." + mac.doFinal(fingerprint.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun announce(source: InetAddress, fingerprint: String) {
        val bytes = response(fingerprint).toByteArray()
        DatagramSocket(0, source).use { socket ->
            for (address in addresses) {
                runCatching { socket.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(address), 39522)) }
            }
        }
    }
}

internal fun parseDesktopQr(text: String): DesktopQr? {
    val parts = text.split('|')
    if (parts.size != 3 || parts[0] != "Freeofy1" || !parts[2].matches(Regex("[a-f0-9]{64}"))) return null
    val addresses = parts[1].split(',')
    if (addresses.size !in 1..8) return null
    for (address in addresses) {
        val host = address.split('.')
        if (host.size != 4 || host.any { octet ->
            val number = octet.toIntOrNull() ?: return null
            number !in 0..255 || number.toString() != octet
        }) return null
        if (host[0] != "10" && !(host[0] == "192" && host[1] == "168") &&
            !(host[0] == "172" && host[1].toInt() in 16..31)) return null
    }
    return DesktopQr(addresses, parts[2])
}

private fun decodeQr(bytes: ByteArray, width: Int, height: Int): String? {
    val source = PlanarYUVLuminanceSource(bytes, width, height, 0, 0, width, height, false)
    return try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: ReaderException) { null }
}

// The platform preview API supplies NV21 frames without requiring Play services.
// Request one frame at a time and release the camera whenever the activity pauses.
@Composable
internal fun ScanDesktop(ctx: MainActivity, dismiss: () -> Unit, scanned: (DesktopQr) -> Unit) {
    var preview by remember { mutableStateOf<SurfaceHolder?>(null) }
    var hint by remember { mutableStateOf("Scan the code in Phone sync on your own computer.") }
    LaunchedEffect(preview) {
        val surface = preview ?: return@LaunchedEffect
        ctx.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                val info = Camera.CameraInfo()
                val rear = (0 until Camera.getNumberOfCameras()).first {
                    Camera.getCameraInfo(it, info)
                    info.facing == Camera.CameraInfo.CAMERA_FACING_BACK
                }
                val camera = Camera.open(rear)
                try {
                    val rotation = when (ctx.windowManager.defaultDisplay.rotation) {
                        Surface.ROTATION_90 -> 90
                        Surface.ROTATION_180 -> 180
                        Surface.ROTATION_270 -> 270
                        else -> 0
                    }
                    camera.setDisplayOrientation((info.orientation - rotation + 360) % 360)
                    camera.parameters = camera.parameters.apply {
                        if (Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE in supportedFocusModes.orEmpty())
                            focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
                    }
                    camera.setPreviewDisplay(surface)
                    camera.startPreview()
                    val size = camera.parameters.previewSize
                    while (isActive) {
                        val frame = suspendCancellableCoroutine<ByteArray> { pending ->
                            camera.setOneShotPreviewCallback { data, _ ->
                                if (pending.isActive) pending.resumeWith(Result.success(data))
                            }
                        }
                        val text = withContext(Dispatchers.Default) { decodeQr(frame, size.width, size.height) }
                        if (text != null) {
                            val qr = parseDesktopQr(text)
                            if (qr != null) {
                                scanned(qr)
                                break
                            }
                            hint = "Use a Freeofy desktop pairing code."
                        }
                        delay(120)
                    }
                } finally { camera.release() }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { hint = "Camera unavailable. Close this window and use Pair desktop." }
        }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Scan desktop QR code") },
        text = {
            Column {
                Text(hint)
                AndroidView(modifier = Modifier.fillMaxWidth().aspectRatio(0.75f), factory = { context ->
                    SurfaceView(context).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(value: SurfaceHolder) { preview = value }
                            override fun surfaceChanged(value: SurfaceHolder, format: Int, w: Int, h: Int) {}
                            override fun surfaceDestroyed(value: SurfaceHolder) { preview = null }
                        })
                    }
                })
            }
        }, confirmButton = { TextButton(dismiss) { Text("Cancel") } })
}
