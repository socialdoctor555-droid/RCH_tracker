package org.rch.register.ui.lock

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rch.register.R
import org.rch.register.security.PIN_MAX_ATTEMPTS
import org.rch.register.security.PIN_MAX_LENGTH
import org.rch.register.security.PIN_MIN_LENGTH
import org.rch.register.security.PinManager
import org.rch.register.security.RECOVERY_QUESTION_RES
import org.rch.register.ui.cupertino.*

private const val BIOMETRIC_MAX_ATTEMPTS = 3
private const val BIOMETRIC_AUTHENTICATORS = BIOMETRIC_STRONG or BIOMETRIC_WEAK

private enum class LockStage { UNLOCK, CREATE, CONFIRM, RECOVERY }

@Composable
fun LockScreen(
    activity: FragmentActivity?,
    manager: PinManager,
    forceSetup: Boolean = false,
    onCancel: (() -> Unit)? = null,
    onEraseAllData: (suspend () -> Unit)? = null,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = Pink.colors
    val pinState by manager.state.collectAsStateWithLifecycle()

    val biometricAvailable = remember(context, activity) {
        activity != null && BiometricManager.from(context)
            .canAuthenticate(BIOMETRIC_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    var stage by remember(forceSetup) {
        mutableStateOf(if (forceSetup || !manager.isSet) LockStage.CREATE else LockStage.UNLOCK)
    }
    var setupLength by remember {
        mutableStateOf(
            manager.pinLength.takeIf { it in PIN_MIN_LENGTH..PIN_MAX_LENGTH } ?: PIN_MIN_LENGTH,
        )
    }
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var biometric by remember { mutableStateOf(manager.biometricEnabled && biometricAvailable) }
    var error by remember { mutableStateOf<String?>(null) }
    var infoBanner by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    // Biometric-first unlock state: prefer biometric when enabled & available; fall back to PIN after 3 failed attempts.
    val preferBiometric = stage == LockStage.UNLOCK && pinState.biometricEnabled && biometricAvailable
    var biometricFailedCount by remember { mutableIntStateOf(0) }
    var showPinFallback by remember(preferBiometric) { mutableStateOf(!preferBiometric) }
    var autoPrompted by remember { mutableStateOf(false) }
    var activePrompt by remember { mutableStateOf<BiometricPrompt?>(null) }

    // Recovery setup state (Step 3)
    var recoveryTab by remember { mutableStateOf(0) } // 0 = Recovery question, 1 = No forgot pin
    var selectedQuestionIdx by remember {
        mutableStateOf(manager.recoveryQuestionIndex.takeIf { it in RECOVERY_QUESTION_RES.indices } ?: 0)
    }
    var showQuestionPicker by remember { mutableStateOf(false) }
    var recoveryAnswer by remember { mutableStateOf("") }
    var disclaimerAccepted by remember { mutableStateOf(false) }

    // Forgot PIN & Erase sheets (Unlock mode)
    var showForgotSheet by remember { mutableStateOf(false) }
    var showEraseConfirm by remember { mutableStateOf(false) }

    // Live lockout countdown timer (seconds remaining after 4 wrong PIN tries)
    var lockedSeconds by remember { mutableStateOf(manager.secondsLocked()) }
    LaunchedEffect(lockedSeconds, stage) {
        if (stage == LockStage.UNLOCK && lockedSeconds > 0L) {
            delay(1000L)
            lockedSeconds = manager.secondsLocked()
            if (lockedSeconds == 0L) {
                error = null
            }
        }
    }

    val scope = rememberCoroutineScope()
    val shake = remember { Animatable(0f) }
    val mismatch = stringResource(R.string.pin_mismatch)
    val title = stringResource(R.string.app_short_name)
    val usePin = stringResource(R.string.pin_enter)
    val biometricPromptSub = stringResource(R.string.biometric_prompt_sub)
    val biometricFailedMaxText = stringResource(R.string.biometric_failed_max)
    val biometricLockedText = stringResource(R.string.biometric_locked_fallback)
    val resetBannerText = stringResource(R.string.pin_forgot_reset_banner)

    DisposableEffect(Unit) {
        onDispose {
            activePrompt?.cancelAuthentication()
            activePrompt = null
        }
    }

    if (onCancel != null) {
        BackHandler {
            when (stage) {
                LockStage.RECOVERY -> {
                    stage = LockStage.CREATE
                    firstPin = null
                    pin = ""
                }
                LockStage.CONFIRM -> {
                    stage = LockStage.CREATE
                    firstPin = null
                    pin = ""
                }
                else -> onCancel()
            }
        }
    }

    fun showBiometric() {
        val host = activity ?: return
        if (!biometricAvailable || biometricFailedCount >= BIOMETRIC_MAX_ATTEMPTS) {
            showPinFallback = true
            return
        }
        activePrompt?.cancelAuthentication()
        lateinit var promptInstance: BiometricPrompt
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                activePrompt = null
                biometricFailedCount = 0
                error = null
                onUnlocked()
            }

            override fun onAuthenticationFailed() {
                biometricFailedCount += 1
                if (biometricFailedCount >= BIOMETRIC_MAX_ATTEMPTS) {
                    promptInstance.cancelAuthentication()
                    activePrompt = null
                    showPinFallback = true
                    error = biometricFailedMaxText
                } else {
                    val left = BIOMETRIC_MAX_ATTEMPTS - biometricFailedCount
                    error = if (left == 1) {
                        context.getString(R.string.biometric_failed_last)
                    } else {
                        context.getString(R.string.biometric_failed_attempts, left)
                    }
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                activePrompt = null
                when (errorCode) {
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                        showPinFallback = true
                    }
                    BiometricPrompt.ERROR_LOCKOUT,
                    BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> {
                        biometricFailedCount = BIOMETRIC_MAX_ATTEMPTS
                        showPinFallback = true
                        error = biometricLockedText
                    }
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_CANCELED -> {
                        if (biometricFailedCount >= BIOMETRIC_MAX_ATTEMPTS) {
                            showPinFallback = true
                            error = biometricFailedMaxText
                        }
                    }
                    else -> {
                        showPinFallback = true
                    }
                }
            }
        }
        promptInstance = BiometricPrompt(host, ContextCompat.getMainExecutor(host), callback)
        activePrompt = promptInstance
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(biometricPromptSub)
            .setNegativeButtonText(usePin)
            .setConfirmationRequired(false)
            .setAllowedAuthenticators(BIOMETRIC_AUTHENTICATORS)
            .build()
        promptInstance.authenticate(info)
    }

    // Automatically launch biometric prompt first whenever biometric unlock is enabled and available.
    LaunchedEffect(preferBiometric, showPinFallback, autoPrompted) {
        if (preferBiometric && !showPinFallback && !autoPrompted) {
            var waitedMs = 0
            while (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && waitedMs < 1500) {
                delay(50L)
                waitedMs += 50
            }
            delay(120L)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                !showPinFallback && biometricFailedCount < BIOMETRIC_MAX_ATTEMPTS
            ) {
                autoPrompted = true
                showBiometric()
            }
        }
    }

    fun triggerShake() {
        scope.launch {
            shake.animateTo(
                0f,
                keyframes {
                    durationMillis = 360
                    -14f at 60
                    14f at 120
                    -10f at 180
                    10f at 240
                    -4f at 300
                },
            )
        }
    }

    fun reject(message: String) {
        error = message
        triggerShake()
    }

    fun wrongAttemptMessage(): String {
        val secs = manager.secondsLocked()
        lockedSeconds = secs
        if (secs > 0L) return context.getString(R.string.pin_locked, secs.toInt())
        val left = (PIN_MAX_ATTEMPTS - manager.failedAttempts).coerceAtLeast(1)
        return if (left == 1) context.getString(R.string.pin_wrong_last_attempt)
        else context.getString(R.string.pin_wrong_attempts, left)
    }

    fun verifyUnlockPin(entered: String, isLegacyCheckOnly: Boolean) {
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) {
                if (isLegacyCheckOnly) manager.tryMatchWithoutPenalty(entered)
                else manager.verify(entered)
            }
            busy = false
            if (ok) {
                pin = ""
                error = null
                onUnlocked()
            } else if (!isLegacyCheckOnly) {
                pin = ""
                reject(wrongAttemptMessage())
            }
        }
    }

    fun handleDigit(digit: Char) {
        if (busy) return
        if (stage == LockStage.UNLOCK) {
            val secs = manager.secondsLocked()
            if (secs > 0L) {
                lockedSeconds = secs
                reject(context.getString(R.string.pin_locked, secs.toInt()))
                return
            }
            val expectedLen = pinState.pinLength
            if (expectedLen in PIN_MIN_LENGTH..PIN_MAX_LENGTH) {
                // Known PIN length (4, 5, or 6): never allow typing past expectedLen.
                if (pin.length >= expectedLen) {
                    pin = ""
                    reject(context.getString(R.string.pin_wrong))
                    return
                }
                val next = pin + digit
                pin = next
                error = null
                if (next.length == expectedLen) {
                    verifyUnlockPin(next, isLegacyCheckOnly = false)
                }
            } else {
                // Legacy PIN created before length was stored: auto-open on 4, 5, or 6 digits without Continue.
                if (pin.length >= PIN_MAX_LENGTH) return
                val next = pin + digit
                pin = next
                error = null
                when (next.length) {
                    4, 5 -> verifyUnlockPin(next, isLegacyCheckOnly = true)
                    6 -> verifyUnlockPin(next, isLegacyCheckOnly = false)
                }
            }
        } else if (stage == LockStage.CREATE || stage == LockStage.CONFIRM) {
            if (pin.length >= setupLength) return
            val next = pin + digit
            pin = next
            error = null
            if (next.length == setupLength) {
                if (stage == LockStage.CREATE) {
                    firstPin = next
                    pin = ""
                    stage = LockStage.CONFIRM
                } else {
                    if (next == firstPin) {
                        pin = ""
                        stage = LockStage.RECOVERY
                    } else {
                        firstPin = null
                        pin = ""
                        stage = LockStage.CREATE
                        reject(mismatch)
                    }
                }
            }
        }
    }

    // Step 3: Recovery question vs No forgot PIN with disclaimer
    if (stage == LockStage.RECOVERY) {
        val chosenPin = firstPin.orEmpty()
        RecoverySetupView(
            recoveryTab = recoveryTab,
            onTabChange = { recoveryTab = it },
            selectedQuestionIdx = selectedQuestionIdx,
            onOpenQuestionPicker = { showQuestionPicker = true },
            answer = recoveryAnswer,
            onAnswerChange = { recoveryAnswer = it },
            disclaimerAccepted = disclaimerAccepted,
            onDisclaimerChange = { disclaimerAccepted = it },
            busy = busy,
            onBack = {
                stage = LockStage.CREATE
                firstPin = null
                pin = ""
            },
            onSave = {
                if (busy || chosenPin.length !in PIN_MIN_LENGTH..PIN_MAX_LENGTH) return@RecoverySetupView
                busy = true
                scope.launch {
                    withContext(Dispatchers.Default) {
                        if (recoveryTab == 0) {
                            manager.create(chosenPin, biometric, selectedQuestionIdx, recoveryAnswer)
                        } else {
                            manager.create(chosenPin, biometric, null, null)
                        }
                    }
                    busy = false
                    onUnlocked()
                }
            },
        )

        if (showQuestionPicker) {
            CupertinoSheet(
                visible = true,
                onDismiss = { showQuestionPicker = false },
                title = stringResource(R.string.pin_recovery_pick_question),
            ) {
                Column(
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InsetGroupedSection {
                        RECOVERY_QUESTION_RES.forEachIndexed { idx, resId ->
                            row {
                                GroupedRow(
                                    title = stringResource(resId),
                                    showChevron = false,
                                    trailing = if (idx == selectedQuestionIdx) {
                                        { PinkIcon(R.drawable.ic_check, null, tint = colors.accentDeep, size = 18.dp) }
                                    } else null,
                                    onClick = {
                                        selectedQuestionIdx = idx
                                        showQuestionPicker = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // Clean Biometric-first view shown when opening the app with biometrics enabled & available,
    // before switching to PIN (after 3 failed biometric attempts or manual "Enter PIN").
    if (preferBiometric && !showPinFallback) {
        Column(
            Modifier.widthIn(max = 340.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val logoShape = RoundedCornerShape(20.dp)
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(80.dp)
                    .shadow(6.dp, logoShape, ambientColor = colors.accent.copy(alpha = 0.25f), spotColor = colors.accent.copy(alpha = 0.25f))
                    .clip(logoShape)
                    .border(0.5.dp, colors.hairline, logoShape),
            )
            PinkText(title, style = PinkType.largeTitle)
            PinkText(
                stringResource(R.string.app_full_name),
                style = PinkType.footnote,
                color = colors.accentDeep,
                textAlign = TextAlign.Center,
            )
            PinkText(
                stringResource(R.string.biometric_tap_hint),
                style = PinkType.body,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Box(Modifier.heightIn(min = 28.dp), Alignment.Center) {
                error?.let {
                    PinkText(
                        it,
                        style = PinkType.footnote,
                        color = colors.highRisk.ink,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            CupertinoButton(
                text = stringResource(R.string.biometric_use),
                onClick = ::showBiometric,
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.PRIMARY,
                icon = R.drawable.ic_lock,
            )
            CupertinoButton(
                text = stringResource(R.string.pin_enter),
                onClick = {
                    activePrompt?.cancelAuthentication()
                    activePrompt = null
                    showPinFallback = true
                },
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.SOFT,
            )
        }
        return
    }

    val prompt = when (stage) {
        LockStage.UNLOCK -> stringResource(R.string.pin_enter)
        LockStage.CREATE -> stringResource(R.string.pin_create)
        LockStage.CONFIRM -> stringResource(R.string.pin_confirm)
        LockStage.RECOVERY -> ""
    }

    val totalDots = when (stage) {
        LockStage.UNLOCK -> pinState.pinLength.takeIf { it in PIN_MIN_LENGTH..PIN_MAX_LENGTH } ?: maxOf(PIN_MIN_LENGTH, pin.length)
        LockStage.CREATE, LockStage.CONFIRM -> setupLength
        LockStage.RECOVERY -> setupLength
    }

    val statusError = when {
        stage == LockStage.UNLOCK && lockedSeconds > 0L ->
            stringResource(R.string.pin_locked, lockedSeconds.toInt())
        else -> error
    }

    val header: @Composable () -> Unit = {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            val logoShape = RoundedCornerShape(20.dp)
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(74.dp)
                    .shadow(6.dp, logoShape, ambientColor = colors.accent.copy(alpha = 0.25f), spotColor = colors.accent.copy(alpha = 0.25f))
                    .clip(logoShape)
                    .border(0.5.dp, colors.hairline, logoShape),
            )
            PinkText(title, style = PinkType.largeTitle)
            PinkText(
                stringResource(R.string.app_full_name),
                style = PinkType.footnote,
                color = colors.accentDeep,
                textAlign = TextAlign.Center,
            )
            infoBanner?.let { banner ->
                Pill(banner, colors.noRisk)
            }
            PinkText(prompt, color = colors.textSecondary, textAlign = TextAlign.Center)

            if (stage == LockStage.CREATE) {
                CupertinoSegmentedControl(
                    options = listOf(
                        stringResource(R.string.pin_len_4),
                        stringResource(R.string.pin_len_5),
                        stringResource(R.string.pin_len_6),
                    ),
                    selected = setupLength - PIN_MIN_LENGTH,
                    onSelect = { idx ->
                        setupLength = PIN_MIN_LENGTH + idx
                        pin = ""
                        error = null
                    },
                    modifier = Modifier.widthIn(max = 260.dp),
                )
            }

            Dots(
                filled = pin.length,
                total = totalDots,
                modifier = Modifier.graphicsLayer { translationX = shake.value * density },
            )

            // Fixed height so the keypad does not jump when a message appears.
            Box(Modifier.heightIn(min = 36.dp), Alignment.Center) {
                if (busy) CupertinoSpinner(size = 24.dp)
                else statusError?.let {
                    PinkText(
                        it,
                        style = PinkType.footnote,
                        color = colors.highRisk.ink,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (stage == LockStage.CREATE && biometricAvailable) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PinkText(stringResource(R.string.biometric_enable), Modifier.weight(1f, fill = false), PinkType.subhead)
                    CupertinoSwitch(biometric, { biometric = it })
                }
            }
        }
    }

    val keypad: @Composable (Dp) -> Unit = { size ->
        val keypadDisabled = busy || (stage == LockStage.UNLOCK && lockedSeconds > 0L)
        val canRetryBiometric = stage == LockStage.UNLOCK &&
            pinState.biometricEnabled &&
            biometricAvailable &&
            biometricFailedCount < BIOMETRIC_MAX_ATTEMPTS
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            listOf("123", "456", "789").forEach { digits ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    digits.forEach { digit ->
                        DigitKey(digit, size, enabled = !keypadDisabled) { handleDigit(digit) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Spacer(Modifier.size(size))
                DigitKey('0', size, enabled = !keypadDisabled) { handleDigit('0') }
                IconKey(R.drawable.ic_backspace, stringResource(R.string.cd_delete_digit), size, enabled = !busy) {
                    pin = pin.dropLast(1)
                }
            }

            if (canRetryBiometric) {
                CupertinoButton(
                    stringResource(R.string.biometric_use),
                    ::showBiometric,
                    Modifier.width(size * 3 + 40.dp),
                    ButtonKind.SOFT,
                )
            }

            if (stage == LockStage.UNLOCK) {
                if (pinState.hasRecovery) {
                    Box(
                        Modifier.pressScaleClickable(shape = CircleShape) { showForgotSheet = true }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        PinkText(
                            stringResource(R.string.pin_forgot_small),
                            style = PinkType.caption,
                            color = colors.accentDeep,
                        )
                    }
                } else if (onEraseAllData != null && (lockedSeconds > 0L || pinState.failedAttempts >= PIN_MAX_ATTEMPTS)) {
                    Column(
                        Modifier.widthIn(max = 280.dp).padding(top = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PinkText(
                            stringResource(R.string.pin_no_recovery_note),
                            style = PinkType.caption,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Box(
                            Modifier.pressScaleClickable(shape = CircleShape) { showEraseConfirm = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            PinkText(
                                stringResource(R.string.pin_erase_link),
                                style = PinkType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.highRisk.ink,
                            )
                        }
                    }
                }
            }

            if (stage == LockStage.CONFIRM) {
                CupertinoButton(
                    stringResource(R.string.back),
                    {
                        stage = LockStage.CREATE
                        firstPin = null
                        pin = ""
                        error = null
                    },
                    Modifier.width(size * 3 + 40.dp),
                    ButtonKind.SOFT,
                    enabled = !busy,
                )
            }

            if (onCancel != null && (stage == LockStage.CREATE || stage == LockStage.CONFIRM)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    onCancel,
                    Modifier.width(size * 3 + 40.dp),
                    ButtonKind.SOFT,
                    enabled = !busy,
                )
            }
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

    // Forgot PIN recovery sheet
    if (showForgotSheet && pinState.hasRecovery) {
        val qRes = RECOVERY_QUESTION_RES.getOrNull(pinState.recoveryQuestionIndex) ?: RECOVERY_QUESTION_RES.first()
        var answerInput by remember { mutableStateOf("") }
        var answerError by remember { mutableStateOf<String?>(null) }
        var checking by remember { mutableStateOf(false) }
        val wrongAnsText = stringResource(R.string.pin_forgot_wrong_answer)

        CupertinoSheet(
            visible = true,
            onDismiss = { if (!checking) showForgotSheet = false },
            title = stringResource(R.string.pin_forgot_title),
        ) {
            PinkText(
                stringResource(qRes),
                style = PinkType.headline,
                color = colors.textPrimary,
            )
            CupertinoTextField(
                value = answerInput,
                onValueChange = { answerInput = it; answerError = null },
                label = stringResource(R.string.pin_recovery_answer_label),
                placeholder = stringResource(R.string.pin_recovery_answer_placeholder),
                error = answerError,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { showForgotSheet = false },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                    enabled = !checking,
                )
                CupertinoButton(
                    stringResource(R.string.pin_forgot_verify_btn),
                    {
                        checking = true
                        answerError = null
                        val typed = answerInput
                        scope.launch {
                            val ok = withContext(Dispatchers.Default) { manager.verifyRecoveryAnswer(typed) }
                            checking = false
                            if (ok) {
                                showForgotSheet = false
                                lockedSeconds = 0L
                                pin = ""
                                firstPin = null
                                error = null
                                infoBanner = resetBannerText
                                stage = LockStage.CREATE
                            } else {
                                answerError = wrongAnsText
                            }
                        }
                    },
                    Modifier.weight(1f),
                    ButtonKind.PRIMARY,
                    enabled = answerInput.trim().isNotEmpty() && !checking,
                )
            }
        }
    }

    // Confirm Erase Data & Reset sheet (when No Forgot PIN was chosen)
    if (showEraseConfirm && onEraseAllData != null) {
        var erasing by remember { mutableStateOf(false) }
        CupertinoSheet(
            visible = true,
            onDismiss = { if (!erasing) showEraseConfirm = false },
            title = stringResource(R.string.pin_erase_title),
        ) {
            PinkText(
                stringResource(R.string.pin_erase_body),
                style = PinkType.footnote,
                color = colors.highRisk.ink,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoButton(
                    stringResource(R.string.action_cancel),
                    { showEraseConfirm = false },
                    Modifier.weight(1f),
                    ButtonKind.SOFT,
                    enabled = !erasing,
                )
                CupertinoButton(
                    stringResource(R.string.pin_erase_confirm_btn),
                    {
                        erasing = true
                        scope.launch {
                            onEraseAllData()
                            erasing = false
                            showEraseConfirm = false
                        }
                    },
                    Modifier.weight(1f),
                    ButtonKind.DESTRUCTIVE,
                    enabled = !erasing,
                )
            }
        }
    }
}

@Composable
private fun RecoverySetupView(
    recoveryTab: Int,
    onTabChange: (Int) -> Unit,
    selectedQuestionIdx: Int,
    onOpenQuestionPicker: () -> Unit,
    answer: String,
    onAnswerChange: (String) -> Unit,
    disclaimerAccepted: Boolean,
    onDisclaimerChange: (Boolean) -> Unit,
    busy: Boolean,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val colors = Pink.colors
    val qRes = RECOVERY_QUESTION_RES.getOrElse(selectedQuestionIdx) { RECOVERY_QUESTION_RES.first() }
    val canSave = !busy && if (recoveryTab == 0) answer.trim().length >= 2 else disclaimerAccepted

    Column(
        Modifier.widthIn(max = 460.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconBadge(R.drawable.ic_lock, Tone(colors.accentDeep, colors.accentSoft), size = 52.dp)
        PinkText(stringResource(R.string.pin_recovery_setup_title), style = PinkType.title, textAlign = TextAlign.Center)
        PinkText(
            stringResource(R.string.pin_recovery_setup_sub),
            style = PinkType.footnote,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )

        CupertinoSegmentedControl(
            options = listOf(
                stringResource(R.string.pin_recovery_tab_question),
                stringResource(R.string.pin_recovery_tab_none),
            ),
            selected = recoveryTab,
            onSelect = onTabChange,
        )

        if (recoveryTab == 0) {
            InsetGroupedSection {
                row {
                    GroupedRow(
                        title = stringResource(R.string.pin_recovery_pick_question),
                        subtitle = stringResource(qRes),
                        onClick = onOpenQuestionPicker,
                    )
                }
                row {
                    Box(Modifier.padding(14.dp)) {
                        CupertinoTextField(
                            value = answer,
                            onValueChange = onAnswerChange,
                            label = stringResource(R.string.pin_recovery_answer_label),
                            placeholder = stringResource(R.string.pin_recovery_answer_placeholder),
                        )
                    }
                }
            }
            PinkText(
                stringResource(R.string.pin_recovery_answer_hint),
                style = PinkType.caption,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        } else {
            val warnShape = RoundedCornerShape(18.dp)
            Column(
                Modifier.fillMaxWidth()
                    .clip(warnShape)
                    .background(colors.highRisk.fill)
                    .border(1.dp, colors.highRisk.ink.copy(alpha = 0.45f), warnShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PinkText(
                    stringResource(R.string.pin_recovery_disclaimer_title),
                    style = PinkType.headline,
                    color = colors.highRisk.ink,
                )
                PinkText(
                    stringResource(R.string.pin_recovery_disclaimer_body),
                    style = PinkType.footnote,
                    color = colors.highRisk.ink,
                )
            }
            InsetGroupedSection {
                row {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PinkText(
                            stringResource(R.string.pin_recovery_ack_label),
                            Modifier.weight(1f),
                            PinkType.subhead,
                        )
                        CupertinoSwitch(disclaimerAccepted, onDisclaimerChange)
                    }
                }
            }
        }

        if (busy) CupertinoSpinner(size = 24.dp)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                stringResource(R.string.back),
                onBack,
                Modifier.weight(1f),
                ButtonKind.SOFT,
                enabled = !busy,
            )
            CupertinoButton(
                stringResource(
                    if (recoveryTab == 0) R.string.pin_recovery_save_with_q
                    else R.string.pin_recovery_save_without_q,
                ),
                onSave,
                Modifier.weight(1.4f),
                ButtonKind.PRIMARY,
                enabled = canSave,
            )
        }
    }
}

@Composable
private fun Dots(filled: Int, total: Int, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(total.coerceIn(PIN_MIN_LENGTH, PIN_MAX_LENGTH)) { index ->
            val dot = Modifier.size(14.dp)
            Box(
                if (index < filled) dot.background(Pink.colors.accent, CircleShape)
                else dot.border(1.5.dp, Pink.colors.accent, CircleShape),
            )
        }
    }
}

@Composable
private fun DigitKey(digit: Char, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val c = Pink.colors
    Box(
        Modifier.size(size)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .pressScaleClickable(enabled = enabled, pressedScale = 0.92f, shape = CircleShape, onClick = onClick)
            .background(c.surface)
            .then(if (c.isDark) Modifier.border(0.5.dp, c.hairline, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) { PinkText(digit.toString(), style = PinkType.largeTitle) }
}

@Composable
private fun IconKey(@DrawableRes icon: Int, description: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(size)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .pressScaleClickable(enabled = enabled, pressedScale = 0.92f, shape = CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { PinkIcon(icon, description, size = 28.dp) }
}
