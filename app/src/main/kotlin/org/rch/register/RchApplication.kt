package org.rch.register

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.rch.register.di.AppContainer

class RchApplication : Application() {
    val container by lazy { AppContainer(this) }
    val pin get() = container.pin
    val database get() = container.database
    var unlocked by mutableStateOf(false)
    var unlockSession by mutableIntStateOf(0)
    var backgroundedAt = 0L
}
