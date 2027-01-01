package com.chuikoff.obd.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuikoff.obd.sensors.FuelHistory
import com.chuikoff.obd.sensors.FuelHistoryEntry
import com.chuikoff.obd.sensors.FuelSeason
import com.chuikoff.obd.sensors.SeasonSummary
import com.chuikoff.obd.ui.theme.CockpitColors
import com.chuikoff.obd.viewmodel.ObdUiState
import java.util.Locale

private val TnumStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun FuelHistoryScreen(
    state: ObdUiState,
    onBack: () -> Unit,
    onResetTrip: () -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onClearHistory: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedSeason by remember { mutableStateOf<FuelSeason?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<FuelHistoryEntry?>(null) }

    val allEntries = state.fuelHistory
    val filtered = remember(allEntries, selectedSeason) {
        if (selectedSeason == null) allEntries
        else allEntries.filter { it.season() == selectedSeason }
    }
    val seasonSummaries = remember(allEntries) { FuelHistory.summarizeBySeason(allEntries) }
    val winterSummer = remember(seasonSummaries) { FuelHistory.winterVsSummerRu(seasonSummaries) }
    val trip = state.fuelTrip

    Column(
        Modifier
            .fillMaxSize()
            .background(CockpitColors.Bg)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) {
                Text("← Назад", color = CockpitColors.Emerald, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            if (allEntries.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }) {
                    Text("Очистить", color = CockpitColors.Red)
                }
            }
        }
        Text(
            "История расхода",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = CockpitColors.TextPrimary
        )
        Text(
            "${state.selectedProfile.displayNameRu} · ${pluralPeriods(allEntries.size)}",
            style = MaterialTheme.typography.bodySmall,
            color = CockpitColors.TextSecondary
        )
        Spacer(Modifier.height(12.dp))

        // Season filter chips
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChipPill("Все", selectedSeason == null) { selectedSeason = null }
            FuelSeason.entries.forEach { season ->
                FilterChipPill(
                    label = "${seasonGlyph(season)} ${season.titleRu}",
                    selected = selectedSeason == season
                ) { selectedSeason = if (selectedSeason == season) null else season }
            }
        }
        Spacer(Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Current active period
            item(key = "current") {
                CurrentPeriodCard(
                    startedAtMs = trip.startedAtMs,
                    avg = trip.avgLPer100Km,
                    km = trip.km,
                    liters = trip.liters,
                    modeTitle = trip.mode.titleRu,
                    onResetClick = { confirmReset = true }
                )
            }

            // Seasonal comparison
            if (seasonSummaries.isNotEmpty()) {
                item(key = "seasons_title") {
                    SectionLabel("Сравнение по сезонам")
                }
                item(key = "seasons_card") {
                    SeasonalComparisonCard(seasonSummaries, winterSummer)
                }
            }

            // Archived periods
            item(key = "archive_title") {
                SectionLabel(
                    if (selectedSeason == null) "Прошлые периоды"
                    else "Прошлые периоды · ${selectedSeason!!.titleRu}"
                )
            }

            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
                        border = BorderStroke(1.dp, CockpitColors.Border)
                    ) {
                        Text(
                            if (allEntries.isEmpty())
                                "Пока нет сохранённых периодов. При каждом сбросе (если пройдено от 1 км) период сохраняется здесь с датами «от» и «до», чтобы потом сравнить зиму и лето."
                            else
                                "За сезон «${selectedSeason?.titleRu}» сохранённых периодов ещё нет.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitColors.TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { entry ->
                    HistoryEntryCard(
                        entry = entry,
                        currentAvg = trip.avgLPer100Km,
                        onDelete = { pendingDelete = entry }
                    )
                }
            }

            item(key = "spacer_bottom") { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = CockpitColors.CardElevated,
            title = { Text("Сбросить средний расход?", color = CockpitColors.TextPrimary) },
            text = {
                Text(
                    if (trip.km >= 1.0)
                        "Текущий период (%.1f км, %.1f л/100 км) сохранится в историю, и начнётся новый отсчёт.".format(
                            Locale.US, trip.km, trip.avgLPer100Km ?: 0.0
                        )
                    else
                        "Пройдено меньше 1 км — период не попадёт в историю, счётчик начнётся заново.",
                    color = CockpitColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; onResetTrip() }) {
                    Text("Сбросить", color = CockpitColors.Emerald)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Отмена") }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = CockpitColors.CardElevated,
            title = { Text("Очистить всю историю?", color = CockpitColors.TextPrimary) },
            text = {
                Text(
                    "Все сохранённые периоды расхода для «${state.selectedProfile.displayNameRu}» будут удалены без возможности восстановления.",
                    color = CockpitColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClearHistory() }) {
                    Text("Очистить", color = CockpitColors.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Отмена") }
            }
        )
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = CockpitColors.CardElevated,
            title = { Text("Удалить период?", color = CockpitColors.TextPrimary) },
            text = {
                Text(
                    "${FuelHistory.formatRangeRu(entry.startedAtMs, entry.endedAtMs)} · " +
                        String.format(Locale.US, "%.1f л/100 км (%.0f км)", entry.avgLPer100Km, entry.distanceKm),
                    color = CockpitColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { onDeleteEntry(entry.id); pendingDelete = null }) {
                    Text("Удалить", color = CockpitColors.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) CockpitColors.TextPrimary else CockpitColors.Card
    val fg = if (selected) CockpitColors.Bg else CockpitColors.TextSecondary
    val border = if (selected) CockpitColors.TextPrimary else CockpitColors.BorderStrong
    Box(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        fontSize = 12.sp,
        letterSpacing = 1.2.sp,
        color = CockpitColors.TextMuted,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun CurrentPeriodCard(
    startedAtMs: Long,
    avg: Double?,
    km: Double,
    liters: Double,
    modeTitle: String,
    onResetClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF0F1F17), CockpitColors.Card)))
            .border(1.dp, CockpitColors.EmeraldBorder, shape)
            .padding(16.dp)
    ) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ТЕКУЩИЙ ПЕРИОД",
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold,
                    color = CockpitColors.Emerald,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onResetClick,
                    border = BorderStroke(1.dp, CockpitColors.EmeraldBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Сбросить", color = CockpitColors.Emerald, fontSize = 13.sp)
                }
            }
            Text(
                "${FuelHistory.formatStartRu(startedAtMs)} — сейчас",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = CockpitColors.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    avg?.let { String.format(Locale.US, "%.1f", it) } ?: "копится…",
                    style = TnumStyle,
                    fontSize = if (avg != null) 44.sp else 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = CockpitColors.TextPrimary
                )
                if (avg != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "л/100 км",
                        fontSize = 15.sp,
                        color = CockpitColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 7.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                String.format(
                    Locale.US,
                    "%.1f км  ·  %.2f л  ·  %s  ·  сброс: %s",
                    km, liters, FuelSeason.of(startedAtMs).shortRu, modeTitle.lowercase()
                ),
                style = TnumStyle,
                fontSize = 13.sp,
                color = CockpitColors.TextSecondary
            )
        }
    }
}

