package org.rch.register.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.rch.register.R
import org.rch.register.data.db.PregnantWomanEntity
import org.rch.register.data.db.displayPhotoPath
import org.rch.register.data.repository.PhotoSlot
import org.rch.register.di.AppContainer
import org.rch.register.ui.cupertino.*
import org.rch.register.ui.viewmodel.PwDetailViewModel
import java.io.File
import kotlin.math.roundToInt

private val secureFullScreen =
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
private val DocThumbShape = RoundedCornerShape(10.dp)
private val ReportThumbShape = RoundedCornerShape(12.dp)

private data class PhotoLoadState(val loading: Boolean, val bitmap: Bitmap?)

/**
 * Small circular patient avatar:
 * - Shows dedicated profile photo if captured,
 * - Otherwise falls back to Aadhaar card photo (passed via [photoPath]),
 * - Otherwise stays cleanly blank (no monogram letter).
 */
@Composable
fun PatientAvatar(
    container: AppContainer,
    photoPath: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    showCameraBadge: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = Pink.colors
    val bitmap by produceState(
        initialValue = photoPath?.let(container.repository::cachedThumbnail),
        key1 = photoPath,
    ) {
        if (value == null && photoPath != null) {
            value = runCatching { container.repository.loadThumbnail(photoPath) }.getOrNull()
        }
    }
    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }

    val clickMod = if (onClick != null) {
        Modifier.pressScaleClickable(shape = CircleShape, pressedScale = 0.94f, onClick = onClick)
    } else Modifier

    Box(modifier.size(size)) {
        Box(
            Modifier.fillMaxSize()
                .then(clickMod)
                .clip(CircleShape)
                .background(colors.field)
                .border(0.75.dp, colors.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            imageBitmap?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (showCameraBadge) {
            val badgeSize = (size * 0.38f).coerceIn(18.dp, 26.dp)
            Box(
                Modifier.align(Alignment.BottomEnd)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .border(1.5.dp, colors.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                PinkIcon(R.drawable.ic_camera, null, tint = colors.onAccent, size = badgeSize * 0.56f)
            }
        }
    }
}

/** Small rounded thumbnail preview for attached Aadhaar card photos. */
@Composable
private fun DocumentThumbnail(
    container: AppContainer,
    photoPath: String,
    onClick: () -> Unit,
) {
    val colors = Pink.colors
    val loadState by produceState(
        initialValue = container.repository.cachedThumbnail(photoPath).let { PhotoLoadState(it == null, it) },
        key1 = photoPath,
    ) {
        if (value.loading) {
            val bmp = runCatching { container.repository.loadThumbnail(photoPath) }.getOrNull()
            value = PhotoLoadState(loading = false, bitmap = bmp)
        }
    }
    val imageBitmap = remember(loadState.bitmap) { loadState.bitmap?.asImageBitmap() }
    val shape = DocThumbShape
    Box(
        Modifier.size(width = 64.dp, height = 44.dp)
            .pressScaleClickable(shape = shape, onClick = onClick)
            .clip(shape)
            .background(colors.field)
            .border(0.5.dp, colors.hairline, shape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            imageBitmap != null -> Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            loadState.loading -> CupertinoSpinner(size = 18.dp)
            else -> PinkIcon(R.drawable.ic_camera, null, tint = colors.textTertiary, size = 18.dp)
        }
    }
}

/**
 * Used during registration and edit in [WomanForm]: captures/imports Patient Profile Photo
 * and Aadhaar Card Front/Back + Consent right at registration time.
 */
@Composable
fun DraftPhotosSection(
    container: AppContainer,
    profilePhotoPath: String?,
    aadhaarFrontPath: String?,
    aadhaarBackPath: String?,
    consentRecorded: Boolean,
    busy: Boolean,
    onConsentChange: (Boolean) -> Unit,
    onCapture: (PhotoSlot, File) -> Unit,
    onPick: (PhotoSlot, Uri) -> Unit,
    onDelete: (PhotoSlot) -> Unit,
) {
    val context = LocalContext.current
    val colors = Pink.colors
    var activeSlotName by rememberSaveable { mutableStateOf(PhotoSlot.PROFILE.name) }
    var camera by remember { mutableStateOf(false) }
    var viewingSlot by remember { mutableStateOf<PhotoSlot?>(null) }
    var problem by remember { mutableStateOf(false) }

    val activeSlot = PhotoSlot.entries.firstOrNull { it.name == activeSlotName } ?: PhotoSlot.PROFILE

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            context.cacheDir.listFiles()?.filter { it.name.startsWith("capture_") }?.forEach { it.delete() }
        }
    }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) onPick(activeSlot, uri)
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        camera = granted
        problem = !granted
    }
    fun launchPick(slot: PhotoSlot) {
        activeSlotName = slot.name
        pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }
    fun launchCamera(slot: PhotoSlot) {
        activeSlotName = slot.name
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            camera = true
        } else permission.launch(Manifest.permission.CAMERA)
    }

    val effectiveProfilePath = profilePhotoPath ?: aadhaarFrontPath ?: aadhaarBackPath
    val profileStatusText = when {
        profilePhotoPath != null -> stringResource(R.string.photo_profile_saved)
        aadhaarFrontPath != null || aadhaarBackPath != null -> stringResource(R.string.photo_profile_aadhaar_default)
        else -> stringResource(R.string.photo_profile_blank)
    }

    InsetGroupedSection(header = stringResource(R.string.photo_profile)) {
        row {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PatientAvatar(
                        container = container,
                        photoPath = effectiveProfilePath,
                        size = 58.dp,
                        showCameraBadge = true,
                        onClick = {
                            if (effectiveProfilePath != null) viewingSlot = PhotoSlot.PROFILE
                            else launchCamera(PhotoSlot.PROFILE)
                        },
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        PinkText(stringResource(R.string.photo_profile), style = PinkType.headline)
                        PinkText(profileStatusText, style = PinkType.footnote, color = colors.textSecondary)
                        PinkText(stringResource(R.string.photo_profile_hint), style = PinkType.caption, color = colors.textTertiary)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CupertinoButton(
                        stringResource(R.string.photo_camera), { launchCamera(PhotoSlot.PROFILE) },
                        Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy, icon = R.drawable.ic_camera,
                    )
                    CupertinoButton(
                        stringResource(R.string.photo_pick), { launchPick(PhotoSlot.PROFILE) },
                        Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy,
                    )
                }
                if (effectiveProfilePath != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CupertinoButton(
                            stringResource(R.string.photo_view), { viewingSlot = PhotoSlot.PROFILE },
                            Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy,
                        )
                        if (profilePhotoPath != null) {
                            CupertinoButton(
                                stringResource(R.string.action_delete), { onDelete(PhotoSlot.PROFILE) },
                                Modifier.weight(1f), ButtonKind.DESTRUCTIVE, enabled = !busy,
                            )
                        }
                    }
                }
            }
        }
    }

    InsetGroupedSection(header = stringResource(R.string.sec_id_docs)) {
        row {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PinkText(stringResource(R.string.consent_noted), Modifier.weight(1f))
                CupertinoSwitch(consentRecorded, onConsentChange, enabled = !busy)
            }
        }
        val slot = PhotoSlot.AADHAAR_FRONT
        val name = aadhaarFrontPath
        row {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (name != null) {
                        DocumentThumbnail(container, name) { viewingSlot = slot }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PinkText(stringResource(R.string.photo_front), style = PinkType.headline)
                        Pill(
                            stringResource(if (name != null) R.string.id_photo_attached else R.string.id_photo_none),
                            if (name != null) colors.noRisk else Tone(colors.textSecondary, colors.muted),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (name == null) {
                        CupertinoButton(
                            stringResource(R.string.photo_camera), { launchCamera(slot) },
                            Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy, icon = R.drawable.ic_camera,
                        )
                        CupertinoButton(
                            stringResource(R.string.photo_pick), { launchPick(slot) },
                            Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy,
                        )
                    } else {
                        CupertinoButton(
                            stringResource(R.string.photo_view), { viewingSlot = slot },
                            Modifier.fillMaxWidth(), ButtonKind.SOFT, enabled = !busy,
                        )
                    }
                }
            }
        }
    }

    if (busy) Box(Modifier.fillMaxWidth(), Alignment.Center) { CupertinoSpinner() }
    if (problem) PinkText(stringResource(R.string.photo_error), style = PinkType.footnote, color = colors.highRisk.ink)

    viewingSlot?.let { slot ->
        val path = when (slot) {
            PhotoSlot.PROFILE -> effectiveProfilePath
            PhotoSlot.AADHAAR_FRONT -> aadhaarFrontPath
            PhotoSlot.AADHAAR_BACK -> aadhaarBackPath
        }
        val canDelete = when (slot) {
            PhotoSlot.PROFILE -> profilePhotoPath != null
            PhotoSlot.AADHAAR_FRONT -> aadhaarFrontPath != null
            PhotoSlot.AADHAAR_BACK -> aadhaarBackPath != null
        }
        if (path != null) {
            PhotoViewer(
                container = container,
                name = path,
                onClose = { viewingSlot = null },
                onCamera = { viewingSlot = null; launchCamera(slot) },
                onPick = { viewingSlot = null; launchPick(slot) },
                onDelete = if (canDelete) ({ viewingSlot = null; onDelete(slot) }) else null,
            )
        } else {
            viewingSlot = null
        }
    }

    if (camera) CameraCapture(
        container = container,
        onClose = { camera = false },
        onPhoto = { camera = false; onCapture(activeSlot, it) },
        onError = { camera = false; problem = true },
    )
}

