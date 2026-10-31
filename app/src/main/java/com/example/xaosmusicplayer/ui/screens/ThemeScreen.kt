package com.example.xaosmusicplayer.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.xaosmusicplayer.i18n.t
import com.example.xaosmusicplayer.i18n.tc
import com.example.xaosmusicplayer.ui.components.CircleIconButton
import com.example.xaosmusicplayer.ui.components.Hairline
import com.example.xaosmusicplayer.ui.components.PillButton
import com.example.xaosmusicplayer.ui.icons.XaosIcons
import com.example.xaosmusicplayer.ui.theme.CustomTheme
import com.example.xaosmusicplayer.ui.theme.DarkPalette
import com.example.xaosmusicplayer.ui.theme.LightPalette
import com.example.xaosmusicplayer.ui.theme.ThemePreset
import com.example.xaosmusicplayer.ui.theme.ThemeStore
import com.example.xaosmusicplayer.ui.theme.customized
import com.example.xaosmusicplayer.ui.theme.Xaos
import com.example.xaosmusicplayer.ui.theme.Gap

/** I colori del tema che si possono scegliere, e dove stanno in [CustomTheme]. */
private enum class ThemeSlot(private val labelIt: String, private val hintIt: String) {
    BACKGROUND("SFONDO", "Il fondo di tutta l'app"),
    BACKGROUND2("SFUMATURA", "Il secondo colore dello sfondo, in diagonale"),
    PANELS("PANNELLI", "Schede, menu e finestre"),
    INK("TESTO", "Testo e icone; le tonalità più tenui se ne ricavano"),
    ACCENT("ACCENTO", "Play, pallini d'accento, selezioni");

    val label: String get() = tc(labelIt, "colore")
    val hint: String get() = t(hintIt)
}

/**
 * La personalizzazione del tema, la stessa di Xaos desktop: si parte dal tema
 * chiaro o scuro e si cambiano i colori che si vogliono, vedendoli subito. Il
 * tema in uso si copia dal PC quando lo si sceglie lì; i preset invece si
 * sincronizzano da soli.
 */
