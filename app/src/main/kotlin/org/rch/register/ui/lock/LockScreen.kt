package org.rch.register.ui.lock

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rch.register.R
import org.rch.register.security.PinManager
import org.rch.register.ui.cupertino.*

@Composable
fun LockScreen(
    activity: FragmentActivity?,
    manager: PinManager,
    forceSetup: Boolean = false,
    onCancel: (() -> Unit)? = null,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    val setup = remember(forceSetup) { forceSetup || !manager.isSet }
    var pin by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var biometric by remember { mutableStateOf(manager.biometricEnabled) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shake = remember { Animatable(0f) }
    val wrong = stringResource(R.string.pin_wrong)
    val mismatch = stringResource(R.string.pin_mismatch)
    val title = stringResource(R.string.app_short_name)
    val usePin = stringResource(R.string.pin_enter)

    if (onCancel != null) {
        BackHandler { onCancel() }
    }

    fun showBiometric() {
        val host = activity ?: return
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onUnlocked()
        }
        BiometricPrompt(host, ContextCompat.getMainExecutor(host), callback).authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle(title).setNegativeButtonText(usePin)
                .setAllowedAuthenticators(BIOMETRIC_STRONG).build())
    }

    fun reject(message: String) {
        error = message
        scope.launch {
            shake.animateTo(0f, keyframes {
                durationMillis = 360
                -14f at 60
                14f at 120
                -10f at 180
                10f at 240
                -4f at 300
            })
        }
    }

    fun submit() {
        val entered = pin
        pin = ""
        error = null
        if (setup && first == null) { first = entered; return }
        if (setup && first != entered) { first = null; reject(mismatch); return }
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) {
                if (setup) { manager.create(entered, biometric); true } else manager.verify(entered)
            }
            busy = false
            if (ok) onUnlocked() else {
                val seconds = manager.secondsLocked()
                reject(if (seconds > 0) context.getString(R.string.pin_locked, seconds.toInt()) else wrong)
            }
        }
    }

    val prompt = stringResource(
        if (!setup) R.string.pin_enter else if (first == null) R.string.pin_create else R.string.pin_confirm)

    val header: @Composable () -> Unit = {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            val logoShape = RoundedCornerShape(20.dp)
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(76.dp)
                    .shadow(6.dp, logoShape, ambientColor = Pink.colors.accent.copy(alpha = 0.25f), spotColor = Pink.colors.accent.copy(alpha = 0.25f))
                    .clip(logoShape)
                    .border(0.5.dp, Pink.colors.hairline, logoShape),
            )
            PinkText(title, style = PinkType.largeTitle)
            PinkText(
                stringResource(R.string.app_full_name),
                style = PinkType.footnote,
                color = Pink.colors.accentDeep,
                textAlign = TextAlign.Center,
            )
            PinkText(prompt, color = Pink.colors.textSecondary, textAlign = TextAlign.Center)
            Dots(pin.length, Modifier.graphicsLayer { translationX = shake.value * density })
            // Fixed height so the keypad does not jump when a message appears.
            Box(Modifier.heightIn(min = 36.dp), Alignment.Center) {
                if (busy) CupertinoSpinner(size = 24.dp)
                else error?.let {
                    PinkText(it, style = PinkType.footnote, color = Pink.colors.highRisk.ink,
                        textAlign = TextAlign.Center)
                }
            }
            if (setup) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PinkText(stringResource(R.string.biometric_enable), Modifier.weight(1f, fill = false), PinkType.subhead)
                CupertinoSwitch(biometric, { biometric = it })
            }
        }
    }

    val keypad: @Composable (Dp) -> Unit = { size ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            fun press(digit: Char) {
                if (!busy && pin.length < 6) {
                    pin += digit
                    error = null
                }
            }
            listOf("123", "456", "789").forEach { digits ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    digits.forEach { digit -> DigitKey(digit, size) { press(digit) } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Spacer(Modifier.size(size))
                DigitKey('0', size) { press('0') }
                IconKey(R.drawable.ic_backspace, stringResource(R.string.cd_delete_digit), size) {
                    pin = pin.dropLast(1)
                }
            }
            CupertinoButton(
                stringResource(R.string.pin_continue), ::submit,
                Modifier.width(size * 3 + 40.dp), enabled = pin.length >= 4 && !busy,
            )
            if (!setup && manager.biometricEnabled && activity != null) CupertinoButton(
                stringResource(R.string.biometric_use), ::showBiometric,
                Modifier.width(size * 3 + 40.dp), ButtonKind.SOFT,
            )
            if (onCancel != null) CupertinoButton(
                stringResource(R.string.action_cancel), onCancel,
                Modifier.width(size * 3 + 40.dp), ButtonKind.SOFT, enabled = !busy,
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val short = maxHeight < 700.dp
        val keySize = if (short) 62.dp else 74.dp
        if (short && maxWidth >= 560.dp) Row(
            Modifier.verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            header()
            keypad(keySize)
        } else Column(
            Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            header()
            keypad(keySize)
        }
    }
}

@Composable
private fun Dots(filled: Int, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(maxOf(4, filled)) { index ->
            val dot = Modifier.size(14.dp)
            Box(
                if (index < filled) dot.background(Pink.colors.accent, CircleShape)
                else dot.border(1.5.dp, Pink.colors.accent, CircleShape),
            )
        }
    }
}

@Composable
private fun DigitKey(digit: Char, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).pressScaleClickable(pressedScale = 0.92f, shape = CircleShape, onClick = onClick)
            .background(Pink.colors.surface),
        contentAlignment = Alignment.Center,
    ) { PinkText(digit.toString(), style = PinkType.largeTitle) }
}

@Composable
private fun IconKey(@DrawableRes icon: Int, description: String, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).pressScaleClickable(pressedScale = 0.92f, shape = CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { PinkIcon(icon, description, size = 28.dp) }
}
