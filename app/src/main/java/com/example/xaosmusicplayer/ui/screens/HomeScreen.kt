package com.example.xaosmusicplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.xaosmusicplayer.data.MonthlyRecap
import com.example.xaosmusicplayer.data.RankedName
import com.example.xaosmusicplayer.data.RecentEntry
import com.example.xaosmusicplayer.data.Song
import com.example.xaosmusicplayer.data.YearlyRecap
import com.example.xaosmusicplayer.ui.components.AccentDot
import com.example.xaosmusicplayer.ui.components.Artwork
import com.example.xaosmusicplayer.ui.components.CircleIconButton
import com.example.xaosmusicplayer.ui.components.Hairline
import com.example.xaosmusicplayer.ui.components.SectionHeader
import com.example.xaosmusicplayer.ui.components.Tag
import com.example.xaosmusicplayer.ui.components.nothingCard
import com.example.xaosmusicplayer.ui.icons.XaosIcons
import com.example.xaosmusicplayer.ui.theme.Xaos
import java.text.SimpleDateFormat
import java.util.Date
import com.example.xaosmusicplayer.data.MusicRepository
import com.example.xaosmusicplayer.i18n.I18n
import com.example.xaosmusicplayer.i18n.Language
import com.example.xaosmusicplayer.i18n.t
import com.example.xaosmusicplayer.i18n.tDot
import com.example.xaosmusicplayer.ui.theme.Gap

/**
 * Schermata iniziale: da dove riprendere, com'è andato il mese, e due playlist
 * costruite dagli ascolti.
 *
 * Tutto qui dipende dalla cronologia: al primo avvio è normalmente vuota, e
 * ogni sezione si nasconde da sola finché non ha qualcosa da dire.
 */