/**
 * Compact Patient Profile Photo card shown inside [AncForm] so the ANM can capture or update
 * the small patient profile photo right during an ANC visit.
 */
@Composable
fun AncProfilePhotoCard(
    container: AppContainer,
    model: PwDetailViewModel,
    woman: PregnantWomanEntity,
) {
    val context = LocalContext.current
    val colors = Pink.colors
    val busy by model.busy.collectAsStateWithLifecycle()
    var camera by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) model.attachPicked(PhotoSlot.PROFILE, uri)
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

    val displayPath = woman.displayPhotoPath()
    val statusText = when {
        woman.profilePhotoPath != null -> stringResource(R.string.photo_profile_saved)
        displayPath != null -> stringResource(R.string.photo_profile_aadhaar_default)
        else -> stringResource(R.string.photo_profile_blank)
    }

    InsetGroupedSection(header = stringResource(R.string.photo_profile)) {
        row {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PatientAvatar(
                        container = container,
                        photoPath = displayPath,
                        size = 52.dp,
                        showCameraBadge = true,
                        onClick = { if (displayPath != null) viewing = true else capture() },
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        PinkText(woman.name, style = PinkType.headline)
                        PinkText(statusText, style = PinkType.footnote, color = colors.textSecondary)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CupertinoButton(
                        stringResource(R.string.photo_camera), ::capture,
                        Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy, icon = R.drawable.ic_camera,
                    )
                    CupertinoButton(
                        stringResource(R.string.photo_pick), ::choose,
                        Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy,
                    )
                }
            }
        }
    }

    if (problem) PinkText(stringResource(R.string.photo_error), style = PinkType.footnote, color = colors.highRisk.ink)

    if (viewing && displayPath != null) {
        PhotoViewer(
            container = container,
            name = displayPath,
            onClose = { viewing = false },
            onCamera = { viewing = false; capture() },
            onPick = { viewing = false; choose() },
            onDelete = if (woman.profilePhotoPath != null) ({ viewing = false; model.deletePhoto(PhotoSlot.PROFILE) }) else null,
        )
    }
    if (camera) CameraCapture(
        container = container,
        onClose = { camera = false },
        onPhoto = { camera = false; model.attachCapture(PhotoSlot.PROFILE, it) },
        onError = { camera = false; problem = true },
    )
}