@Composable
fun ThemeScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val store = ThemeStore.get(LocalContext.current)
    val custom by store.custom.collectAsState()
    val dark by store.isDark.collectAsState()
    val colors = Xaos.colors
    val base = if (dark) DarkPalette else LightPalette
    var editing by remember { mutableStateOf<ThemeSlot?>(null) }

    fun current(slot: ThemeSlot): Color? = when (slot) {
        ThemeSlot.BACKGROUND -> custom.background
        ThemeSlot.BACKGROUND2 -> custom.background2
        ThemeSlot.PANELS -> custom.panels
        ThemeSlot.INK -> custom.ink
        ThemeSlot.ACCENT -> custom.accent
    }?.let { Color(it.toInt()) }

    fun fallback(slot: ThemeSlot): Color = when (slot) {
        ThemeSlot.BACKGROUND -> base.background
        ThemeSlot.BACKGROUND2 -> current(ThemeSlot.BACKGROUND) ?: base.background
        ThemeSlot.PANELS -> base.surface
        ThemeSlot.INK -> base.ink
        ThemeSlot.ACCENT -> base.accent
    }

    fun set(slot: ThemeSlot, color: Color?) {
        val v = color?.let(CustomTheme::argb)
        val c = store.custom.value
        store.setCustom(
            when (slot) {
                ThemeSlot.BACKGROUND -> c.copy(background = v)
                ThemeSlot.BACKGROUND2 -> c.copy(background2 = v)
                ThemeSlot.PANELS -> c.copy(panels = v)
                ThemeSlot.INK -> c.copy(ink = v)
                ThemeSlot.ACCENT -> c.copy(accent = v)
            }
        )
    }

    Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
        ScreenHeader(title = t("TEMA"), onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Gap.screen),
        ) {
            ToggleRow(
                title = t("PERSONALIZZATO"),
                hint = if (custom.enabled) {
                    if (dark) t("I tuoi colori, sopra il tema scuro.") else t("I tuoi colori, sopra il tema chiaro.")
                } else t("Scegli i colori di sfondo, pannelli, testo e accento."),
                checked = custom.enabled,
                onChange = { on -> store.setCustom(store.custom.value.copy(enabled = on)) },
            )
            if (custom.enabled) {
                Hairline()
                Spacer(Modifier.height(Gap.s))
                ThemeSlot.entries.forEach { slot ->
                    val value = current(slot)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { editing = slot }
                            .padding(vertical = Gap.row, horizontal = Gap.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Swatch(value ?: fallback(slot), size = 30.dp, dimmed = value == null && slot == ThemeSlot.BACKGROUND2)
                        Spacer(Modifier.width(Gap.m))
                        Column(Modifier.weight(1f)) {
                            Text(slot.label, style = MaterialTheme.typography.labelLarge, color = colors.ink)
                            Text(
                                if (slot == ThemeSlot.BACKGROUND2 && value == null) t("Nessuna: sfondo in tinta unita") else slot.hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.inkTertiary,
                            )
                        }
                        Text(value?.hex() ?: t("PREDEFINITO"), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                        if (value != null) {
                            Spacer(Modifier.width(Gap.inline))
                            CircleIconButton(XaosIcons.Close, t("Torna al predefinito"), { set(slot, null) }, size = 30.dp)
                        }
                    }
                }
                Spacer(Modifier.height(Gap.s))
                Hairline()
                ToggleRow(
                    title = t("PALLINI DI SFONDO"),
                    hint = t("La griglia di punti dietro le schermate"),
                    checked = custom.dots,
                    onChange = { on -> store.setCustom(store.custom.value.copy(dots = on)) },
                )
                Spacer(Modifier.height(Gap.s))
                PillButton(
                    text = t("RIPRISTINA I COLORI"),
                    icon = XaosIcons.Sync,
                    onClick = { store.setCustom(CustomTheme(enabled = true)) },
                )
            }
            Spacer(Modifier.height(Gap.m))
            Hairline()
            PresetsSection(store, dark)
            Spacer(Modifier.height(Gap.section))
        }
    }

    editing?.let { slot ->
        ColorPickerDialog(
            title = slot.label,
            initial = current(slot) ?: fallback(slot),
            onChange = { set(slot, it) },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun ToggleRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = Xaos.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = Gap.row),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        }
        Spacer(Modifier.width(Gap.m))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                checkedBorderColor = colors.accent,
                uncheckedThumbColor = colors.inkTertiary,
                uncheckedTrackColor = colors.card,
                uncheckedBorderColor = colors.line,
            ),
        )
    }
}

@Composable
private fun Swatch(color: Color, size: Dp, dimmed: Boolean = false) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (dimmed) color.copy(alpha = 0.35f) else color, CircleShape)
            .border(1.dp, Xaos.colors.line, CircleShape),
    )
}

private fun Color.hex(): String = "#%06X".format(toArgb() and 0xFFFFFF)

private val PRESETS = listOf(
    0xFF000000, 0xFF1C1C1C, 0xFF606060, 0xFFF2F2F2, 0xFFFFFFFF,
    0xFFD71921, 0xFFFFC700, 0xFFFF6B00, 0xFF2BD96B, 0xFF1E88FF, 0xFF7C4DFF, 0xFFFF4FA3,
)

private fun hsvOf(c: Color): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }

private fun colorOf(h: Float, s: Float, v: Float) = Color(android.graphics.Color.HSVToColor(floatArrayOf(h * 360f, s, v)))