@Composable
fun HomeScreen(
    recentAlbums: List<RecentEntry>,
    recap: MonthlyRecap,
    yearRecap: YearlyRecap,
    mostPlayed: List<Song>,
    leastPlayed: List<Song>,
    onOpenAlbum: (Long, String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onPlaySong: (Song) -> Unit,
    onPlayMostPlayed: () -> Unit,
    onPlayLeastPlayed: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenLeastPlayed: () -> Unit,
    onExportRecap: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** Gli ultimi brani ascoltati, dal più recente (al massimo dieci). */
    recentlyPlayed: List<com.example.xaosmusicplayer.data.RecentPlay> = emptyList(),
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = Gap.section),
    ) {
        item {
            ScreenTitle(
                title = tDot("HOME"),
                caption = rememberTodayCaption(),
                trailing = {
                    CircleIconButton(
                        icon = XaosIcons.Settings,
                        contentDescription = t("Impostazioni"),
                        onClick = onOpenSettings,
                    )
                },
            )
        }

        if (recentAlbums.isNotEmpty()) {
            item { HomeSection(t("RIPRENDI DA QUI"), recentAlbums.size) }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Gap.screen),
                    horizontalArrangement = Arrangement.spacedBy(Gap.item),
                ) {
                    items(recentAlbums, key = { it.album.id }) { entry ->
                        RecentCard(entry) { onOpenAlbum(entry.album.id, entry.album.title) }
                    }
                }
            }
            item { Spacer(Modifier.height(Gap.section)) }
        }

        if (!recap.isEmpty) {
            item { HomeSection(t("QUESTO MESE")) }
            item { RecapCard(recap) }
            item { Spacer(Modifier.height(Gap.section)) }
        }

        if (!yearRecap.isEmpty) {
            item {
                HomeSection(
                    text = t("IL TUO %d", yearRecap.year),
                    trailing = {
                        CircleIconButton(
                            icon = XaosIcons.Download,
                            contentDescription = t("Salva l'immagine del riepilogo"),
                            onClick = onExportRecap,
                            size = 34.dp,
                        )
                    },
                )
            }
            item { YearStatsCard(yearRecap) }
            item { Spacer(Modifier.height(Gap.item)) }

            yearRecap.topSong?.let { top ->
                item {
                    HighlightCard(
                        label = t("BRANO DELL'ANNO"),
                        title = MusicRepository.displayName(top.song.title),
                        subtitle = MusicRepository.displayName(top.song.artist),
                        artworkUri = top.song.artworkUri,
                        plays = top.plays,
                        onClick = { onPlaySong(top.song) },
                    )
                }
                item { Spacer(Modifier.height(Gap.item)) }
            }

            yearRecap.topAlbum?.let { top ->
                item {
                    HighlightCard(
                        label = t("ALBUM DELL'ANNO"),
                        title = MusicRepository.displayName(top.album.title),
                        subtitle = MusicRepository.displayName(top.album.artist),
                        artworkUri = top.album.artworkUri,
                        plays = top.plays,
                        onClick = { onOpenAlbum(top.album.id, top.album.title) },
                    )
                }
                item { Spacer(Modifier.height(Gap.section)) }
            }

            if (yearRecap.topSongs.size > 1) {
                item { SubTitle(t("TOP BRANI"), yearRecap.topSongs.size) }
                item {
                    RankedList {
                        yearRecap.topSongs.forEachIndexed { index, ranked ->
                            RankedRow(
                                position = index + 1,
                                title = MusicRepository.displayName(ranked.song.title),
                                subtitle = MusicRepository.displayName(ranked.song.artist),
                                plays = ranked.plays,
                                onClick = { onPlaySong(ranked.song) },
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(Gap.section)) }
            }

            if (yearRecap.topArtists.size > 1) {
                item { SubTitle(t("TOP ARTISTI"), yearRecap.topArtists.size) }
                item {
                    RankedList {
                        yearRecap.topArtists.forEachIndexed { index, ranked ->
                            RankedRow(
                                position = index + 1,
                                title = MusicRepository.displayName(ranked.name),
                                subtitle = null,
                                plays = ranked.plays,
                                onClick = { onOpenArtist(ranked.name) },
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(Gap.section)) }
            }

            // I generi arrivano dai tag dei file: su molte librerie mancano del
            // tutto, quindi la sezione compare solo se c'è qualcosa da dire.
            if (yearRecap.topGenres.isNotEmpty()) {
                item { SubTitle(t("GENERI"), yearRecap.topGenres.size) }
                item { GenreChips(yearRecap.topGenres) }
                item { Spacer(Modifier.height(Gap.section)) }
            }
        }

        // La cronologia: per ricordarsi cosa si è ascoltato.
        if (recentlyPlayed.isNotEmpty()) {
            item { HomeSection(t("ASCOLTATI DI RECENTE"), recentlyPlayed.size) }
            item {
                val now = remember(recentlyPlayed) { System.currentTimeMillis() }
                RankedList {
                    recentlyPlayed.forEachIndexed { index, play ->
                        HistoryRow(
                            first = index == 0,
                            title = MusicRepository.displayName(play.song.title),
                            subtitle = MusicRepository.displayName(play.song.artist),
                            ago = timeAgo(play.timestampMs, now),
                            onClick = { onPlaySong(play.song) },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(Gap.section)) }
        }

        if (mostPlayed.isNotEmpty()) {
            item { HomeSection(t("I PIÙ ASCOLTATI"), mostPlayed.size) }
            item {
                AutoPlaylistCard(
                    songs = mostPlayed,
                    caption = t("I brani su cui torni sempre"),
                    onPlay = onPlayMostPlayed,
                    onOpen = onOpenMostPlayed,
                )
            }
            item { Spacer(Modifier.height(Gap.section)) }
        }

        if (leastPlayed.isNotEmpty()) {
            item { HomeSection(t("DA RISCOPRIRE"), leastPlayed.size) }
            item {
                AutoPlaylistCard(
                    songs = leastPlayed,
                    caption = t("Quello che ascolti di meno"),
                    onPlay = onPlayLeastPlayed,
                    onOpen = onOpenLeastPlayed,
                )
            }
        }

        val nothingToShow = recentAlbums.isEmpty() && recap.isEmpty &&
            mostPlayed.isEmpty() && leastPlayed.isEmpty() && recentlyPlayed.isEmpty()
        if (nothingToShow) {
            item { EmptyHome() }
        }
    }
}

/**
 * Titolo di una sezione principale: la parola in matrice di punti, sotto una
 * riga tecnica, a destra le azioni rotonde.
 */
@Composable
fun ScreenTitle(
    title: String,
    caption: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val colors = Xaos.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Gap.screen, end = Gap.screen, top = Gap.m, bottom = Gap.l),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                color = colors.ink,
            )
            if (caption != null) {
                Spacer(Modifier.height(Gap.xs))
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                )
            }
        }
        if (trailing != null) {
            Box(modifier = Modifier.padding(top = Gap.xs)) { trailing() }
        }
    }
}

