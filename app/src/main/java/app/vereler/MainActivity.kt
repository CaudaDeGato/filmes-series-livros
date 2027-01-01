package app.vereler

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.vereler.ui.App

class MainActivity : ComponentActivity() {
    /** Série tocada em uma notificação. */
    private var serie by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) lerSerie(intent)
        setContent { App((application as VerELer).partes, serie) { serie = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lerSerie(intent)
    }

    private fun lerSerie(intent: Intent) {
        serie = intent.getLongExtra(SERIE, 0).takeIf { it != 0L }
    }

    companion object {
        const val SERIE = "serie"
    }
}
