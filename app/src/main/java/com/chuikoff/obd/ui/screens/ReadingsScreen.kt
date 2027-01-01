package com.chuikoff.obd.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chuikoff.obd.sensors.CretaAtf
import com.chuikoff.obd.sensors.CvtFormula
import com.chuikoff.obd.sensors.EngineExtras
import com.chuikoff.obd.sensors.FuelHistory
import com.chuikoff.obd.sensors.FuelTripSnapshot
import com.chuikoff.obd.sensors.SensorReading
import com.chuikoff.obd.ui.TempColorScale
import com.chuikoff.obd.ui.copyText
import com.chuikoff.obd.ui.shareText
import com.chuikoff.obd.ui.theme.CockpitColors
import com.chuikoff.obd.viewmodel.ConnectionState
import com.chuikoff.obd.viewmodel.ObdUiState
import java.util.Locale

private val Tnum = TextStyle(fontFeatureSettings = "tnum")

private val GAUGE_SENSOR_IDS = setOf("cvt_temp", CretaAtf.SENSOR_ID, "coolant_temp", "ambient_temp", EngineExtras.ID_VOLTAGE)

@Composable
fun ReadingsScreen(
    state: ObdUiState,
    onCvtFormula: (CvtFormula) -> Unit = {},
    onCvtDebugExtra: (Boolean) -> Unit = {},
    onClearCvtLog: () -> Unit = {},
    cvtExport: () -> String = { "" },
    onSaveDiag: () -> Unit = {},
    onShareDiag: () -> Unit = {},
    onResetFuelTrip: () -> Unit = {},
    onSetHidden: (String, Boolean) -> Unit = { _, _ -> },
    onReconnect: () -> Unit = {},
    onOpenFuelHistory: () -> Unit = {}
) {
    val showCvtDebug = state.selectedProfile.id == "mitsubishi_outlander_gf_gg"
    val fuelVisible = EngineExtras.ID_FUEL !in state.hiddenReadings

    Column(
        Modifier
            .fillMaxSize()
            .background(CockpitColors.Bg)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header: title + profile + live connection pill
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Показания",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = CockpitColors.TextPrimary
                )
                Text(
                    state.selectedProfile.displayNameRu,
                    style = MaterialTheme.typography.bodySmall,
                    color = CockpitColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            ConnectionPill(state.connectionState, state.reconnecting)
        }

        if (state.lastAdapter != null || state.connectedAddress != null) {
            Spacer(Modifier.height(10.dp))
            val busy = state.reconnecting || state.connectionState is ConnectionState.Connecting
            OutlinedButton(
                onClick = onReconnect,
                enabled = !busy && !state.dtcBusy && !state.passportBusy && !state.diagBusy && !state.cvtOilBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CockpitColors.BorderStrong),
                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                    containerColor = Color(0xFF0C0F14),
                    contentColor = CockpitColors.TextPrimary
                )
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = CockpitColors.Emerald
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Переподключение…", fontWeight = FontWeight.SemiBold)
                } else {
                    Text("⟳  Переподключиться", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            state.linkNote?.let { note ->
                item(key = "link_note") {
                    Text(note, color = CockpitColors.Red, style = MaterialTheme.typography.bodySmall)
                }
            }

            // Hero Average Fuel card — ALWAYS shown (unless user hid it), even while disconnected
            if (fuelVisible) {
                item(key = "hero_fuel") {
                    HeroFuelCard(
                        snapshot = state.fuelTrip,
                        connected = state.connectionState is ConnectionState.Connected,
                        onOpenHistory = onOpenFuelHistory,
                        onHide = { onSetHidden(EngineExtras.ID_FUEL, true) }
                    )
                }
            }

            when (state.connectionState) {
                is ConnectionState.Disconnected -> {
                    item(key = "disconnected_hint") {
                        CockpitStatusBanner("Адаптер не подключён. Подключите на вкладке «Подключ.» или нажмите «Переподключиться».")
                    }
                }
                is ConnectionState.Connecting -> {
                    item(key = "connecting_hint") {
                        CockpitStatusBanner("Подключение к адаптеру…")
                    }
                }
                is ConnectionState.Connected -> {
                    val otherVisible = state.readings.filter {
                        it.sensorId != EngineExtras.ID_FUEL && it.sensorId !in state.hiddenReadings
                    }
                    if (state.readings.isEmpty()) {
                        item(key = "polling_hint") {
                            CockpitStatusBanner(if (state.isPolling) "Опрос датчиков…" else "Нет данных")
                        }
                    } else {
                        val gaugeReadings = otherVisible.filter { it.sensorId in GAUGE_SENSOR_IDS }
                        val compactReadings = otherVisible.filter { it.sensorId !in GAUGE_SENSOR_IDS }
                        val cvtReading = otherVisible.firstOrNull { it.sensorId == "cvt_temp" }

                        // 2-column circular ring gauge grid
                        gaugeReadings.chunked(2).forEachIndexed { rowIdx, pair ->
                            item(key = "gauge_row_$rowIdx") {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { r ->
                                        Box(Modifier.weight(1f)) {
                                            GaugeTile(r, onHide = { onSetHidden(r.sensorId, true) })
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        // Compact row for RPM / lockup / any other sensor
                        if (compactReadings.isNotEmpty() || cvtReading?.statusLine != null) {
                            item(key = "compact_row") {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    compactReadings.forEach { r ->
                                        Box(Modifier.weight(1f)) {
                                            CompactTile(r, onHide = { onSetHidden(r.sensorId, true) })
                                        }
                                    }
                                    cvtReading?.statusLine?.let { lockup ->
                                        Box(Modifier.weight(1f)) {
                                            LockupMiniTile(
                                                statusLine = lockup,
                                                statusArgb = cvtReading.statusArgb
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "visibility") {
                VisibilityBlock(state, onSetHidden)
            }

            if (state.connectionState is ConnectionState.Connected || (showCvtDebug && state.cvtLog.isNotEmpty())) {
                item(key = "diagnostics") {
                    DiagnosticsBlock(
                        state, showCvtDebug, onCvtFormula, onCvtDebugExtra,
                        onClearCvtLog, cvtExport, onSaveDiag, onShareDiag, onResetFuelTrip
                    )
                }
            }

            item(key = "bottom_pad") { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ConnectionPill(state: ConnectionState, reconnecting: Boolean) {
    val (bg, border, dot, text) = when {
        reconnecting || state is ConnectionState.Connecting ->
            Quad(Color(0xFF2B210E), Color(0xFF5A441A), CockpitColors.Amber, "Подключение…")
        state is ConnectionState.Connected ->
            Quad(CockpitColors.EmeraldBg, CockpitColors.EmeraldBorder, CockpitColors.Emerald, "Подключено")
        else ->
            Quad(CockpitColors.CardElevated, CockpitColors.BorderStrong, CockpitColors.TextMuted, "Нет связи")
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dot)
        )
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = dot)
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun CockpitStatusBanner(text: String) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = CockpitColors.TextSecondary,
            modifier = Modifier.padding(14.dp)
        )
    }
}

/** Hero Average Fuel card with OLED semicircular arc gauge, persisted stats & quick jump to History. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeroFuelCard(
    snapshot: FuelTripSnapshot,
    connected: Boolean,
    onOpenHistory: () -> Unit,
    onHide: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val avg = snapshot.avgLPer100Km
    val gaugeColor = when {
        avg == null -> CockpitColors.TextMuted
        avg <= 9.5 -> CockpitColors.Emerald
        avg <= 13.0 -> CockpitColors.Amber
        else -> CockpitColors.Red
    }
    val progress = avg?.let { (it / 20.0).toFloat().coerceIn(0.03f, 1f) } ?: 0f
    val shape = RoundedCornerShape(24.dp)

    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF101C17), CockpitColors.Card)
                )
            )
            .border(1.dp, CockpitColors.Border, shape)
            .combinedClickable(onClick = onOpenHistory, onLongClick = { menu = true })
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("История расхода") },
                onClick = { menu = false; onOpenHistory() }
            )
            DropdownMenuItem(
                text = { Text("Скрыть «Средний расход»") },
                onClick = { menu = false; onHide() }
            )
        }

        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "СРЕДНИЙ РАСХОД",
                    fontSize = 12.sp,
                    letterSpacing = 1.6.sp,
                    color = CockpitColors.TextSecondary,
                    fontWeight = FontWeight.SemiBold
                )
                if (!connected || snapshot.liveNote != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "· ${snapshot.liveNote ?: "нет связи"}",
                        fontSize = 11.sp,
                        color = CockpitColors.Amber,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // Semicircular arc gauge (0..20 л/100 км)
            Box(
                Modifier
                    .width(240.dp)
                    .height(132.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 12.dp.toPx()
                    val diameter = size.width - stroke * 2f
                    val topLeft = Offset(stroke, stroke / 2f)
                    val arcSize = Size(diameter, diameter)
                    drawArc(
                        color = CockpitColors.Track,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    if (progress > 0f) {
                        drawArc(
                            color = gaugeColor,
                            startAngle = 180f,
                            sweepAngle = 180f * progress,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    Text(
                        text = avg?.let { String.format(Locale.US, "%.1f", it) } ?: "копится…",
                        style = Tnum,
                        fontSize = if (avg != null) 50.sp else 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = CockpitColors.TextPrimary
                    )
                    Text(
                        text = if (avg != null) "л/100 км"
                        else String.format(Locale.US, "%.1f из 1.0 км", snapshot.km),
                        style = Tnum,
                        fontSize = 13.sp,
                        color = CockpitColors.TextSecondary
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("0", fontSize = 11.sp, color = CockpitColors.TextMuted)
                    Text("20", fontSize = 11.sp, color = CockpitColors.TextMuted)
                }
            }

            if (avg == null && snapshot.lastArchivedAvg != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    String.format(Locale.US, "прошлый период: %.1f л/100 км", snapshot.lastArchivedAvg),
                    style = Tnum,
                    fontSize = 12.sp,
                    color = CockpitColors.Emerald
                )
            }

            Spacer(Modifier.height(10.dp))

            // Divider + 3 stats columns
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(CockpitColors.Border)
            )
            Spacer(Modifier.height(10.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatCell(String.format(Locale.US, "%.1f км", snapshot.km), "пройдено")
                StatCell(String.format(Locale.US, "%.2f л", snapshot.liters), "израсходовано")
                val rightVal = snapshot.instantText?.removeSuffix(" л/100км") ?: "—"
                StatCell(rightVal, if (connected) "сейчас" else "нет связи")
            }

            Spacer(Modifier.height(8.dp))

            val tankPart = snapshot.tankLiters?.let { String.format(Locale.US, " · в баке %.1f л", it) } ?: ""
            Text(
                "с ${FuelHistory.formatStartRu(snapshot.startedAtMs)} · сброс: ${snapshot.mode.titleRu.lowercase()}$tankPart",
                style = Tnum,
                fontSize = 12.sp,
                color = CockpitColors.TextMuted,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(12.dp))

            // History pill button
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CockpitColors.EmeraldBg)
                    .border(1.dp, CockpitColors.EmeraldBorder, RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenHistory),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "История расхода ›",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CockpitColors.Emerald
                )
            }
        }
    }
}

@Composable
private fun StatCell(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = Tnum,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = CockpitColors.TextPrimary
        )
        Text(label, fontSize = 11.sp, color = CockpitColors.TextMuted)
    }
}

/** 2-column circular ring gauge tile for temperatures & battery voltage. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GaugeTile(reading: SensorReading, onHide: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val kind = TempColorScale.kindFor(reading.sensorId, reading.displayName)
    val band = if (kind != null && reading.value != null) TempColorScale.band(kind, reading.value) else null
    val accent = (band?.argb ?: reading.valueArgb)?.let { Color(it) } ?: CockpitColors.TextPrimary
    val fraction = gaugeFraction(reading.sensorId, reading.value)

    Card(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = {}, onLongClick = { menu = true }),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border)
    ) {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Скрыть «${reading.displayName}»") },
                onClick = { menu = false; onHide() }
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .alpha(if (reading.isStale) 0.55f else 1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(Modifier.size(46.dp)) {
                val stroke = 5.dp.toPx()
                val inset = stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(
                    color = CockpitColors.Track,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                if (fraction > 0f) {
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = 360f * fraction,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    shortTileTitle(reading),
                    fontSize = 12.sp,
                    color = CockpitColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val valueText = when {
                    reading.value == null -> "—"
                    reading.displayText != null -> reading.displayText
                    kind != null -> TempColorScale.valueText(kind, reading.value, reading.unit)
                    else -> String.format(Locale.US, "%.0f %s", reading.value, reading.unit)
                }
                Text(
                    valueText,
                    style = Tnum,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (reading.value != null) accent else CockpitColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (reading.value == null) {
                    Text("нет данных", fontSize = 10.sp, color = CockpitColors.Red)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactTile(reading: SensorReading, onHide: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val accent = reading.valueArgb?.let { Color(it) } ?: CockpitColors.TextPrimary
    Card(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = {}, onLongClick = { menu = true }),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border)
    ) {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Скрыть «${reading.displayName}»") },
                onClick = { menu = false; onHide() }
            )
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                reading.displayName,
                fontSize = 12.sp,
                color = CockpitColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                reading.displayText ?: reading.value?.let { String.format(Locale.US, "%.0f %s", it, reading.unit) } ?: "—",
                style = Tnum,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LockupMiniTile(statusLine: String, statusArgb: Long?) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text("Блокировка ГТ", fontSize = 12.sp, color = CockpitColors.TextSecondary, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(
                statusLine.removePrefix("Блокировка ГТ: ").removePrefix("ГТ: "),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = statusArgb?.let { Color(it) } ?: CockpitColors.Emerald,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun shortTileTitle(r: SensorReading): String = when (r.sensorId) {
    "cvt_temp" -> "CVT"
    CretaAtf.SENSOR_ID -> "Коробка"
    "coolant_temp" -> "ОЖ"
    "ambient_temp" -> "Снаружи"
    EngineExtras.ID_VOLTAGE -> "Напряжение"
    else -> r.displayName
}

private fun gaugeFraction(sensorId: String, value: Double?): Float {
    if (value == null) return 0f
    return when (sensorId) {
        "cvt_temp", CretaAtf.SENSOR_ID -> ((value + 10.0) / 130.0).toFloat().coerceIn(0.05f, 1f)
        "coolant_temp" -> (value / 120.0).toFloat().coerceIn(0.05f, 1f)
        "ambient_temp" -> ((value + 30.0) / 70.0).toFloat().coerceIn(0.08f, 1f)
        EngineExtras.ID_VOLTAGE -> ((value - 10.0) / 6.0).toFloat().coerceIn(0.08f, 1f)
        else -> 0.5f
    }
}

/** Names for cards that may be hidden (and so not polled → absent from [ObdUiState.readings]). */
private val KNOWN_CARDS = linkedMapOf(
    "coolant_temp" to "Температура ОЖ",
    "cvt_temp" to "Температура CVT",
    CretaAtf.SENSOR_ID to "Температура АКПП",
    "ambient_temp" to "Температура снаружи",
    EngineExtras.ID_VOLTAGE to "Напряжение",
    EngineExtras.ID_RPM to "Обороты",
    EngineExtras.ID_FUEL to "Средний расход"
)

/** Collapsible «Показания на экране»: checkboxes to show cards hidden by long-press. */
@Composable
private fun VisibilityBlock(state: ObdUiState, onSetHidden: (String, Boolean) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val names = linkedMapOf<String, String>()
    state.readings.forEach { names[it.sensorId] = it.displayName }
    if (EngineExtras.ID_FUEL !in names) names[EngineExtras.ID_FUEL] = "Средний расход"
    state.hiddenReadings.forEach { id -> if (id !in names) names[id] = KNOWN_CARDS[id] ?: id }
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Показания на экране" + if (state.hiddenReadings.isNotEmpty()) " (скрыто: ${state.hiddenReadings.size})" else "",
                    style = MaterialTheme.typography.titleSmall,
                    color = CockpitColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { open = !open }) { Text(if (open) "Свернуть" else "Настроить") }
            }
            if (open) {
                Text(
                    "Долгое нажатие на карточку — «Скрыть». Скрытые не показываются и в Android Auto; " +
                        "напряжение и обороты при этом не опрашиваются. Средний расход копится и скрытым. " +
                        "Предупреждения (перегрев, гололёд) работают всегда.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CockpitColors.TextSecondary
                )
                names.forEach { (id, name) ->
                    val shown = id !in state.hiddenReadings
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(value = shown, onValueChange = { onSetHidden(id, !it) }),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = shown, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(name, color = CockpitColors.TextPrimary)
                    }
                }
            }
        }
    }
}

/** Collapsible «Диагностика»: CVT card + per-sensor technical info (legend, source, RAW, filter). */
@Composable
private fun DiagnosticsBlock(
    state: ObdUiState,
    showCvtDebug: Boolean,
    onCvtFormula: (CvtFormula) -> Unit,
    onCvtDebugExtra: (Boolean) -> Unit,
    onClearCvtLog: () -> Unit,
    cvtExport: () -> String,
    onSaveDiag: () -> Unit,
    onShareDiag: () -> Unit,
    onResetFuelTrip: () -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Диагностика", style = MaterialTheme.typography.titleMedium, color = CockpitColors.TextPrimary, modifier = Modifier.weight(1f))
                TextButton(onClick = { open = !open }) { Text(if (open) "Свернуть" else "Развернуть") }
            }
            DiagSaveCard(state, onSaveDiag, onShareDiag)
            if (open) {
                if (showCvtDebug) {
                    Spacer(Modifier.height(8.dp))
                    CvtDebugCard(state, onCvtFormula, onCvtDebugExtra, onClearCvtLog, cvtExport)
                } else if (state.cvtLog.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    GearboxLogCard(state, onClearCvtLog, cvtExport)
                }
                state.readings.forEach { r ->
                    Spacer(Modifier.height(8.dp))
                    SensorTechInfo(r, onResetFuelTrip)
                }
                if (showCvtDebug) {
                    Spacer(Modifier.height(8.dp))
                    CvtOilTechInfo(state.cvtOilAttempt ?: state.cvtOil)
                }
            }
        }
    }
}

/** EXPERIMENTAL 2110: every decode candidate + exact raw, to confirm the right bytes in the car. */
@Composable
private fun CvtOilTechInfo(r: com.chuikoff.obd.sensors.CvtOilDegradation.Result?) {
    val small = MaterialTheme.typography.labelSmall
    val dim = CockpitColors.TextSecondary
    Column {
        Text("Деградация масла CVT (2110 @7E1, экспериментально)", style = MaterialTheme.typography.titleSmall)
        if (r == null) {
            Text("Ещё не читалось (читается раз за подключение, ~30 с после старта, или кнопкой на вкладке «Авто»)", style = small, color = dim)
            return@Column
        }
        Text("Показано: ${r.value ?: "—"} · ${r.source}", style = small, color = dim)
        Text("Варианты: ${r.candidatesText}", style = small, color = dim, fontFamily = FontFamily.Monospace)
        r.error?.let { Text(it, style = small, color = CockpitColors.Red) }
        r.payloadHex?.let { Text("Данные после 61 10: $it", style = small, fontFamily = FontFamily.Monospace) }
        if (r.rawVisible.isNotBlank()) Text("RAW: ${r.rawVisible}", style = small, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun SensorTechInfo(reading: SensorReading, onResetFuelTrip: () -> Unit = {}) {
    val kind = TempColorScale.kindFor(reading.sensorId, reading.displayName)
    val small = MaterialTheme.typography.labelSmall
    val dim = CockpitColors.TextSecondary
    Column {
        Text(reading.displayName, style = MaterialTheme.typography.titleSmall)
        reading.rawValue?.let { Text("Сырой датчик: %.1f °C".format(it), style = small, color = dim) }
        reading.detail?.let { Text(it, style = small, color = dim) }
        if (kind != null) Text("Шкала: " + TempColorScale.legend(kind), style = small, color = dim)
        if (reading.sensorId == "cvt_temp" && reading.statusLine == null) {
            Text("Блокировка ГТ: — (нет данных 2103)", style = small, color = dim)
        }
        reading.note?.let { Text("Источник: $it", style = small, color = dim) }
        reading.error?.let { Text(it, style = small, color = CockpitColors.Red) }
        reading.rawHex?.let { Text("RAW: $it", style = small, fontFamily = FontFamily.Monospace) }
        if (reading.sensorId == EngineExtras.ID_FUEL) {
            TextButton(onClick = onResetFuelTrip) { Text("Сбросить средний расход") }
        }
    }
}

/** 6AT (Creta) ATF probe log: every candidate's RAW, copy/share to pick the right byte. */
@Composable
private fun GearboxLogCard(state: ObdUiState, onClearCvtLog: () -> Unit, cvtExport: () -> String) {
    val context = LocalContext.current
    val log = state.cvtLog
    val small = MaterialTheme.typography.labelSmall
    Column(Modifier.fillMaxWidth()) {
        Text("Лог коробки (экспериментально)", style = MaterialTheme.typography.titleMedium)
        log.filter { it.request.contains("probe") || it.request.contains("raw ") }.takeLast(6).forEach { e ->
            Text(
                "${e.request} → ${e.valueC?.let { "%.0f °C".format(it) } ?: "—"} · ${e.candidates ?: e.frameSummary}",
                style = small, fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val pad = PaddingValues(horizontal = 4.dp)
            OutlinedButton(onClick = { copyText(context, "Gearbox log", "Лог коробки скопирован", cvtExport()) }, modifier = Modifier.weight(1f), contentPadding = pad) {
                Text("Копировать (${log.size})", maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(onClick = { shareText(context, "OBD — лог коробки", "Поделиться логом коробки", cvtExport()) }, modifier = Modifier.weight(1f), contentPadding = pad) {
                Text("Поделиться", maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
            TextButton(onClick = onClearCvtLog, modifier = Modifier.weight(0.8f), contentPadding = pad) {
                Text("Очистить", maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** CVT diagnostics: last frame decode, formula choice, copy/share of the last ~50 raw replies. */
@Composable
private fun CvtDebugCard(
    state: ObdUiState,
    onCvtFormula: (CvtFormula) -> Unit,
    onCvtDebugExtra: (Boolean) -> Unit,
    onClearCvtLog: () -> Unit,
    cvtExport: () -> String
) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val log = state.cvtLog
    val last2103 = log.lastOrNull { it.request == "2103" }
    val last2102 = log.lastOrNull { it.request == "2102" }

    Column(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Диагностика CVT (2103)",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Свернуть" else "Развернуть")
                }
            }
            if (last2103 != null) {
                Text("Кадр: ${last2103.frameSummary}", style = MaterialTheme.typography.labelSmall)
                last2103.candidates?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                }
                last2103.error?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = CockpitColors.Red)
                }
            } else {
                Text("Пока нет ответов 2103", style = MaterialTheme.typography.labelSmall)
            }

            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Text("Формула count → °C", style = MaterialTheme.typography.labelLarge)
                CvtFormula.entries.forEach { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = state.cvtFormula == f, onClick = { onCvtFormula(f) }),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = state.cvtFormula == f, onClick = { onCvtFormula(f) })
                        Text(f.titleRu, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(
                    "Проверка: после ночи стоянки (холодный старт) CVT ≈ температуре снаружи. " +
                        "Правильная формула та, что на холодную показывает ≈ улицу.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CockpitColors.TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Также читать 2102 (напряжение датчика)",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = state.cvtDebugExtra, onCheckedChange = onCvtDebugExtra)
                }
                last2102?.let { e ->
                    Text(e.candidates ?: e.frameSummary, style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace)
                }
                last2103?.let {
                    Spacer(Modifier.height(6.dp))
                    Text("RAW как есть: ${it.rawVisible}", style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace)
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val pad = PaddingValues(horizontal = 4.dp)
                OutlinedButton(onClick = { copyText(context, "CVT log", "CVT лог скопирован", cvtExport()) }, modifier = Modifier.weight(1f), contentPadding = pad) {
                    Text("Копировать (${log.size})", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(onClick = { shareText(context, "OBD Outlander — CVT лог", "Поделиться CVT логом", cvtExport()) }, modifier = Modifier.weight(1f), contentPadding = pad) {
                    Text("Поделиться", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onClearCvtLog, modifier = Modifier.weight(0.8f), contentPadding = pad) {
                    Text("Очистить", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