/**
 * Bottom sheet opened when tapping the patient's circular avatar on [DetailScreen].
 * Lets the ANM capture, pick from Gallery, zoom/view, or remove the dedicated profile photo.
 */
@Composable
fun ProfilePhotoSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    container: AppContainer,
    model: PwDetailViewModel,
    woman: PregnantWomanEntity,
) {
    val context = LocalContext.current
    val colors = Pink.colors
    val busy by model.busy.collectAsStateWithLifecycle()
    var camera by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            model.attachPicked(PhotoSlot.PROFILE, uri)
            onDismiss()
        }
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

    val displayPath = woman.displayPhotoPath()
    val statusText = when {
        woman.profilePhotoPath != null -> stringResource(R.string.photo_profile_saved)
        displayPath != null -> stringResource(R.string.photo_profile_aadhaar_default)
        else -> stringResource(R.string.photo_profile_blank)
    }

    CupertinoSheet(visible = visible, onDismiss = onDismiss, title = stringResource(R.string.photo_profile)) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PatientAvatar(
                container = container,
                photoPath = displayPath,
                size = 96.dp,
                onClick = if (displayPath != null) ({ viewing = true }) else null,
            )
            PinkText(statusText, style = PinkType.footnote, color = colors.textSecondary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.photo_camera), { onDismiss(); capture() },
                    Modifier.weight(1f), ButtonKind.PRIMARY, enabled = !busy, icon = R.drawable.ic_camera,
                )
                CupertinoButton(
                    stringResource(R.string.photo_pick), { choose() },
                    Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy,
                )
            }
            if (displayPath != null) {
                CupertinoButton(
                    stringResource(R.string.photo_view), { onDismiss(); viewing = true },
                    Modifier.fillMaxWidth(), ButtonKind.SOFT, enabled = !busy,
                )
            }
            if (woman.profilePhotoPath != null) {
                CupertinoButton(
                    stringResource(R.string.photo_profile_remove),
                    { model.deletePhoto(PhotoSlot.PROFILE); onDismiss() },
                    Modifier.fillMaxWidth(), ButtonKind.DESTRUCTIVE, enabled = !busy,
                )
            }
            if (problem) PinkText(stringResource(R.string.photo_error), style = PinkType.footnote, color = colors.highRisk.ink)
        }
    }

    if (viewing && displayPath != null) {
        PhotoViewer(
            container = container,
            name = displayPath,
            onClose = { viewing = false },
            onCamera = { viewing = false; capture() },
            onPick = { viewing = false; choose() },
            onDelete = if (woman.profilePhotoPath != null) ({ viewing = false; model.deletePhoto(PhotoSlot.PROFILE) }) else null,
        )
    }
    if (camera) CameraCapture(
        container = container,
        onClose = { camera = false },
        onPhoto = { camera = false; model.attachCapture(PhotoSlot.PROFILE, it) },
        onError = { camera = false; problem = true },
    )
}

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
    var camera by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf(false) }

    // Removes captures left behind if the app was killed mid-save.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            context.cacheDir.listFiles()?.filter { it.name.startsWith("capture_") }?.forEach { it.delete() }
        }
    }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) model.attachPicked(PhotoSlot.AADHAAR_FRONT, uri)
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
        val name = woman.aadhaarFrontPhotoPath
        row {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (name != null) {
                        DocumentThumbnail(container, name) { viewing = name }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PinkText(stringResource(R.string.photo_front), style = PinkType.headline)
                        Pill(
                            stringResource(if (name != null) R.string.id_photo_attached else R.string.id_photo_none),
                            if (name != null) colors.noRisk else Tone(colors.textSecondary, colors.muted),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (name == null) {
                        CupertinoButton(
                            stringResource(R.string.photo_camera), ::capture,
                            Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy, icon = R.drawable.ic_camera,
                        )
                        CupertinoButton(
                            stringResource(R.string.photo_pick), ::choose,
                            Modifier.weight(1f), ButtonKind.SOFT, enabled = !busy,
                        )
                    } else {
                        CupertinoButton(
                            stringResource(R.string.photo_view), { viewing = name },
                            Modifier.fillMaxWidth(), ButtonKind.SOFT, enabled = !busy,
                        )
                    }
                }
            }
        }
    }

    if (busy) Box(Modifier.fillMaxWidth(), Alignment.Center) { CupertinoSpinner() }
    if (problem) PinkText(stringResource(R.string.photo_error), style = PinkType.footnote, color = colors.highRisk.ink)

    viewing?.let { name ->
        PhotoViewer(
            container = container,
            name = name,
            onClose = { viewing = null },
            onCamera = { viewing = null; capture() },
            onPick = { viewing = null; choose() },
            onDelete = { viewing = null; model.deletePhoto(PhotoSlot.AADHAAR_FRONT) },
        )
    }
    if (camera) CameraCapture(
        container = container,
        onClose = { camera = false },
        onPhoto = { camera = false; model.attachCapture(PhotoSlot.AADHAAR_FRONT, it) },
        onError = { camera = false; problem = true },
    )
}

