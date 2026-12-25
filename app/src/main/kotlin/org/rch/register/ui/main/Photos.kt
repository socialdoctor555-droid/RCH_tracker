package org.rch.register.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.rch.register.R
import org.rch.register.data.db.PregnantWomanEntity
import org.rch.register.di.AppContainer
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.viewmodel.PwDetailViewModel
import java.io.File

private val secureFullScreen =
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, securePolicy = SecureFlagPolicy.SecureOn)

@Composable
fun AadhaarPhotos(
    container: AppContainer,
    model: PwDetailViewModel,
    woman: PregnantWomanEntity,
    showHeader: Boolean = true,
) {
    val context = LocalContext.current
    val colors = Pink.colors
    val busy by model.busy.collectAsStateWithLifecycle()
    var front by rememberSaveable { mutableStateOf(true) }
    var camera by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf(false) }

    // Removes captures left behind if the app was killed mid-save.
    LaunchedEffect(Unit) {
        context.cacheDir.listFiles()?.filter { it.name.startsWith("capture_") }?.forEach { it.delete() }
    }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) model.attachPicked(front, uri)
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        camera = granted
        problem = !granted
    }
    fun choose() = pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    fun capture() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            camera = true
        } else permission.launch(Manifest.permission.CAMERA)
    }

    InsetGroupedSection(header = if (showHeader) stringResource(R.string.sec_id_docs) else null) {
        row {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PinkText(stringResource(R.string.consent_noted), Modifier.weight(1f))
                CupertinoSwitch(woman.aadhaarConsentRecorded, { model.setConsent(it) }, enabled = !busy)
            }
        }
        for (isFront in listOf(true, false)) {
            val name = if (isFront) woman.aadhaarFrontPhotoPath else woman.aadhaarBackPhotoPath
            row {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        PinkText(stringResource(if (isFront) R.string.photo_front else R.string.photo_back), style = PinkType.headline)
                        Pill(
                            stringResource(if (name != null) R.string.id_photo_attached else R.string.id_photo_none),
                            if (name != null) colors.noRisk else Tone(colors.textSecondary, colors.muted),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (name == null) {
                            CupertinoButton(
                                stringResource(R.string.photo_camera), { front = isFront; capture() },
                                Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy, icon = R.drawable.ic_camera,
                            )
                            CupertinoButton(
                                stringResource(R.string.photo_pick), { front = isFront; choose() },
                                Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy,
                            )
                        } else {
                            CupertinoButton(
                                stringResource(R.string.photo_view), { front = isFront; viewing = name },
                                Modifier.fillMaxWidth(), ButtonKind.SOFT, enabled = !busy,
                            )
                        }
                    }
                }
            }
        }
    }

    if (busy) Box(Modifier.fillMaxWidth(), Alignment.Center) { CupertinoSpinner() }
    if (problem) PinkText(stringResource(R.string.photo_error), style = PinkType.footnote, color = colors.highRisk.ink)

    viewing?.let { name ->
        PhotoViewer(
            container, name, onClose = { viewing = null },
            onCamera = { viewing = null; capture() }, onPick = { viewing = null; choose() },
            onDelete = { viewing = null; model.deletePhoto(front) },
        )
    }
    if (camera) CameraCapture(
        container,
        onClose = { camera = false },
        onPhoto = { camera = false; model.attachCapture(front, it) },
        onError = { camera = false; problem = true },
    )
}

@Composable
private fun CameraCapture(
    container: AppContainer, onClose: () -> Unit, onPhoto: (File) -> Unit, onError: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var taking by remember { mutableStateOf(false) }
    val controller = remember {
        LifecycleCameraController(context).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE) }
    }
    DisposableEffect(owner) {
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    Dialog(onDismissRequest = onClose, properties = secureFullScreen) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            AndroidView(
                { PreviewView(it).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FIT_CENTER } },
                Modifier.weight(1f).fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CupertinoButton(stringResource(R.string.photo_close), onClose, Modifier.weight(1f), ButtonKind.SOFT)
                CupertinoButton(
                    text = stringResource(R.string.photo_take),
                    onClick = {
                        val file = container.photos.newTempFile()
                        val callback = object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(results: ImageCapture.OutputFileResults) = onPhoto(file)
                            override fun onError(exception: ImageCaptureException) {
                                file.delete()
                                onError()
                            }
                        }
                        try {
                            taking = true
                            controller.takePicture(
                                ImageCapture.OutputFileOptions.Builder(file).build(),
                                ContextCompat.getMainExecutor(context), callback,
                            )
                        } catch (_: IllegalStateException) {
                            // The camera is still starting; let the user tap again.
                            file.delete()
                            taking = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.PRIMARY,
                    enabled = !taking,
                    icon = R.drawable.ic_camera,
                )
            }
        }
    }
}

@Composable
private fun PhotoViewer(
    container: AppContainer, name: String, onClose: () -> Unit,
    onCamera: () -> Unit, onPick: () -> Unit, onDelete: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(null, name) {
        value = runCatching { container.repository.loadPhoto(name) }.getOrNull()
    }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var confirming by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onClose, properties = secureFullScreen) {
        Column(Modifier.fillMaxSize().background(Pink.colors.canvas).safeDrawingPadding()) {
            Box(
                Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                },
                Alignment.Center,
            ) {
                bitmap?.let {
                    Image(
                        it.asImageBitmap(), null,
                        Modifier.fillMaxSize().graphicsLayer(
                            scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y,
                        ),
                    )
                } ?: CupertinoSpinner()
            }
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CupertinoButton(
                        "${stringResource(R.string.action_replace)}: ${stringResource(R.string.photo_camera)}",
                        onCamera, Modifier.weight(1f), ButtonKind.SOFT,
                    )
                    CupertinoButton(
                        "${stringResource(R.string.action_replace)}: ${stringResource(R.string.photo_pick)}",
                        onPick, Modifier.weight(1f), ButtonKind.SOFT,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CupertinoButton(stringResource(R.string.photo_close), onClose, Modifier.weight(1f), ButtonKind.SOFT)
                    CupertinoButton(
                        stringResource(if (confirming) R.string.photo_delete_confirm else R.string.action_delete),
                        { if (confirming) onDelete() else confirming = true },
                        Modifier.weight(1f), ButtonKind.DESTRUCTIVE,
                    )
                }
            }
        }
    }
}
