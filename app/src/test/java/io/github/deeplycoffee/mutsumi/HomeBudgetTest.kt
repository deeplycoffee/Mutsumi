package io.github.deeplycoffee.mutsumi

import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class HomeBudgetTest {
    private val day = LocalDate.parse("2026-12-12")
    private val calendar = BillingCalendar(10)
    private fun sample(plans: List<Plan>, spend: List<Spend>) =
        Snapshot(emptyList(), plans, emptyList(), calendar, spend)

    @Test fun sevenDaysCrossPaydayEvenWithoutPlans() {
        val amounts = listOf(18L,0L,12L,-6L,48L,30L,22L)
        val data = sample(emptyList(), amounts.mapIndexedNotNull { i, amount ->
            if (amount == 0L) null else Spend(day.minusDays(6L-i),"food",amount)
        } + Spend(day,"game",48))
        assertEquals(amounts,data.lastWeek("food",day).map { it.minor })
        val span = calendar.periodOf(day)
        assertEquals(48L,data.otherSpend(span,listOf("food")))
        assertEquals(0L,data.otherSpend(span,listOf("game","food")))
        assertNull(data.todayFigures(day,MonthlyTotals(148,0,null),data.guide(day,emptyList())).available)
    }

    @Test fun otherShareUsesThePeriodAndExcludesRefundOnlyGroups() {
        val span = calendar.periodOf(day)
        val data = sample(emptyList(), listOf(
            Spend(day,"food",300), Spend(day,"game",100), Spend(day,"ride",-50),
            Spend(span.start.minusDays(1),"other",1000)
        ))
        assertEquals(25,data.otherShare(span,listOf("food","ride")))
        assertEquals(0,data.otherShare(span,listOf("food","game")))
        assertEquals(0,sample(emptyList(),emptyList()).otherShare(span,emptyList()))
    }

    @Test fun averagesUseClosedPeriodsAndSkipMissingBudgets() {
        val plans = (9..11).map { Plan("food",Cycle.MONTH,day.withMonth(it).withDayOfMonth(1).toString(),100) }
        val data = sample(plans,listOf(40L,110L,60L).mapIndexed { i, used -> Spend(day.withMonth(i+9),"food",used) })
        assertEquals(HistoryMean(30,3),data.meanBalance("food",Window.MONTH,day))
        assertEquals(HistoryMean(15,2),data.copy(plans = plans.drop(1)).meanBalance("food",Window.MONTH,day))
        assertNull(data.meanBalance("food",Window.WEEK,day))
    }

    @Test fun dailyAmountUsesChosenCapAndReservesBeforeDividing() {
        val data = sample(listOf(Plan("food",Cycle.MONTH,"2026-12-01",100000),
            Plan("rent",Cycle.MONTH,"2026-12-01",30000),Plan("game",Cycle.WEEK,"2026-12-07",10000)),
            listOf(Spend(day,"food",1000),Spend(day.minusDays(1),"game",49000)))
        val combined = requireNotNull(data.budgets(day).combined(50000))
        assertEquals(80000L,combined.remaining)
        val guide = data.guide(day,emptyList()).copy(reserved = 23000)
        assertEquals(TodayFigures(1000,1000,true),data.todayFigures(day,combined,guide))
        assertEquals(500L,data.todayFigures(day,combined,guide.copy(daily = 500)).available)
        assertEquals(0L,data.todayFigures(day,combined,guide.copy(daily = 500,reserved = 81000)).available)
        assertEquals(150000L,MonthlyTotals(50000,300000,200000).remaining)
    }
}
