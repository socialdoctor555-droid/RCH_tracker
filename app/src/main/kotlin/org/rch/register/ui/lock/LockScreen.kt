package org.rch.register.ui.lock

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rch.register.R
import org.rch.register.security.PinManager

@Composable
fun LockScreen(activity: FragmentActivity, manager: PinManager, onUnlocked: () -> Unit) {
    val setup = remember { !manager.isSet }
    var pin by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var biometric by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val wrong = stringResource(R.string.pin_wrong)
    val mismatch = stringResource(R.string.pin_mismatch)
    val title = stringResource(R.string.app_name)
    val usePin = stringResource(R.string.pin_enter)

    fun showBiometric() {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onUnlocked()
        }
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle(title).setNegativeButtonText(usePin)
                .setAllowedAuthenticators(BIOMETRIC_STRONG).build())
    }

    fun submit() {
        val entered = pin
        pin = ""
        error = null
        if (setup && first == null) { first = entered; return }
        if (setup && first != entered) { first = null; error = mismatch; return }
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) {
                if (setup) { manager.create(entered, biometric); true } else manager.verify(entered)
            }
            busy = false
            if (ok) onUnlocked() else {
                val seconds = manager.secondsLocked()
                error = if (seconds > 0) activity.getString(R.string.pin_locked, seconds.toInt()) else wrong
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(
            if (!setup) R.string.pin_enter else if (first == null) R.string.pin_create else R.string.pin_confirm))
        OutlinedTextField(
            value = pin,
            onValueChange = { v -> if (v.length <= 6 && v.all { it.isDigit() }) pin = v },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        )
        if (setup) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(biometric, { biometric = it })
            Text(stringResource(R.string.biometric_enable))
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = ::submit, enabled = pin.length >= 4 && !busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.pin_continue))
        }
        if (!setup && manager.biometricEnabled) TextButton(onClick = ::showBiometric) {
            Text(stringResource(R.string.biometric_use))
        }
    }
}
