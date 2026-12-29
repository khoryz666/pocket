package io.github.khoryz666.pocket

import android.app.Application
import android.content.Context
import io.github.khoryz666.pocket.data.Library
import io.github.khoryz666.pocket.data.readTags
import io.github.khoryz666.pocket.playback.PlayerConnection
import io.github.khoryz666.pocket.playback.SleepTimer
import io.github.khoryz666.pocket.sync.SyncServer
import io.github.khoryz666.pocket.ui.Jeans
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class PocketApp : Application() {
    val scope: CoroutineScope = MainScope()
    val library by lazy { Library(filesDir, scope, ::readTags) }
    val sync by lazy { SyncServer(this, library, scope) }
    val player by lazy { PlayerConnection(this, library, scope) }
    /** Set by the screen, carried out by the player. Gone when the app is, like the music. */
    val sleep = MutableStateFlow<SleepTimer?>(null)

    private val saved by lazy { getSharedPreferences("look", MODE_PRIVATE) }
    /** The colours of the app. */
    val jeans by lazy { MutableStateFlow(Jeans.entries.find { it.name == saved.getString("jeans", null) } ?: Jeans.PLUM) }

    fun wear(it: Jeans) {
        jeans.value = it
        saved.edit().putString("jeans", it.name).apply()
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch(Dispatchers.IO) { library.load() }
    }
}

val Context.app: PocketApp get() = applicationContext as PocketApp
