package com.chuikoff.obd

import com.chuikoff.obd.elm327.Elm327Client
import com.chuikoff.obd.sensors.EngineExtras
import com.chuikoff.obd.sensors.FuelHistory
import com.chuikoff.obd.sensors.FuelHistoryEntry
import com.chuikoff.obd.sensors.FuelResetMode
import com.chuikoff.obd.sensors.FuelResetReason
import com.chuikoff.obd.sensors.FuelSeason
import com.chuikoff.obd.sensors.FuelTrip
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Tests for v1.16.0: average fuel reliability fixes + Fuel History archiving & seasons. */
class FuelHistoryAndFixTest {

    private val msk = ZoneId.of("Europe/Moscow")
    private fun ts(year: Int, month: Int, day: Int, h: Int = 12, m: Int = 0) =
        ZonedDateTime.of(year, month, day, h, m, 0, 0, msk).toInstant().toEpochMilli()

    private fun elm(replies: Map<String, String>) = Elm327Client(ScriptedElm { c ->
        when {
            c == "ATZ" -> "\r\rELM327 v1.5\r\r>"
            c.startsWith("AT") -> "OK\r\r>"
            else -> replies[c] ?: "NO DATA\r\r>"
        }
    })

    private fun drive(t: FuelTrip, start: Long, seconds: Int, lph: Double = 6.0, kmh: Int = 60): Long {
        var now = start
        t.add(now, lph, kmh)
        repeat(seconds) { now += 1000; t.add(now, lph, kmh) }
        return now
    }

    // ---- 1. Average fuel reliability fixes ----

    @Test fun fuelCardNeverAutoHidesOnRepeatedNoDataAndKeepsPersistedAverage() = runBlocking {
        val x = EngineExtras()
        x.reset(setOf(0x0C, 0x0D, 0x10))
        x.trip.restore(liters = 12.6, km = 150.0, startedAtMs = ts(2026, 11, 15, 8, 0))
        val c = elm(emptyMap()) // every request returns NO DATA
        val fuel = x.sensors().first { it.id == EngineExtras.ID_FUEL }
        repeat(EngineExtras.MAX_NO_DATA + 5) {
            val r = fuel.read(c)
            assertEquals("8.4 л/100км", r.displayText)
            assertNotNull(r.value)
            assertEquals(8.4, r.value!!, 1e-6)
            assertTrue(r.statusLine!!.contains("нет данных сейчас"))
        }
        // Still present in sensors() — never hidden by MAX_NO_DATA
        assertTrue(EngineExtras.ID_FUEL in x.sensors().map { it.id })
    }

    @Test fun tripSnapshotShowsPersistedAverageWhileDisconnected() {
        val x = EngineExtras()
        x.trip.restore(liters = 26.2, km = 312.0, startedAtMs = ts(2026, 11, 15, 8, 12))
        val snap = x.tripSnapshot(connected = false)
        assertEquals(312.0, snap.km, 1e-9)
        assertEquals(26.2, snap.liters, 1e-9)
        assertEquals(26.2 / 312.0 * 100.0, snap.avgLPer100Km!!, 1e-6)
        assertEquals("нет связи", snap.liveNote)
        assertNull(snap.instantText)
    }

    @Test fun fuelPollsWithoutSupportedPidsUsingMafOnOutlanderAndMapOnCreta() = runBlocking {
        // Outlander: supported == null, preferMap = false -> polls 0110 (MAF)
        val out = EngineExtras().apply { preferMap = false; reset(null) }
        assertTrue(EngineExtras.ID_FUEL in out.sensors().map { it.id })
        val cOut = elm(mapOf("0110" to "411003E8\r\r>", "010D" to "410D3C\r\r>"))
        val rOut = out.sensors().first { it.id == EngineExtras.ID_FUEL }.read(cOut)
        assertTrue(rOut.note!!.contains("MAF 0110"))
        assertTrue(rOut.statusLine!!.contains("сейчас 5.5 л/100км"))

        // Creta: supported == null, preferMap = true -> polls MAP/IAT/RPM
        val creta = EngineExtras().apply { preferMap = true; displacementL = 1.591; reset(null) }
        assertTrue(EngineExtras.ID_FUEL in creta.sensors().map { it.id })
        val cCreta = elm(mapOf("010B" to "410B1E\r\r>", "010F" to "410F43\r\r>", "010C" to "410C0C80\r\r>", "010D" to "410D00\r\r>"))
        val rCreta = creta.sensors().first { it.id == EngineExtras.ID_FUEL }.read(cCreta)
        assertTrue(rCreta.note!!.contains("MAP"))
        assertTrue(rCreta.statusLine!!.contains("л/ч"))
    }

    @Test fun underOneKmShowsProgressAndLastArchivedAverage() = runBlocking {
        val x = EngineExtras()
        x.lastArchivedAvg = 8.7
        x.reset(setOf(0x0C, 0x0D, 0x10))
        x.trip.restore(liters = 0.04, km = 0.4, startedAtMs = ts(2026, 11, 20, 9, 0))
        val c = elm(mapOf("0110" to "411003E8\r\r>", "010D" to "410D3C\r\r>"))
        val r = x.sensors().first { it.id == EngineExtras.ID_FUEL }.read(c)
        assertEquals("копится…", r.displayText)
        assertTrue(r.statusLine!!.contains("пройдено 0.4 км"))
        assertTrue(r.statusLine!!.contains("прошлый 8.7"))
        assertEquals(8.7, x.tripSnapshot(connected = true).lastArchivedAvg!!, 1e-9)
    }

    // ---- 2. Fuel History archiving, serialization, seasons ----

