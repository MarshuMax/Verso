package app.versoreader.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.versoreader.shared.core.VersoCore
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.tr

/** The app's root screen; Phase 14 shows the library count. */
@Composable
fun App(core: VersoCore) {
    val snapshot by core.librarySnapshot.collectAsState()
    val strings = core.strings.collectAsState().value
    val openError = core.openError.collectAsState().value
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            if (strings != null) {
                CompositionLocalProvider(LocalStrings provides strings) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (openError != null) {
                            Text(text = tr("open-failed"))
                        } else {
                            Text(text = tr("library-count", (snapshot?.books?.size ?: 0).toLong()))
                        }
                    }
                }
            }
        }
    }
}