@Composable
private fun SeasonalComparisonCard(summaries: List<SeasonSummary>, winterSummer: String?) {
    val maxAvg = (summaries.maxOfOrNull { it.avgLPer100Km } ?: 15.0).coerceAtLeast(10.0) * 1.15
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            summaries.forEach { s ->
                val frac = (s.avgLPer100Km / maxAvg).toFloat().coerceIn(0.08f, 1f)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${seasonGlyph(s.season)} ${s.season.titleRu}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CockpitColors.TextPrimary,
                        modifier = Modifier.width(88.dp)
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(CockpitColors.Track)
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(frac)
                                .height(14.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(seasonColor(s.season))
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        String.format(Locale.US, "%.1f", s.avgLPer100Km),
                        style = TnumStyle,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = CockpitColors.TextPrimary,
                        modifier = Modifier.width(42.dp)
                    )
                }
            }
            if (winterSummer != null) {
                Text(
                    winterSummer,
                    fontSize = 13.sp,
                    color = CockpitColors.TextSecondary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun HistoryEntryCard(
    entry: FuelHistoryEntry,
    currentAvg: Double?,
    onDelete: () -> Unit
) {
    val season = entry.season()
    val badgeBg = seasonColor(season).copy(alpha = 0.16f)
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Text(seasonGlyph(season), fontSize = 18.sp, color = seasonColor(season))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    FuelHistory.formatRangeRu(entry.startedAtMs, entry.endedAtMs),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CockpitColors.TextPrimary
                )
                Text(
                    String.format(
                        Locale.US,
                        "%.0f км · %.1f л · %s",
                        entry.distanceKm, entry.fuelLiters, entry.reason.titleRu
                    ),
                    style = TnumStyle,
                    fontSize = 12.sp,
                    color = CockpitColors.TextSecondary
                )
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.padding(top = 0.dp)
                ) {
                    Text("Удалить", fontSize = 12.sp, color = CockpitColors.TextMuted)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    String.format(Locale.US, "%.1f", entry.avgLPer100Km),
                    style = TnumStyle,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = CockpitColors.TextPrimary
                )
                Text("л/100 км", fontSize = 11.sp, color = CockpitColors.TextSecondary)
                if (currentAvg != null) {
                    val diff = entry.avgLPer100Km - currentAvg
                    val diffColor = when {
                        diff < -0.05 -> CockpitColors.Emerald
                        diff > 0.05 -> CockpitColors.Red
                        else -> CockpitColors.TextMuted
                    }
                    Text(
                        String.format(Locale.US, "%+.1f к текущему", diff),
                        style = TnumStyle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = diffColor
                    )
                }
            }
        }
    }
}

private fun seasonGlyph(s: FuelSeason): String = when (s) {
    FuelSeason.WINTER -> "❄"
    FuelSeason.SPRING -> "✿"
    FuelSeason.SUMMER -> "☀"
    FuelSeason.AUTUMN -> "🍂"
}

private fun seasonColor(s: FuelSeason): Color = when (s) {
    FuelSeason.WINTER -> CockpitColors.IceBlue
    FuelSeason.SPRING -> CockpitColors.Emerald
    FuelSeason.SUMMER -> CockpitColors.Amber
    FuelSeason.AUTUMN -> CockpitColors.Orange
}

private fun pluralPeriods(n: Int): String {
    val mod10 = n % 10
    val mod100 = n % 100
    val word = when {
        mod100 in 11..14 -> "периодов"
        mod10 == 1 -> "период"
        mod10 in 2..4 -> "периода"
        else -> "периодов"
    }
    return "$n $word"
}