    @Test fun archivesOnManualDailyAndConnectResetsAndSkipsTinyPeriods() {
        val archived = mutableListOf<FuelHistoryEntry>()
        val t = FuelTrip(clock = { ts(2026, 11, 1, 8, 0) }).apply {
            zone = msk
            onArchived = { archived += it }
        }

        // Tiny period (< 1 km): must NOT archive
        drive(t, ts(2026, 11, 1, 8, 0), 30, lph = 6.0, kmh = 60) // 0.5 km
        assertNull(t.reset(ts(2026, 11, 1, 8, 5), FuelResetReason.MANUAL))
        assertTrue(archived.isEmpty())

        // Manual reset (>= 1 km): archives with MANUAL
        drive(t, ts(2026, 11, 1, 9, 0), 120, lph = 6.0, kmh = 60) // 2.0 km, 0.2 L -> 10.0 L/100
        val e1 = t.reset(ts(2026, 11, 2, 10, 0), FuelResetReason.MANUAL)
        assertNotNull(e1)
        assertEquals(FuelResetReason.MANUAL, e1!!.reason)
        assertEquals(10.0, e1.avgLPer100Km, 1e-6)
        assertEquals(ts(2026, 11, 1, 8, 5), e1.startedAtMs)
        assertEquals(ts(2026, 11, 2, 10, 0), e1.endedAtMs)

        // Daily reset via midnight rollover in add()
        t.mode = FuelResetMode.DAILY
        drive(t, ts(2026, 11, 2, 23, 50), 120, lph = 4.8, kmh = 60) // 2.0 km, 8.0 L/100
        t.add(ts(2026, 11, 3, 0, 1), 4.8, 60)
        assertEquals(2, archived.size)
        assertEquals(FuelResetReason.DAILY, archived[1].reason)
        assertEquals(8.0, archived[1].avgLPer100Km, 1e-6)

        // Per-connect reset via onConnect()
        t.mode = FuelResetMode.EACH_CONNECT
        drive(t, ts(2026, 11, 3, 8, 0), 120, lph = 5.4, kmh = 60) // 2.0 km, 9.0 L/100
        assertTrue(t.onConnect(ts(2026, 11, 3, 12, 0)))
        assertEquals(3, archived.size)
        assertEquals(FuelResetReason.CONNECT, archived[2].reason)
        assertEquals(9.0, archived[2].avgLPer100Km, 1e-6)

        // clearWithoutArchive must NOT emit an archive entry
        drive(t, ts(2026, 11, 3, 13, 0), 120, lph = 6.0, kmh = 60)
        t.clearWithoutArchive(ts(2026, 11, 3, 14, 0))
        assertEquals(3, archived.size)
        assertEquals(0.0, t.km, 0.0)
    }

    @Test fun historySerializationPrependDeleteAndCap() {
        val e1 = FuelHistoryEntry(100, ts(2026, 1, 1), ts(2026, 1, 31), 500.0, 49.0, FuelResetReason.MANUAL)
        val e2 = FuelHistoryEntry(200, ts(2026, 7, 1), ts(2026, 7, 31), 1000.0, 75.0, FuelResetReason.DAILY)
        var list = FuelHistory.prepend(emptyList(), e1)
        list = FuelHistory.prepend(list, e2)
        // Duplicate ID gets bumped uniquely
        list = FuelHistory.prepend(list, e2.copy(endedAtMs = ts(2026, 8, 1)))
        assertEquals(3, list.map { it.id }.distinct().size)

        val raw = FuelHistory.serialize(list) + "\ngarbage;line\n1;2;3;0;5;MANUAL\n"
        val parsed = FuelHistory.parse(raw)
        assertEquals(3, parsed.size)
        assertEquals(e2.distanceKm, parsed.first().distanceKm, 1e-9)

        // Delete single entry
        val afterDelete = parsed.filterNot { it.id == e1.id }
        assertEquals(2, afterDelete.size)
    }

    @Test fun seasonalAggregationAndWinterVsSummerComparison() {
        val winter1 = FuelHistoryEntry(1, ts(2025, 12, 1), ts(2025, 12, 31), 1000.0, 100.0, FuelResetReason.MANUAL) // 10.0
        val winter2 = FuelHistoryEntry(2, ts(2026, 1, 1), ts(2026, 1, 31), 1000.0, 92.0, FuelResetReason.MANUAL)    // 9.2 -> weighted 9.6
        val summer = FuelHistoryEntry(3, ts(2026, 6, 1), ts(2026, 8, 31), 2000.0, 150.0, FuelResetReason.MANUAL)    // 7.5
        val summaries = FuelHistory.summarizeBySeason(listOf(winter1, winter2, summer), msk)
        assertEquals(listOf(FuelSeason.WINTER, FuelSeason.SUMMER), summaries.map { it.season })
        assertEquals(9.6, summaries[0].avgLPer100Km, 1e-6)
        assertEquals(2, summaries[0].periodCount)
        assertEquals(7.5, summaries[1].avgLPer100Km, 1e-6)

        val cmp = FuelHistory.winterVsSummerRu(summaries)!!
        assertTrue(cmp.contains("2.1"))
        assertTrue(cmp.contains("+28%"))
    }

    @Test fun russianDateRangeFormatting() {
        val sameYear = FuelHistory.formatRangeRu(
            ts(2026, 11, 15), ts(2026, 12, 18), zone = msk, nowMs = ts(2026, 12, 20)
        )
        assertEquals("15 ноя — 18 дек", sameYear)

        val crossYear = FuelHistory.formatRangeRu(
            ts(2025, 12, 1), ts(2026, 2, 28), zone = msk, nowMs = ts(2026, 11, 20)
        )
        assertEquals("01 дек 2025 — 28 фев", crossYear)
    }
}
