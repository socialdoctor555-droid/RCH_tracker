package org.rch.register

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.rch.register.data.db.DatabaseProvider
import org.rch.register.security.KeystoreCrypto
import org.rch.register.security.PinManager

class RchApplication : Application() {
    val crypto by lazy { KeystoreCrypto() }
    val pin by lazy { PinManager(this, crypto) }
    val database by lazy { DatabaseProvider.open(this, crypto) }
    var unlocked by mutableStateOf(false)
    var backgroundedAt = 0L
}