/** "LUNEDÌ 28.09": il timbro della schermata, come la data su un display di servizio. */
@Composable
private fun rememberTodayCaption(): String {
    val language = I18n.language
    return remember(language) {
        val pattern = when (language) {
            Language.IT -> "EEEE dd.MM"
            Language.EN -> "EEEE, MMM d"
            Language.JA -> "M月d日 EEEE"
        }
        SimpleDateFormat(pattern, language.locale).format(Date()).uppercase(language.locale)
    }
}

@Composable
private fun HomeSection(
    text: String,
    count: Int? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    SectionHeader(
        text = text,
        count = count,
        trailing = trailing,
        modifier = Modifier
            .padding(start = Gap.screen, end = Gap.screen, bottom = Gap.header)
            .height(34.dp),
    )
}

@Composable
private fun SubTitle(text: String, count: Int) {
    val colors = Xaos.colors
    Row(
        modifier = Modifier.padding(start = Gap.screen, bottom = Gap.header),
        horizontalArrangement = Arrangement.spacedBy(Gap.inline),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
        Text(text = "[$count]", style = MaterialTheme.typography.labelMedium, color = colors.inkTertiary)
    }
}

@Composable
private fun YearStatsCard(recap: YearlyRecap) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Gap.screen)
            .nothingCard()
            .padding(Gap.card),
    ) {
        Stat(value = recap.minutesListened.toString(), label = t("MINUTI"))
        Stat(value = recap.playCount.toString(), label = t("ASCOLTI"))
        Stat(value = recap.distinctSongs.toString(), label = t("BRANI"))
    }
}

/** Il pezzo forte di una categoria: copertina grande e conteggio in evidenza. */
@Composable
private fun HighlightCard(
    label: String,
    title: String,
    subtitle: String,
    artworkUri: android.net.Uri?,
    plays: Int,
    onClick: () -> Unit,
) {
    val colors = Xaos.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Gap.screen)
            .nothingCard()
            .clickable(onClick = onClick)
            // Raggio della card meno quello della copertina: angoli concentrici.
            .padding(Gap.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(uri = artworkUri, cornerRadius = 12, modifier = Modifier.size(76.dp))
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = Gap.m),
            verticalArrangement = Arrangement.spacedBy(Gap.xs),
        ) {
            Tag(label)
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(end = Gap.xs),
        ) {
            Text(
                text = plays.toString(),
                style = MaterialTheme.typography.headlineLarge,
                color = colors.ink,
            )
            Text(
                text = if (plays == 1) t("ASCOLTO") else t("ASCOLTI"),
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
        }
    }
}

/** Le classifiche stanno in una card sola, righe separate da filetti. */
@Composable
private fun RankedList(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Gap.screen)
            .nothingCard(),
    ) {
        content()
    }
}

/** Riga della cronologia: titolo e artista, a destra quanto tempo fa. */
@Composable
private fun HistoryRow(first: Boolean, title: String, subtitle: String, ago: String, onClick: () -> Unit) {
    val colors = Xaos.colors
    if (!first) Hairline(Modifier.padding(horizontal = Gap.card))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Gap.card, vertical = Gap.row),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = Gap.m), verticalArrangement = Arrangement.spacedBy(Gap.xxs)) {
            Text(title.uppercase(), style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(ago, style = MaterialTheme.typography.labelMedium, color = colors.inkTertiary)
    }
}

/** "ORA", "5 MIN FA", "3 H FA", "IERI", "4 GIORNI FA", poi la data. */
private fun timeAgo(at: Long, now: Long): String {
    val minutes = (now - at) / 60_000
    val hours = minutes / 60
    val days = (java.time.LocalDate.now().toEpochDay() -
        java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay())
    return when {
        minutes < 1 -> t("ORA")
        minutes < 60 -> t("%d MIN FA", minutes)
        days == 0L -> t("%d H FA", hours)
        days == 1L -> t("IERI")
        days < 7 -> t("%d GIORNI FA", days)
        else -> java.text.SimpleDateFormat(t("dd/MM"), com.example.xaosmusicplayer.i18n.I18n.language.locale).format(java.util.Date(at))
    }
}

/** Riga di classifica: posizione a matrice di punti, poi il contenuto, poi il conteggio. */
@Composable
private fun RankedRow(
    position: Int,
    title: String,
    subtitle: String?,
    plays: Int,
    onClick: () -> Unit,
) {
    val colors = Xaos.colors
    if (position > 1) Hairline(Modifier.padding(horizontal = Gap.card))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Gap.card, vertical = Gap.row),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = position.toString().padStart(2, '0'),
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = MaterialTheme.typography.titleLarge.fontSize,
            ),
            // Il primo posto è l'unico nel colore d'accento.
            color = if (position == 1) colors.accentInk else colors.inkTertiary,
            modifier = Modifier.width(34.dp),
        )
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = Gap.m),
            verticalArrangement = Arrangement.spacedBy(Gap.xxs),
        ) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "[$plays]",
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkTertiary,
        )
    }
}