/** Portrait page card thumbnail with page badge (P1, P2, P3...) for multi-page visit reports. */
@Composable
private fun ReportPageThumbnail(
    container: AppContainer,
    photoPath: String,
    pageNumber: Int,
    onClick: () -> Unit,
) {
    val colors = Pink.colors
    val loadState by produceState(
        initialValue = container.repository.cachedThumbnail(photoPath).let { PhotoLoadState(it == null, it) },
        key1 = photoPath,
    ) {
        if (value.loading) {
            val bmp = runCatching { container.repository.loadThumbnail(photoPath) }.getOrNull()
            value = PhotoLoadState(loading = false, bitmap = bmp)
        }
    }
    val imageBitmap = remember(loadState.bitmap) { loadState.bitmap?.asImageBitmap() }
    val shape = ReportThumbShape
    Box(
        Modifier.size(width = 82.dp, height = 106.dp)
            .pressScaleClickable(shape = shape, onClick = onClick)
            .clip(shape)
            .background(colors.field)
            .border(0.75.dp, colors.hairline, shape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            imageBitmap != null -> Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            loadState.loading -> CupertinoSpinner(size = 18.dp)
            else -> PinkIcon(R.drawable.ic_camera, null, tint = colors.textTertiary, size = 20.dp)
        }

        Box(
            Modifier.align(Alignment.BottomStart)
                .padding(5.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.68f))
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            PinkText(
                stringResource(R.string.photo_page_short, pageNumber),
                style = PinkType.caption.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
    }
}

/**
 * Multi-page lab reports & documents attachment card placed directly below visit & vitals
 * inside ANC, PNC, and HBNC visit forms. Supports adding 3-4+ pages via Camera or multi-pick Gallery.
 */
@Composable
fun VisitReportPhotosSection(
    container: AppContainer,
    photoPaths: List<String>,
    busy: Boolean,
    onCapture: (File) -> Unit,
    onPickMultiple: (List<Uri>) -> Unit,
    onReplaceCapture: (Int, File) -> Unit,
    onReplacePick: (Int, Uri) -> Unit,
    onDelete: (Int) -> Unit,
) {
    val context = LocalContext.current
    val colors = Pink.colors
    var camera by remember { mutableStateOf(false) }
    var replaceIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var viewingIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var problem by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            context.cacheDir.listFiles()?.filter { it.name.startsWith("capture_") }?.forEach { it.delete() }
        }
    }

    val pickMultiple = rememberLauncherForActivityResult(PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) onPickMultiple(uris)
    }
    val pickReplace = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        val idx = replaceIndex
        replaceIndex = null
        if (uri != null && idx != null && idx in photoPaths.indices) {
            onReplacePick(idx, uri)
        }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        camera = granted
        problem = !granted
    }

    fun launchCamera(targetReplaceIdx: Int? = null) {
        replaceIndex = targetReplaceIdx
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            camera = true
        } else permission.launch(Manifest.permission.CAMERA)
    }

    fun launchPickAdd() {
        replaceIndex = null
        pickMultiple.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }

    fun launchPickReplace(idx: Int) {
        replaceIndex = idx
        pickReplace.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }

    val countBadgeText = when (photoPaths.size) {
        0 -> stringResource(R.string.visit_reports_none)
        1 -> stringResource(R.string.visit_reports_count_one)
        else -> stringResource(R.string.visit_reports_count_many, photoPaths.size)
    }

    InsetGroupedSection(header = stringResource(R.string.sec_visit_reports)) {
        row {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PinkText(
                        stringResource(R.string.visit_reports_title),
                        Modifier.weight(1f),
                        style = PinkType.headline,
                    )
                    Pill(
                        countBadgeText,
                        if (photoPaths.isNotEmpty()) colors.noRisk else Tone(colors.textSecondary, colors.muted),
                    )
                }
                PinkText(
                    stringResource(R.string.visit_reports_hint),
                    style = PinkType.caption,
                    color = colors.textSecondary,
                )

                if (photoPaths.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        photoPaths.forEachIndexed { index, path ->
                            ReportPageThumbnail(
                                container = container,
                                photoPath = path,
                                pageNumber = index + 1,
                                onClick = { viewingIndex = index },
                            )
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CupertinoButton(
                        stringResource(R.string.photo_camera),
                        { launchCamera(null) },
                        Modifier.weight(1f),
                        ButtonKind.SOFT,
                        enabled = !busy,
                        icon = R.drawable.ic_camera,
                    )
                    CupertinoButton(
                        stringResource(R.string.photo_pick),
                        ::launchPickAdd,
                        Modifier.weight(1f),
                        ButtonKind.SOFT,
                        enabled = !busy,
                    )
                }
            }
        }
    }

    if (busy) Box(Modifier.fillMaxWidth(), Alignment.Center) { CupertinoSpinner() }
    if (problem) PinkText(stringResource(R.string.photo_error), style = PinkType.footnote, color = colors.highRisk.ink)

    viewingIndex?.let { idx ->
        if (idx in photoPaths.indices) {
            PhotoViewer(
                container = container,
                name = photoPaths[idx],
                onClose = { viewingIndex = null },
                onCamera = { viewingIndex = null; launchCamera(idx) },
                onPick = { viewingIndex = null; launchPickReplace(idx) },
                onDelete = {
                    val newSize = photoPaths.size - 1
                    onDelete(idx)
                    viewingIndex = when {
                        newSize <= 0 -> null
                        idx >= newSize -> newSize - 1
                        else -> idx
                    }
                },
                pageNumber = idx + 1,
                pageCount = photoPaths.size,
                onPrevPage = if (idx > 0) ({ viewingIndex = idx - 1 }) else null,
                onNextPage = if (idx < photoPaths.lastIndex) ({ viewingIndex = idx + 1 }) else null,
            )
        } else {
            viewingIndex = null
        }
    }

    if (camera) CameraCapture(
        container = container,
        onClose = { camera = false; replaceIndex = null },
        onPhoto = { file ->
            camera = false
            val idx = replaceIndex
            replaceIndex = null
            if (idx != null && idx in photoPaths.indices) {
                onReplaceCapture(idx, file)
            } else {
                onCapture(file)
            }
        },
        onError = { camera = false; replaceIndex = null; problem = true },
    )
}