/**
 * Il selettore di colore: saturazione e luminosità nel quadrato, la tinta
 * nella barra, i colori di Nothing e qualche altro già pronti, e il codice
 * esadecimale. Ogni tocco si applica subito all'app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPickerDialog(title: String, initial: Color, onChange: (Color) -> Unit, onDismiss: () -> Unit) {
    val colors = Xaos.colors
    val start = remember { hsvOf(initial) }
    var hue by remember { mutableFloatStateOf(start[0] / 360f) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var bri by remember { mutableFloatStateOf(start[2]) }
    var hex by remember { mutableStateOf(initial.hex()) }

    fun emit() {
        val c = colorOf(hue, sat, bri)
        hex = c.hex()
        onChange(c)
    }
    fun setFrom(c: Color) {
        val v = hsvOf(c)
        hue = v[0] / 360f; sat = v[1]; bri = v[2]
        emit()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = colors.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                // Saturazione (orizzontale) e luminosità (verticale).
                val pure = colorOf(hue, 1f, 1f)
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { o ->
                                sat = (o.x / size.width).coerceIn(0f, 1f)
                                bri = 1f - (o.y / size.height).coerceIn(0f, 1f)
                                emit()
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                sat = (change.position.x / size.width).coerceIn(0f, 1f)
                                bri = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                                emit()
                            }
                        },
                ) {
                    drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    val c = Offset(sat * size.width, (1f - bri) * size.height)
                    drawCircle(Color.White, 9.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                    drawCircle(Color.Black.copy(alpha = 0.5f), 10.5.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                }
                // La tinta.
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { hue = (it.x / size.width).coerceIn(0f, 1f); emit() }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                hue = (change.position.x / size.width).coerceIn(0f, 1f)
                                emit()
                            }
                        },
                ) {
                    drawRect(Brush.horizontalGradient((0..6).map { colorOf(it / 6f, 1f, 1f) }))
                    val x = hue * size.width
                    drawCircle(Color.White, size.height / 2f - 1.dp.toPx(), Offset(x, size.height / 2f), style = Stroke(2.dp.toPx()))
                }
                // I colori pronti.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.inline), verticalArrangement = Arrangement.spacedBy(Gap.inline)) {
                    PRESETS.forEach { v ->
                        val c = Color(v.toInt())
                        Box(Modifier.clip(CircleShape).clickable { setFrom(c) }) { Swatch(c, size = 28.dp) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gap.m)) {
                    Swatch(colorOf(hue, sat, bri), size = 40.dp)
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { typed ->
                            hex = typed.uppercase().take(7)
                            val clean = typed.trim().removePrefix("#")
                            if (clean.length == 6) clean.toLongOrNull(16)?.let { setFrom(Color((0xFF000000 or it).toInt())) }
                        },
                        singleLine = true,
                        label = { Text(t("Codice")) },
                        placeholder = { Text("#RRGGBB") },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.ink,
                            unfocusedTextColor = colors.ink,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.line,
                            cursorColor = colors.accentInk,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(t("FATTO"), style = MaterialTheme.typography.titleMedium, color = colors.accentInk)
            }
        },
    )
}

/**
 * I preset: temi salvati con un nome. Un tocco lo applica; con un nome già
 * usato il salvataggio aggiorna quel preset. Si sincronizzano col PC.
 */