@Composable
private fun GenreChips(genres: List<RankedName>) {
    val colors = Xaos.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Gap.screen),
        horizontalArrangement = Arrangement.spacedBy(Gap.inline),
    ) {
        genres.forEachIndexed { index, genre ->
            val shape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(colors.card, shape)
                    .border(1.dp, colors.line, shape)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(Gap.inline),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (index == 0) AccentDot(size = 5.dp)
                Text(
                    text = genre.name.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.ink,
                    maxLines = 1,
                )
                Text(
                    text = genre.plays.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkTertiary,
                )
            }
        }
    }
}

@Composable
private fun RecentCard(entry: RecentEntry, onClick: () -> Unit) {
    val colors = Xaos.colors
    Column(
        modifier = Modifier
            .width(150.dp)
            .nothingCard()
            .clickable(onClick = onClick)
            .padding(Gap.tile),
        verticalArrangement = Arrangement.spacedBy(Gap.xxs),
    ) {
        Artwork(
            uri = entry.album.artworkUri,
            cornerRadius = 14,
            modifier = Modifier.size(138.dp),
        )
        Spacer(Modifier.height(Gap.xs))
        Text(
            text = MusicRepository.displayName(entry.album.title).uppercase(),
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Gap.tile),
        )
        Text(
            text = MusicRepository.displayName(entry.album.artist),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Gap.tile, end = Gap.tile, bottom = Gap.tile),
        )
    }
}

@Composable
private fun RecapCard(recap: MonthlyRecap) {
    val colors = Xaos.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Gap.screen)
            .nothingCard()
            .padding(Gap.card),
        verticalArrangement = Arrangement.spacedBy(Gap.card),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Stat(value = recap.minutesListened.toString(), label = t("MINUTI"))
            Stat(value = recap.playCount.toString(), label = t("ASCOLTI"))
            Stat(value = recap.distinctSongs.toString(), label = t("BRANI"))
        }

        if (recap.topArtist != null) {
            Hairline()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Gap.xs),
                ) {
                    Text(
                        text = t("ARTISTA DEL MESE"),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                    Text(
                        text = MusicRepository.displayName(recap.topArtist).uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.accentInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = if (recap.topArtistPlays == 1) t("[1 ASCOLTO]")
                    else t("[%d ASCOLTI]", recap.topArtistPlays),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                )
            }
        }
    }
}

@Composable
private fun RowScope.Stat(value: String, label: String) {
    val colors = Xaos.colors
    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(Gap.xs),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineLarge,
            color = colors.ink,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
        )
    }
}

/**
 * Card di una playlist automatica: una copertina, il conteggio, e due azioni
 * distinte — riprodurre subito o aprire l'elenco.
 */
@Composable
private fun AutoPlaylistCard(
    songs: List<Song>,
    caption: String,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
) {
    val colors = Xaos.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Gap.screen)
            .nothingCard()
            .clickable(onClick = onOpen)
            .padding(Gap.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            uri = songs.firstOrNull()?.artworkUri,
            cornerRadius = 12,
            modifier = Modifier.size(64.dp),
        )
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = Gap.m),
            verticalArrangement = Arrangement.spacedBy(Gap.xxs),
        ) {
            Text(
                text = if (songs.size == 1) t("1 BRANO") else t("%d BRANI", songs.size),
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .padding(end = Gap.xs)
                .size(46.dp)
                .clip(CircleShape)
                .background(colors.accent, CircleShape)
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = XaosIcons.Play,
                contentDescription = t("Riproduci"),
                tint = colors.onAccent,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun EmptyHome() {
    val colors = Xaos.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gap.xxl, vertical = Gap.empty),
        verticalArrangement = Arrangement.spacedBy(Gap.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = t("ANCORA NIENTE QUI"),
            style = MaterialTheme.typography.labelLarge,
            color = colors.inkSecondary,
        )
        Text(
            text = t(
                "Ascolta qualcosa dalla libreria: questa schermata si popola " +
                    "da sola con quello che riproduci."
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkTertiary,
        )
    }
}
