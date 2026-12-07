package xaos.desktop.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * La barra spaziatrice è play/pausa, ovunque nella finestra. Senza questo
 * finirebbe al pulsante che ha il fuoco, cioè all'ultimo cliccato: "avanti"
 * premuto col mouse, poi lo spazio, e si salta un altro brano.
 *
 * Mentre si scrive in una casella di testo lo spazio resta uno spazio: le
 * caselle lo dicono con [typingArea].
 */
object SpaceKey {
    @Volatile private var typing = 0
    @Volatile private var held = false

    /**
     * Da chiamare da `onPreviewKeyEvent` della finestra: true se lo spazio è
     * stato preso. Si prendono sia la pressione sia il rilascio (un pulsante
     * con il fuoco scatta al rilascio), e tenendolo premuto conta una volta.
     */
    fun handle(event: KeyEvent, togglePlayPause: () -> Unit): Boolean {
        if (event.key != Key.Spacebar || typing > 0) return false
        when (event.type) {
            KeyEventType.KeyDown -> if (!held) {
                held = true
                togglePlayPause()
            }
            KeyEventType.KeyUp -> held = false
        }
        return true
    }

    internal fun setTyping(on: Boolean) {
        typing = (typing + if (on) 1 else -1).coerceAtLeast(0)
    }
}

/** Una casella di testo: finché ha il fuoco, lo spazio si scrive invece di fare play/pausa. */
fun Modifier.typingArea(): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    // Una casella che sparisce mentre ha il fuoco non deve lasciare lo spazio bloccato.
    DisposableEffect(Unit) { onDispose { if (focused) SpaceKey.setTyping(false) } }
    onFocusChanged {
        if (it.isFocused != focused) {
            focused = it.isFocused
            SpaceKey.setTyping(focused)
        }
    }
}
