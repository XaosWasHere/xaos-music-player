package com.example.xaosmusicplayer.ui.theme

import androidx.compose.ui.unit.dp

/**
 * La scala degli spazi vuoti. Pochi passi, sempre gli stessi: se due cose
 * equivalenti stanno a distanze diverse, l'interfaccia sembra storta anche
 * quando nessuno saprebbe dire perché.
 *
 * Sotto i passi ci sono i ruoli: si sceglie per cosa separa, non per quanto.
 */
object Gap {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Margine orizzontale di schermate, sheet e dialoghi: il bordo è lo stesso ovunque. */
    val screen = l

    /** Fra una sezione e la successiva. */
    val section = xl

    /** Fra l'intestazione di una sezione e il suo contenuto. */
    val header = s

    /** Dentro le card di testo. */
    val card = l

    /** Fra elementi affiancati o impilati dello stesso tipo: card, celle, righe di impostazioni. */
    val item = m

    /** Fra pulsanti e chip in fila, e fra icona e testo. */
    val inline = s

    /** Righe di lista testuali: il verticale; l'orizzontale è [screen] o [card]. */
    val row = m

    /**
     * Il bordo delle card con la copertina a filo: raggio della card (20) meno
     * quello della copertina (14), così gli angoli restano concentrici.
     * È l'unico passo fuori scala, e solo per questo.
     */
    val tile = 6.dp

    /** Il respiro intorno ai messaggi di schermata vuota. */
    val empty = 48.dp
}