@Composable
private fun PresetsSection(store: ThemeStore, dark: Boolean) {
    val colors = Xaos.colors
    val presets by store.presets.collectAsState()
    val current by store.custom.collectAsState()
    var saving by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ThemePreset?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Un file .xtheme scelto dai file del telefono.
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val file = com.example.xaosmusicplayer.ui.theme.XTheme.read(context, uri)
        if (file != null) com.example.xaosmusicplayer.ui.theme.XTheme.importTheme(store, file)
        android.widget.Toast.makeText(
            context,
            if (file != null) t("Tema «%s» aggiunto ai preset e applicato", file.name) else t("Questo file non è un tema di Xaos"),
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }

    Text(
        t("PRESET"),
        style = MaterialTheme.typography.titleMedium,
        color = colors.ink,
        modifier = Modifier.padding(top = Gap.m),
    )
    Text(
        if (presets.isEmpty()) t("Salva i colori di adesso con un nome, per riapplicarli quando vuoi. I preset arrivano anche sul PC.")
        else t("Tocca un preset per applicarlo. Arrivano anche sul PC."),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.inkSecondary,
    )
    Spacer(Modifier.height(Gap.s))
    presets.forEach { preset ->
        val inUse = current.enabled && preset.theme.copy(enabled = true) == current
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { store.setCustom(preset.theme.copy(enabled = true)) }
                .padding(vertical = Gap.row, horizontal = Gap.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThemePreview(preset.theme, dark)
            Spacer(Modifier.width(Gap.m))
            Column(Modifier.weight(1f)) {
                Text(preset.name.uppercase(), style = MaterialTheme.typography.labelLarge, color = colors.ink)
                Text(
                    if (inUse) t("IN USO") else t("Tocca per applicarlo"),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (inUse) colors.accentInk else colors.inkTertiary,
                )
            }
            CircleIconButton(XaosIcons.Share, t("Condividi il tema"), { com.example.xaosmusicplayer.ui.theme.XTheme.share(context, preset) }, size = 34.dp)
            Spacer(Modifier.width(Gap.inline))
            CircleIconButton(XaosIcons.Edit, t("Rinomina"), { renaming = preset }, size = 34.dp)
            Spacer(Modifier.width(Gap.inline))
            CircleIconButton(
                XaosIcons.Delete,
                t("Elimina il preset"),
                { store.setPresets(store.presets.value.filter { it.id != preset.id }) },
                size = 34.dp,
            )
        }
    }
    if (current.enabled) {
        Spacer(Modifier.height(Gap.s))
        PillButton(text = t("SALVA COME PRESET"), icon = XaosIcons.Add, onClick = { saving = true })
    }
    Spacer(Modifier.height(Gap.s))
    PillButton(text = t("IMPORTA DA FILE"), icon = XaosIcons.Download, onClick = { pick.launch(arrayOf("*/*")) })
    Text(
        t("I temi si passano come file .xtheme: condividine uno, o tocca un file .xtheme ricevuto per aggiungerlo."),
        style = MaterialTheme.typography.labelSmall,
        color = colors.inkTertiary,
        modifier = Modifier.padding(top = Gap.s),
    )

    if (saving) {
        NameDialog(
            title = t("SALVA COME PRESET"),
            initial = "",
            hint = t("Con un nome già usato, quel preset prende i colori di adesso."),
            onConfirm = { name -> saving = false; store.saveAsPreset(name) },
            onDismiss = { saving = false },
        )
    }
    renaming?.let { preset ->
        NameDialog(
            title = t("RINOMINA"),
            initial = preset.name,
            hint = null,
            onConfirm = { name ->
                renaming = null
                store.setPresets(store.presets.value.map { if (it.id == preset.id) it.copy(name = name) else it })
            },
            onDismiss = { renaming = null },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, hint: String?, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = Xaos.colors
    var name by remember { mutableStateOf(initial) }
    val ok = name.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = colors.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    singleLine = true,
                    label = { Text(t("Nome")) },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line,
                        cursorColor = colors.accentInk,
                    ),
                )
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.inkTertiary)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (ok) onConfirm(name.trim()) }, enabled = ok) {
                Text(t("SALVA"), style = MaterialTheme.typography.titleMedium, color = if (ok) colors.accentInk else colors.inkSecondary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t("ANNULLA"), style = MaterialTheme.typography.titleMedium, color = colors.inkSecondary)
            }
        },
    )
}

/**
 * L'anteprima di un tema in miniatura: lo sfondo (anche sfumato), un pannello,
 * una riga di testo e il punto d'accento, con i colori che il tema darebbe.
 */
@Composable
private fun ThemePreview(theme: CustomTheme, dark: Boolean) {
    val colors = Xaos.colors
    val p = (if (dark) DarkPalette else LightPalette).customized(theme)
    val shape = RoundedCornerShape(8.dp)
    val second = p.background2 ?: p.background
    Box(
        Modifier
            .size(width = 52.dp, height = 34.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(p.background, second)))
            .border(1.dp, colors.line, shape),
    ) {
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(width = 24.dp, height = 16.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(p.surface),
        )
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 6.dp, top = 7.dp)
                .size(width = 18.dp, height = 3.dp)
                .background(p.ink, RoundedCornerShape(2.dp)),
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .size(8.dp)
                .background(p.accent, CircleShape),
        )
    }
}