@Composable
internal fun CameraCapture(
    container: AppContainer,
    onClose: () -> Unit,
    onPhoto: (File) -> Unit,
    onError: () -> Unit,
    showCameraFlip: Boolean = false,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var taking by remember { mutableStateOf(false) }
    var useFront by remember { mutableStateOf(false) }
    val controller = remember {
        LifecycleCameraController(context).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE) }
    }
    DisposableEffect(owner) {
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    Dialog(onDismissRequest = onClose, properties = secureFullScreen) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    { PreviewView(it).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FIT_CENTER } },
                    Modifier.fillMaxSize(),
                )
                if (showCameraFlip) {
                    val flipLabel = stringResource(R.string.prof_camera_flip)
                    Row(
                        Modifier.align(Alignment.TopEnd)
                            .padding(14.dp)
                            .pressScaleClickable(
                                enabled = !taking,
                                onClickLabel = flipLabel,
                                shape = CircleShape,
                            ) {
                                val nextFront = !useFront
                                val target = if (nextFront) CameraSelector.DEFAULT_FRONT_CAMERA
                                else CameraSelector.DEFAULT_BACK_CAMERA
                                runCatching {
                                    controller.cameraSelector = target
                                    useFront = nextFront
                                }
                            }
                            .background(Color.Black.copy(alpha = 0.62f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PinkIcon(R.drawable.ic_sync, null, tint = Color.White, size = 16.dp)
                        PinkText(flipLabel, style = PinkType.caption, color = Color.White)
                    }
                }
            }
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

private fun clampOffset(raw: Offset, targetScale: Float, size: IntSize): Offset {
    if (targetScale <= 1.01f || size.width == 0 || size.height == 0) return Offset.Zero
    val maxX = (size.width * (targetScale - 1f)) / 2f
    val maxY = (size.height * (targetScale - 1f)) / 2f
    return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
}

@Composable
internal fun PhotoViewer(
    container: AppContainer,
    name: String,
    onClose: () -> Unit,
    onCamera: () -> Unit,
    onPick: () -> Unit,
    onDelete: (() -> Unit)?,
    pageNumber: Int? = null,
    pageCount: Int? = null,
    onPrevPage: (() -> Unit)? = null,
    onNextPage: (() -> Unit)? = null,
) {
    val colors = Pink.colors
    val loadState by produceState(PhotoLoadState(loading = true, bitmap = null), name) {
        val bmp = runCatching { container.repository.loadPhoto(name) }.getOrNull()
        value = PhotoLoadState(loading = false, bitmap = bmp)
    }
    val imageBitmap = remember(loadState.bitmap) { loadState.bitmap?.asImageBitmap() }
    var scale by remember(name) { mutableFloatStateOf(1f) }
    var offset by remember(name) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var confirming by remember(name) { mutableStateOf(false) }

    fun applyZoom(newScale: Float) {
        val clamped = newScale.coerceIn(1f, 6f)
        scale = if (clamped <= 1.02f) 1f else clamped
        offset = clampOffset(offset, scale, boxSize)
    }

    val blurEnabled = LocalBlurEnabled.current
    Dialog(onDismissRequest = onClose, properties = secureFullScreen) {
        DialogBackdropBlurEffect(radiusDp = 22.dp)
        Column(
            Modifier.fillMaxSize()
                .background(if (blurEnabled) colors.canvas.copy(alpha = 0.88f) else colors.canvas)
                .safeDrawingPadding(),
        ) {
            Box(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = if (blurEnabled) 0.82f else 0.94f))
                    .clipToBounds()
                    .onSizeChanged {
                        boxSize = it
                        offset = clampOffset(offset, scale, it)
                    }
                    .pointerInput(name) {
                        detectTapGestures(
                            onDoubleTap = { tap ->
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    val target = 2.5f
                                    val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                                    val shift = (center - tap) * (target - 1f)
                                    scale = target
                                    offset = clampOffset(shift, target, boxSize)
                                }
                            },
                        )
                    }
                    .pointerInput(name) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 6f)
                            val finalScale = if (nextScale <= 1.02f) 1f else nextScale
                            scale = finalScale
                            offset = if (finalScale == 1f) Offset.Zero else clampOffset(offset + pan, finalScale, boxSize)
                        }
                    },
                Alignment.Center,
            ) {
                when {
                    imageBitmap != null -> Image(
                        bitmap = imageBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                    )
                    loadState.loading -> CupertinoSpinner()
                    else -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        PinkIcon(R.drawable.ic_warning, null, tint = Color.White.copy(alpha = 0.72f), size = 32.dp)
                        PinkText(
                            stringResource(R.string.photo_error),
                            style = PinkType.footnote,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                }

                // Floating page bar for multi-page lab reports & documents
                if (pageNumber != null && pageCount != null && pageCount > 1) {
                    Row(
                        Modifier.align(Alignment.TopCenter)
                            .padding(top = 14.dp)
                            .clip(CircleShape)
                            .background(colors.surface.copy(alpha = 0.92f))
                            .border(0.5.dp, colors.hairline, CircleShape)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.heightIn(min = 32.dp)
                                .pressScaleClickable(enabled = onPrevPage != null, shape = CircleShape) {
                                    onPrevPage?.invoke()
                                }
                                .background(if (onPrevPage != null) colors.accentSoft else colors.muted.copy(alpha = 0.5f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PinkText(
                                stringResource(R.string.photo_page_prev),
                                style = PinkType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = if (onPrevPage != null) colors.accentDeep else colors.textTertiary,
                            )
                        }
                        PinkText(
                            stringResource(R.string.photo_page_indicator, pageNumber, pageCount),
                            Modifier.padding(horizontal = 8.dp),
                            style = PinkType.stat.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                        )
                        Box(
                            Modifier.heightIn(min = 32.dp)
                                .pressScaleClickable(enabled = onNextPage != null, shape = CircleShape) {
                                    onNextPage?.invoke()
                                }
                                .background(if (onNextPage != null) colors.accentSoft else colors.muted.copy(alpha = 0.5f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PinkText(
                                stringResource(R.string.photo_page_next),
                                style = PinkType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = if (onNextPage != null) colors.accentDeep else colors.textTertiary,
                            )
                        }
                    }
                }

                // Floating zoom controls (Zoom Out / Zoom % Reset / Zoom In)
                Row(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                        .clip(CircleShape)
                        .background(colors.surface.copy(alpha = 0.92f))
                        .border(0.5.dp, colors.hairline, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val canOut = scale > 1.02f
                    val canIn = scale < 5.95f
                    Box(
                        Modifier.size(36.dp)
                            .pressScaleClickable(
                                enabled = canOut,
                                shape = CircleShape,
                                onClickLabel = stringResource(R.string.photo_zoom_out),
                            ) { applyZoom(scale / 1.5f) }
                            .background(if (canOut) colors.accentSoft else colors.muted.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PinkText(
                            "−",
                            style = PinkType.title,
                            color = if (canOut) colors.accentDeep else colors.textTertiary,
                        )
                    }

                    Box(
                        Modifier.pressScaleClickable(
                            shape = CircleShape,
                            onClickLabel = stringResource(R.string.photo_zoom_reset),
                        ) { scale = 1f; offset = Offset.Zero }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        PinkText(
                            "${(scale * 100).roundToInt()}%",
                            style = PinkType.stat.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                        )
                    }

                    Box(
                        Modifier.size(36.dp)
                            .pressScaleClickable(
                                enabled = canIn,
                                shape = CircleShape,
                                onClickLabel = stringResource(R.string.photo_zoom_in),
                            ) { applyZoom(scale * 1.5f) }
                            .background(if (canIn) colors.accentSoft else colors.muted.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PinkText(
                            "+",
                            style = PinkType.title,
                            color = if (canIn) colors.accentDeep else colors.textTertiary,
                        )
                    }
                }
            }

            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PinkText(
                    stringResource(R.string.photo_zoom_hint),
                    Modifier.align(Alignment.CenterHorizontally),
                    PinkType.caption,
                    colors.textSecondary,
                )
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
                    if (onDelete != null) {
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
}
