package xaos.desktop.theme

import androidx.compose.ui.unit.dp

/**
 * La scala degli spazi vuoti. Ogni padding, spacedBy e Spacer dell'interfaccia
 * prende un gradino da qui, scelto per ruolo e non arrotondando: così le stesse
 * cose hanno lo stesso respiro in ogni schermata, invece di 10 qui e 14 là.
 */
object Gap {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    // I ruoli: una schermata nuova parte da questi.

    /** Margine del contenuto di ogni schermata, ai lati e in fondo. */
    val screen = xl

    /** Fra le sezioni di una schermata, e fra il titolo e ciò che segue. */
    val section = xl

    /** Fra le schede di una griglia o i pannelli di una colonna. */
    val grid = l

    /** Dentro un pannello (le card a tutta larghezza e i riquadri di conferma). */
    val panel = xl

    /** Dentro una card piccola: un risultato, un modulo, un menu a comparsa. */
    val card = l

    /** Fra i blocchi dentro un pannello, una card o un dialogo, intestazione compresa. */
    val block = m

    /** Righe di un elenco: dal bordo dell'evidenziazione al contenuto. */
    val rowH = m
    val rowV = s

    /** Fra un'icona, una copertina o una casella e il testo accanto. */
    val icon = m

    /** Fra bottoni affiancati, anche quando vanno a capo. */
    val buttons = s
}
