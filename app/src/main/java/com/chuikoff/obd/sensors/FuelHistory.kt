package com.chuikoff.obd.sensors

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Why a fuel period was closed and archived. */
enum class FuelResetReason(val titleRu: String) {
    MANUAL("вручную"),
    DAILY("раз в сутки"),
    CONNECT("при подключении");

    companion object {
        fun of(name: String?): FuelResetReason = entries.firstOrNull { it.name == name } ?: MANUAL
    }
}

enum class FuelSeason(val titleRu: String, val shortRu: String) {
    WINTER("Зима", "зима"),
    SPRING("Весна", "весна"),
    SUMMER("Лето", "лето"),
    AUTUMN("Осень", "осень");

    companion object {
        fun of(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): FuelSeason =
            when (Instant.ofEpochMilli(epochMs).atZone(zone).monthValue) {
                12, 1, 2 -> WINTER
                3, 4, 5 -> SPRING
                6, 7, 8 -> SUMMER
                else -> AUTUMN
            }
    }
}

/** One archived fuel consumption period («от — до»), stored per vehicle profile. */
data class FuelHistoryEntry(
    val id: Long,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val distanceKm: Double,
    val fuelLiters: Double,
    val reason: FuelResetReason
) {
    val avgLPer100Km: Double
        get() = if (distanceKm > 0.0) fuelLiters / distanceKm * 100.0 else 0.0

    /** Season of the period's midpoint (handles periods spanning month boundaries cleanly). */
    fun season(zone: ZoneId = ZoneId.systemDefault()): FuelSeason {
        val mid = startedAtMs + (endedAtMs - startedAtMs) / 2L
        return FuelSeason.of(mid, zone)
    }
}

/** Weighted seasonal average across archived periods (total liters / total km * 100). */
data class SeasonSummary(
    val season: FuelSeason,
    val avgLPer100Km: Double,
    val totalKm: Double,
    val totalLiters: Double,
    val periodCount: Int
)

/** Live + persisted snapshot for the hero Average Fuel card (works even while disconnected). */
data class FuelTripSnapshot(
    val liters: Double = 0.0,
    val km: Double = 0.0,
    val startedAtMs: Long = System.currentTimeMillis(),
    val mode: FuelResetMode = FuelResetMode.MANUAL,
    val lastArchivedAvg: Double? = null,
    val instantText: String? = null,
    val tankLiters: Double? = null,
    val liveNote: String? = null
) {
    val avgLPer100Km: Double?
        get() = if (km >= FuelTrip.MIN_KM) liters / km * 100.0 else null
}

/** Serialization, seasonal aggregation and Russian date formatting for [FuelHistoryEntry]. */
object FuelHistory {
    const val MAX_ENTRIES = 200

    private val MONTHS_RU = arrayOf(
        "янв", "фев", "мар", "апр", "май", "июн",
        "июл", "авг", "сен", "окт", "ноя", "дек"
    )

    /** One entry per line: `id;startedAtMs;endedAtMs;distanceKm;fuelLiters;reason`. */
    fun serialize(entries: List<FuelHistoryEntry>): String =
        entries.take(MAX_ENTRIES).joinToString("\n") { e ->
            "${e.id};${e.startedAtMs};${e.endedAtMs};${e.distanceKm};${e.fuelLiters};${e.reason.name}"
        }

    fun parse(raw: String?): List<FuelHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val p = line.split(';')
                if (p.size != 6) return@mapNotNull null
                val id = p[0].toLongOrNull() ?: return@mapNotNull null
                val start = p[1].toLongOrNull() ?: return@mapNotNull null
                val end = p[2].toLongOrNull() ?: return@mapNotNull null
                val km = p[3].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
                val liters = p[4].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return@mapNotNull null
                val reason = FuelResetReason.of(p[5])
                FuelHistoryEntry(id, start, end, km, liters, reason)
            }
            .sortedByDescending { it.endedAtMs }
            .toList()
    }

    /** Adds [entry] at the top (newest first), keeping at most [MAX_ENTRIES]. */
    fun prepend(list: List<FuelHistoryEntry>, entry: FuelHistoryEntry): List<FuelHistoryEntry> {
        val uniqueId = if (list.any { it.id == entry.id }) (list.maxOfOrNull { it.id } ?: entry.id) + 1L else entry.id
        return (listOf(entry.copy(id = uniqueId)) + list).take(MAX_ENTRIES)
    }

    /** Distance-weighted average per season, ordered Winter → Spring → Summer → Autumn. */
    fun summarizeBySeason(
        entries: List<FuelHistoryEntry>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<SeasonSummary> {
        val bySeason = entries.groupBy { it.season(zone) }
        return FuelSeason.entries.mapNotNull { season ->
            val group = bySeason[season].orEmpty()
            val km = group.sumOf { it.distanceKm }
            if (group.isEmpty() || km <= 0.0) return@mapNotNull null
            val liters = group.sumOf { it.fuelLiters }
            SeasonSummary(
                season = season,
                avgLPer100Km = liters / km * 100.0,
                totalKm = km,
                totalLiters = liters,
                periodCount = group.size
            )
        }
    }

    /** «Зимой расход выше на 2.1 л/100 км (+28%)» when both Winter and Summer have data. */
    fun winterVsSummerRu(summaries: List<SeasonSummary>): String? {
        val w = summaries.firstOrNull { it.season == FuelSeason.WINTER } ?: return null
        val s = summaries.firstOrNull { it.season == FuelSeason.SUMMER } ?: return null
        if (s.avgLPer100Km <= 0.0) return null
        val diff = w.avgLPer100Km - s.avgLPer100Km
        val pct = kotlin.math.round(kotlin.math.abs(diff) / s.avgLPer100Km * 100.0).toInt()
        return when {
            kotlin.math.abs(diff) < 0.05 -> "Зимой и летом расход почти одинаковый"
            diff > 0 -> String.format(Locale.US, "Зимой расход выше на %.1f л/100 км (+%d%%)", diff, pct)
            else -> String.format(Locale.US, "Летом расход выше на %.1f л/100 км (+%d%%)", -diff, pct)
        }
    }

    /** «15 ноя — 18 дек» (same year as [nowMs]), or «01 дек 2025 — 28 фев 2026» across years. */
    fun formatRangeRu(
        startedAtMs: Long,
        endedAtMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val s = Instant.ofEpochMilli(startedAtMs).atZone(zone)
        val e = Instant.ofEpochMilli(endedAtMs).atZone(zone)
        val curYear = Instant.ofEpochMilli(nowMs).atZone(zone).year
        val showStartYear = s.year != e.year || s.year != curYear
        val showEndYear = s.year != e.year && e.year != curYear
        fun fmt(z: java.time.ZonedDateTime, withYear: Boolean): String {
            val d = String.format(Locale.US, "%02d %s", z.dayOfMonth, MONTHS_RU[z.monthValue - 1])
            return if (withYear) "$d ${z.year}" else d
        }
        return "${fmt(s, showStartYear)} — ${fmt(e, showEndYear)}"
    }

    /** «15 ноя 08:12» (adds year if not current year). */
    fun formatStartRu(
        startedAtMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val s = Instant.ofEpochMilli(startedAtMs).atZone(zone)
        val curYear = Instant.ofEpochMilli(nowMs).atZone(zone).year
        val yearPart = if (s.year != curYear) " ${s.year}" else ""
        return String.format(
            Locale.US,
            "%02d %s%s, %02d:%02d",
            s.dayOfMonth,
            MONTHS_RU[s.monthValue - 1],
            yearPart,
            s.hour,
            s.minute
        )
    }
}
