package io.github.khoryz666.pocket

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.khoryz666.pocket.ui.AppRoot
import io.github.khoryz666.pocket.ui.PocketTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The bottom of every screen is cloth, by day as well.
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            val jeans by app.jeans.collectAsStateWithLifecycle()
            PocketTheme(jeans) { AppRoot() }
        }
    }

    override fun onStart() {
        super.onStart()
        app.player.connect()
        app.sync.start()
    }

    override fun onStop() {
        // The music goes on in PlaybackService. Turning the phone is not leaving.
        if (!isChangingConfigurations) {
            app.sync.stop()
            app.player.disconnect()
        }
        super.onStop()
    }
}
