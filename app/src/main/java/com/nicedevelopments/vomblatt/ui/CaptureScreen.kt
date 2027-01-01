package com.nicedevelopments.vomblatt.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.nicedevelopments.vomblatt.ui.theme.Type
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.nicedevelopments.vomblatt.data.Library
import com.nicedevelopments.vomblatt.model.Sharpness
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.nicedevelopments.vomblatt.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/**
 * Eigene Kamera für ein- und mehrseitige Stücke. Nach dem Auslösen: Foto prüfen – „Nochmal“, ✓ (fertig) oder
 * + (weitere Seite). Das + ist ausgegraut, solange noch kein Foto gemacht ist.
 * [newFile] liefert die Zieldatei je Foto, [onDone] bekommt alle Seiten in Reihenfolge. [onShot] meldet jedes Foto (mit der
 * Seite davor) schon beim Auslösen, [onRetake] ein verworfenes.
 */
@Composable
fun CaptureScreen(newFile: () -> File, onDone: (List<File>) -> Unit, onCancel: () -> Unit, onShot: (File, File?) -> Unit = { _, _ -> }, onRetake: (File) -> Unit = {}) {
    val ink = LocalInk.current
    val ctx = LocalContext.current
    val pro = com.nicedevelopments.vomblatt.pro.rememberPro()
    val owner = LocalLifecycleOwner.current
    val pages = remember { mutableStateListOf<File>() }
    var review by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var warning by remember { mutableStateOf<Int?>(null) }
    var ready by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var blocked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        // zweimal abgelehnt: Android fragt nicht mehr, dann hilft nur die Systemeinstellung
        blocked = !it && (ctx as? android.app.Activity)?.let { a -> !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(a, Manifest.permission.CAMERA) } == true
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }

    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
    val previewView = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FIT_CENTER } }
    // Beim Prüfen des Fotos ruht die Kamera: Sie nähme der Erkennung, die schon läuft, ein Drittel des Tempos
    val live = granted && review == null
    DisposableEffect(live) {
        var provider: ProcessCameraProvider? = null
        if (live) {
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                if (review == null) runCatching {
                    val p = future.get(); provider = p
                    val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                    p.unbindAll()
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                    ready = true; error = null
                }.onFailure { error = R.string.err_camera; android.util.Log.w("VomBlatt", "Kamera", it) }
            }, ContextCompat.getMainExecutor(ctx))
        }
        onDispose { ready = false; runCatching { provider?.unbindAll() } }
    }

    // Wird die Kamera verlassen, während das Foto noch gespeichert wird, gehört es niemandem mehr
    val open = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    DisposableEffect(Unit) { onDispose { open.set(false) } }

    fun shoot() {
        if (busy) return
        busy = true; error = null
        val f = newFile()
        capture.takePicture(ImageCapture.OutputFileOptions.Builder(f).build(), ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (!open.get()) { f.delete(); return }
                    // Testfassung: Liegt files/shot.jpg da, gilt dieses Bild als aufgenommen (Ablauf ohne echtes Blatt prüfen)
                    if (com.nicedevelopments.vomblatt.BuildConfig.DEBUG) File(ctx.filesDir, "shot.jpg").takeIf { it.exists() }?.copyTo(f, overwrite = true)
                    busy = false; review = f; onShot(f, pages.lastOrNull())
                }
                override fun onError(e: ImageCaptureException) { busy = false; error = R.string.err_photo_save; android.util.Log.w("VomBlatt", "Foto", e) }
            })
    }

    val leave = { onCancel(); pages.forEach { it.delete() }; review?.delete() }
    val tryLeave = { if (pages.isNotEmpty() || review != null) confirmLeave = true else leave() }
    androidx.activity.compose.BackHandler { tryLeave() }
    if (confirmLeave) AlertDialog(
        onDismissRequest = { confirmLeave = false },
        title = { Text(stringResource(R.string.capture_discard), style = Type.item) },
        text = { Text(stringResource(R.string.capture_discard_body), style = Type.body) },
        confirmButton = { TextButton({ confirmLeave = false; leave() }) { Text(stringResource(R.string.discard), color = ink.warn) } },
        dismissButton = { TextButton({ confirmLeave = false }) { Text(stringResource(R.string.keep)) } },
    )

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        // Querformat: Bedienleiste rechts, das Bild bekommt die ganze Höhe
        val side = maxWidth > maxHeight
        // Die App dreht sich ohne Neustart – der Kamera die neue Lage sagen, sonst liegt das Foto auf der Seite
        val view = androidx.compose.ui.platform.LocalView.current
        LaunchedEffect(side, ready) { view.display?.let { capture.targetRotation = it.rotation } }
        // Von einer Querlage in die andere ändert sich die Größe nicht – das meldet nur das Display
        DisposableEffect(view) {
            val displays = ctx.getSystemService(android.hardware.display.DisplayManager::class.java)
            val turned = object : android.hardware.display.DisplayManager.DisplayListener {
                override fun onDisplayAdded(id: Int) {}
                override fun onDisplayRemoved(id: Int) {}
                override fun onDisplayChanged(id: Int) { view.display?.takeIf { it.displayId == id }?.let { capture.targetRotation = it.rotation } }
            }
            displays.registerDisplayListener(turned, android.os.Handler(android.os.Looper.getMainLooper()))
            onDispose { displays.unregisterDisplayListener(turned) }
        }
        val shown = review
        val area = if (side) Modifier.fillMaxSize().clearSides().statusBarsPadding().padding(end = 120.dp) else Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(bottom = 186.dp, top = 40.dp)
        if (shown != null) {
            val bmp by produceState<android.graphics.Bitmap?>(null, shown) {
                value = withContext(Dispatchers.IO) { runCatching { Library.decodeUpright(shown, 1800) }.getOrNull() }
            }
            // Unscharfes Foto gleich melden, solange das Blatt noch daliegt
            val blurry by produceState(false, bmp) {
                value = bmp?.let { b -> withContext(Dispatchers.Default) { runCatching { blurry(b) }.getOrDefault(false) } } ?: false
            }
            LaunchedEffect(blurry) { warning = if (blurry) R.string.photo_blurry else null }
            bmp?.let { Image(it.asImageBitmap(), stringResource(R.string.photo_of_page), area, contentScale = ContentScale.Fit) }
        } else if (granted) {
            AndroidView({ previewView }, area)
        } else {
            Column(area.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(stringResource(R.string.camera_needed), color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                PrimaryButton(stringResource(if (blocked) R.string.camera_settings else R.string.camera_allow), null, {
                    if (blocked) ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null)))
                    else ask.launch(Manifest.permission.CAMERA)
                })
            }
        }

        // Kopfzeile: Seitenzahl, darunter eine Fehlermeldung auf dunklem Grund (nicht über dem Bild verloren)
        Column(Modifier.clearSides().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                if (pages.isNotEmpty()) stringResource(R.string.capture_page_count, pages.size + 1, pages.size) else stringResource(R.string.capture_page, pages.size + 1),
                color = Color.White, fontSize = 16.sp,
            )
            (error ?: warning.takeIf { shown != null })?.let {
                Text(
                    stringResource(it), color = Color.White, fontSize = 15.sp,
                    modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xE6222222)).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        // Bedienleiste: Auslöser mittig, links Abbrechen/Nochmal, rechts + (gleich groß, gleiche Höhe);
        // ✓ direkt unter dem Auslöser, sobald es etwas zu übernehmen gibt (Platz ist immer reserviert)
        val first: @Composable () -> Unit = {
            if (shown == null) RoundButton(Icons.Outlined.Close, stringResource(R.string.cancel), { tryLeave() })
            else RoundButton(Icons.Outlined.Refresh, stringResource(R.string.retake), { onRetake(shown); shown.delete(); review = null })
        }
        val shutter: @Composable () -> Unit = {
            // Auslöser (beim Prüfen des Fotos und bis die Kamera läuft ausgegraut)
            val canShoot = granted && ready && !busy && shown == null
            val label = stringResource(R.string.take_photo)
            Box(
                Modifier.size(78.dp).alpha(if (shown == null && ready) 1f else 0.35f).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                    .padding(7.dp).clip(CircleShape)
                    .background(if (busy) Color.Gray else Color.White).clickable(enabled = canShoot, role = Role.Button) { shoot() }
                    .semantics { contentDescription = label },
            )
        }
        // + : diese Seite übernehmen, nächste fotografieren (vor dem Foto ausgegraut)
        val add: @Composable () -> Unit = {
            RoundButton(Icons.Outlined.Add, stringResource(R.string.add_page), { pro.require { shown?.let { pages.add(it); review = null } } }, enabled = shown != null)
        }
        val finish: @Composable () -> Unit = {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                if (shown != null || pages.isNotEmpty()) RoundButton(
                    Icons.Outlined.Check, stringResource(R.string.done), { onDone(if (shown != null) pages.toList() + shown else pages.toList()) },
                    // nicht, solange die neue Seite noch gespeichert wird – sie fehlte sonst im Stück
                    enabled = !busy, filled = true, color = ink.accent, size = 64.dp,
                )
            }
        }
        if (side) Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().clearSides().width(120.dp).statusBarsPadding().navigationBarsPadding().padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly,
        ) { first(); shutter(); add(); finish() }
        else Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { first(); shutter(); add() }
            Spacer(Modifier.height(16.dp))
            finish()
        }
    }
}

private fun blurry(photo: android.graphics.Bitmap): Boolean {
    val k = Sharpness.SIDE.toFloat() / minOf(photo.width, photo.height)
    val b = if (k < 0.98f) android.graphics.Bitmap.createScaledBitmap(photo, (photo.width * k).toInt(), (photo.height * k).toInt(), true) else photo
    val px = IntArray(b.width * b.height)
    b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
    for (i in px.indices) { val c = px[i]; px[i] = ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8 }
    return Sharpness.blurred(px, b.width, b.height)
}

@Composable
private fun RoundButton(
    icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true, filled: Boolean = false,
    color: Color = Color.White, size: Dp = 52.dp,
) {
    Box(
        Modifier.size(size).alpha(if (enabled) 1f else 0.35f).clip(CircleShape)
            .background(if (filled) color else Color.White.copy(alpha = 0.16f))
            .border(if (filled) 0.dp else 1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(size * 0.5f)) }
}
