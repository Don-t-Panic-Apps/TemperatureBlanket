package io.github.giuliorossetti.temperatureblanket.core

import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus.CONSOLIDATED
import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus.INCOMPLETE
import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus.NONE
import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus.PROVISIONAL
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    private val rome = ZoneId.of("Europe/Rome")
    private val now = Instant.parse("2026-06-20T10:00:00Z")
    private val today = LocalDate.of(2026, 6, 20)

    private fun days(from: LocalDate, to: LocalDate, status: AcquisitionStatus = NONE) =
        DateRange(from, to).dates().map { DayProgress(it, status) }.toList()

    @Test
    fun `non chiede mai oggi ne i giorni futuri`() {
        assertTrue(UpdatePolicy.plan(days(today, today.plusDays(30)), rome, now, force = true).isEmpty)
    }

    @Test
    fun `ieri viene dalla Forecast API appena trascorso`() {
        val yesterday = today.minusDays(1)
        val justAfterMidnight = LocalDays.startOf(today, rome)
        val plan = UpdatePolicy.plan(days(yesterday, today), rome, justAfterMidnight)
        assertEquals(DateRange(yesterday, yesterday), plan.forecast)
        assertTrue(plan.archive.isEmpty())
        assertTrue(UpdatePolicy.plan(days(yesterday, today), rome, justAfterMidnight.minusSeconds(1)).isEmpty)
    }

    @Test
    fun `lo storico va alla rianalisi in lotti e i giorni recenti alla Forecast API`() {
        val plan = UpdatePolicy.plan(days(today.minusDays(800), today.plusDays(10)), rome, now)
        assertEquals(3, plan.archive.size)
        assertEquals(today.minusDays(800), plan.archive.first().start)
        assertEquals(today.minusDays(6), plan.archive.last().end)
        assertEquals(DateRange(today.minusDays(5), today.minusDays(1)), plan.forecast)
    }

    @Test
    fun `i giorni saltati vengono recuperati tutti`() {
        val plan = UpdatePolicy.plan(
            days(today.minusDays(20), today.minusDays(11), CONSOLIDATED) + days(today.minusDays(10), today.minusDays(1)),
            rome, now,
        )
        assertEquals(listOf(DateRange(today.minusDays(10), today.minusDays(6))), plan.archive)
        assertEquals(DateRange(today.minusDays(5), today.minusDays(1)), plan.forecast)
    }

    @Test
    fun `un giorno provvisorio attende il consolidamento senza nuove richieste`() {
        val day = DayProgress(today.minusDays(3), PROVISIONAL)
        assertTrue(UpdatePolicy.plan(listOf(day), rome, now).isEmpty)
        val later = now.plus(Duration.ofDays(3))
        val plan = UpdatePolicy.plan(listOf(day), rome, later)
        assertEquals(listOf(DateRange(day.date, day.date)), plan.archive)
        assertNull(plan.forecast)
    }

    @Test
    fun `i tentativi di consolidamento sono distanziati salvo richiesta manuale`() {
        val day = DayProgress(today.minusDays(7), PROVISIONAL, 1, now.minus(Duration.ofHours(6)))
        assertTrue(UpdatePolicy.plan(listOf(day), rome, now).isEmpty)
        assertEquals(1, UpdatePolicy.plan(listOf(day), rome, now, force = true).archive.size)
        assertEquals(1, UpdatePolicy.plan(listOf(day), rome, now.plus(Duration.ofHours(15))).archive.size)
    }

    @Test
    fun `si rinuncia solo dopo eta e tentativi sufficienti`() {
        val old = today.minusDays(40)
        assertFalse(UpdatePolicy.isFinal(DayProgress(old, INCOMPLETE, 4), rome, now))
        assertTrue(UpdatePolicy.isFinal(DayProgress(old, INCOMPLETE, 5), rome, now))
        assertFalse(UpdatePolicy.isFinal(DayProgress(today.minusDays(10), INCOMPLETE, 9), rome, now))
        val given = listOf(DayProgress(old, INCOMPLETE, 5))
        assertTrue(UpdatePolicy.plan(given, rome, now).isEmpty)
        assertFalse(UpdatePolicy.plan(given, rome, now, force = true).isEmpty)
    }

    @Test
    fun `il monitoraggio finisce quando tutto l'intervallo e definitivo`() {
        val period = DateRange(today.minusDays(10), today.minusDays(7))
        val done = days(period.start, period.end, CONSOLIDATED).associateBy { it.date }
        assertTrue(UpdatePolicy.isFinished(period, done, rome, now))
        assertFalse(UpdatePolicy.isFinished(period, done - period.end, rome, now))
        assertFalse(UpdatePolicy.isFinished(period, done + (period.end to DayProgress(period.end, PROVISIONAL)), rome, now))
        assertFalse(UpdatePolicy.isFinished(period.copy(end = today), done, rome, now))
    }

    @Test
    fun `il limite di chiamate rallenta gli scarichi lunghi`() {
        val budget = CallBudget(maxPerMinute = 60.0)
        val weight = CallBudget.weightOf(366)
        assertEquals(27.0, weight, 0.0)
        assertEquals(0L, budget.tryAcquire(weight, 0))
        assertEquals(0L, budget.tryAcquire(weight, 1_000))
        assertEquals(58_000L, budget.tryAcquire(weight, 2_000))
        assertEquals(0L, budget.tryAcquire(weight, 60_000))
    }
}
