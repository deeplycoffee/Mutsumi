package io.github.deeplycoffee.mutsumi

import androidx.room.withTransaction
import io.github.deeplycoffee.mutsumi.ui.print
import io.github.deeplycoffee.mutsumi.ui.render
import io.github.deeplycoffee.mutsumi.capture.Payment
import io.github.deeplycoffee.mutsumi.capture.Source
import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.YearMonth
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MonthlyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dec = YearMonth.of(2026, 12)

    private fun fixture(test: suspend (BookDatabase) -> Unit) = runBlocking {
        val name = "month-" + UUID.randomUUID()
        val db = BookDatabase.open(context, name)
        try {
            test(db)
        } finally {
            db.close()
            context.deleteDatabase(name)
            DatabaseKey(context, name).file.delete()
        }
    }

    private fun writer(db: BookDatabase, date: String) = LedgerWriter(db) {
        ZonedDateTime.parse("${date}T12:00:00+08:00[Asia/Hong_Kong]")
    }

    @Test fun homeDailySpendingIncludesPreviousPeriodWithoutPlans() = fixture { db ->
        val calendar = BillingCalendar(10)
        val day = LocalDate.parse("2026-12-12")
        val writer = writer(db,day.toString())
        for (offset in 0..6) {
            val date = day.minusDays(offset.toLong())
            writer.save(Request("meal-$offset",Kind.EXPENSE,Money.parse("12"),category = "food",date = date))
        }
        val summary = db.insights(calendar.periodOf(day), summaryOnly = true, calendar = calendar).first()
        assertTrue(summary.rows.isEmpty())
        assertEquals(8400L,summary.spend.usage(Span(day.minusDays(6),day),"food"))
        assertEquals(3600L,summary.spend.usage(calendar.periodOf(day),"food"))
    }

    @Test fun albumMatchesEachPeriodAndRedactsBeforeRendering() = fixture { db ->
        val writer = writer(db,"2026-12-31")
        val calendar = BillingCalendar(15)
        writer.save(Request("before",Kind.EXPENSE,Money.parse("90"),date = LocalDate.parse("2026-01-14")))
        writer.save(Request("meal",Kind.EXPENSE,Money.parse("28"),date = dec.atDay(14)))
        writer.save(Request("refund",Kind.REFUND,Money.parse("8"),originalId = "meal",date = dec.atDay(15)))
        writer.save(Request("salary",Kind.INCOME,Money.parse("1234"),date = LocalDate.parse("2027-01-14")))
        writer.save(Request("void",Kind.EXPENSE,Money.parse("4"),date = dec.atDay(22)))
        assertTrue(writer.void(listOf("void")))
        val book = db.album(2026,BookScope(),calendar).first()
        assertEquals(3L,book.count)
        assertEquals(2000L,book.expense)
        assertEquals(123400L,book.income)
        assertEquals(0L,book.months.first().count)
        assertEquals(-800L,book.months.last().totals.expense)
        book.months.forEach {
            assertEquals(db.overview(it.month,calendar = calendar).first().totals,it.totals)
        }
        val masked = book.print(0,-1,android.graphics.Color.BLACK,"CNY","2026",true)
        assertEquals("••••",masked.income)
        assertEquals("—",masked.amounts.first())
        assertEquals("••••",masked.amounts.last())
        assertEquals(900,masked.render(context.resources).width)
        assertEquals("••••",book.print(12,null,0,"CNY","2026",true).surplus)
        assertEquals(0L,db.album(2026,BookScope(currency = "HKD"),calendar).first().count)
    }

    private val rent = Recurring("rent","personal","CNY","公寓",20000,"bank","daily",false,
        BillMode.REMIND,20,"2026-12-20")

    @Test fun cycleCatchesUpWithoutDriftingOrReplaying() = fixture { db ->
        val item = rent.copy(mode = BillMode.AUTO,anchor = 31,due = "2024-01-31")
        db.addBill(item,item.date)
        repeat(2) { db.runBills(LocalDate.parse("2024-03-31")) }
        assertEquals("2024-04-30",db.recurring().find(item.id)!!.due)
        for (date in listOf("2024-01-31","2024-02-29","2024-03-31"))
            assertEquals(date,db.entries().find("cycle-rent-$date")!!.bookDate)
        assertEquals(-60000L,db.entries().balance("bank","CNY"))
        assertTrue(runCatching { db.processBill(item,BillAction.POST,item.date) }.isFailure)
        assertEquals("2027-01-19",rent.copy(anchor = 0).next().due)
    }

    @Test fun reserveThenPostOrSkipOnce() = fixture { db ->
        db.months().put(Budget("personal","CNY",dec.toString(),126800))
        db.addBill(rent,rent.date)
        db.addBill(rent.copy(id = "pay",income = true,category = "salary"),rent.date)
        db.runBills(rent.date)
        suspend fun guide(): DailyGuide {
            val data = db.insights(Span.month(rent.date),summaryOnly = true).first()
            return data.guide(rent.date,data.bills)
        }
        assertEquals(8900L,guide().average)
        assertEquals(0L,db.entries().balance("bank","CNY"))
        db.processBill(rent,BillAction.POST,rent.date)
        assertEquals(8900L,guide().average)
        assertEquals(0L,guide().reserved)
        db.processBill(rent.next(),BillAction.SKIP,rent.next().date)
        assertEquals(-20000L,db.entries().balance("bank","CNY"))
        db.months().put(Budget("personal","CNY",dec.toString(),10000))
        assertEquals(0L,guide().average)
        assertNotNull(guide().warning)
        db.processBill(rent.next().next(),BillAction.STOP,rent.next().next().date)
        assertNull(db.recurring().find(rent.id))
    }

    @Test fun onlyExactDebitConsumesSchedule() = fixture { db ->
        val item = rent.copy(mode = BillMode.MATCH)
        db.addBill(item,item.date)
        val time = ZonedDateTime.parse("2026-12-20T12:00:00+08:00[Asia/Hong_Kong]").toInstant().toEpochMilli()
        val payment = Payment("scheduled",Source.Sms,time,"Asia/Hong_Kong",20000,null)
        assertNotNull(db.receive(payment,time))
        assertEquals(item,db.recurring().find(item.id))
        repeat(2) { assertNull(db.receive(payment.copy(merchant = "公寓"),time)) }
        assertEquals(item.next(),db.recurring().find(item.id))
        assertEquals("已确认",db.inbox().find(payment.id)!!.state)
        assertEquals(-20000L,db.entries().balance("bank","CNY"))
    }

    @Test fun ambiguousMerchantAndSameDayDuplicatesRequireReview() = fixture { db ->
        val bill = rent.copy(mode = BillMode.MATCH)
        db.addBill(bill,bill.date)
        db.addBill(bill.copy(id = "second"),bill.date)
        val time = ZonedDateTime.parse("2026-12-20T12:00:00+08:00[Asia/Hong_Kong]").toInstant().toEpochMilli()
        val row = db.receive(Payment("two",Source.Sms,time,"Asia/Hong_Kong",20000,"公寓"),time)
        assertEquals("待确认",row?.state)
        assertEquals(0L,db.entries().balance("bank","CNY"))
        db.processBill(bill,BillAction.POST,bill.date)
        assertTrue(runCatching { db.processBill(bill.copy(id = "second"),BillAction.POST,bill.date) }.isFailure)
        assertEquals(-20000L,db.entries().balance("bank","CNY"))
    }

    @Test fun delayedReminderCannotQuickPostOverAutomaticBill() = fixture { db ->
        val item = rent.copy(mode = BillMode.AUTO)
        db.addBill(item,item.date)
        db.runBills(item.date)
        val time = item.date.atTime(21,0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val row = requireNotNull(db.receive(Payment("delayed",Source.Sms,time,java.time.ZoneId.systemDefault().id,20000,null),time))
        val id = db.inbox().matchIds(row.id,20000).single()
        assertNull(db.quickPost(row,"daily"))
        assertTrue(db.merge(row,id))
        assertEquals(-20000L,db.entries().balance("bank","CNY"))
    }

    @Test fun actualReceiptsArePairedAndOnlyFeeIsSpent() = fixture { db ->
        val source = LedgerWriter(db,BookScope())
        val target = LedgerWriter(db,BookScope(currency = "HKD"))
        val request = Request("exchange",Kind.TRANSFER,Money.parse("100"),destination = "bank",
            date = dec.atDay(10), fee = 200, received = Money.parse("108","HKD"))
        assertTrue(source.save(request))
        assertFalse(source.save(request))
        assertTrue(runCatching { source.save(request.copy(received = Money.parse("109","HKD"))) }.isFailure)
        val other = db.overview(dec,currency = "HKD").first()
        assertEquals(0L,other.totals.income)
        assertEquals(0L,other.totals.expense)
        val credit = other.latest.single()
        assertEquals(request.id,credit.peerId)
        assertTrue(credit.incoming)
        assertEquals(200L,db.overview(dec).first().totals.expense)
        assertEquals(-10200L,db.entries().balance("cash","CNY"))
        assertEquals(10800L,db.entries().balance("bank","HKD"))
        val filter = HistoryFilter(month = dec.toString(), account = "bank")
        assertTrue(db.history().days(filter).isEmpty())
        assertTrue(db.history().page(filter).isEmpty())
        val hk = filter.copy(scope = BookScope(currency = "HKD"))
        assertEquals(credit, db.history().page(hk).single())
        assertTrue(db.history().days(hk.copy(account = "cash")).isEmpty())
        assertTrue(target.void(listOf(credit.id)))
        assertEquals(0L,db.entries().balance("cash","CNY"))
        assertEquals(0L,db.entries().balance("bank","HKD"))
        assertTrue(source.restore(listOf(request.id)))
        assertEquals(10800L,db.entries().balance("bank","HKD"))
        source.save(Request("fx-conflict",Kind.INCOME,Money.parse("1")))
        assertTrue(runCatching { source.save(request.copy(id = "conflict")) }.isFailure)
        assertNull(db.entries().find("conflict"))
    }

    @Test fun cardPaymentDoesNotChangeNetPosition() = fixture { db ->
        val writer = LedgerWriter(db)
        writer.save(Request("pay",Kind.INCOME,Money.parse("1000"),date = dec.minusMonths(8).atDay(1)))
        writer.save(Request("dinner",Kind.EXPENSE,Money.parse("80"),"credit",date = dec.atDay(24)))
        writer.save(Request("repay",Kind.REPAYMENT,Money.parse("30"),"cash","credit",date = dec.atDay(25)))
        val calendar = BillingCalendar(25)
        val first = dec.minusMonths(5)
        val data = db.choices().changes("personal","CNY",calendar.start(first).toString(),"2026-12-31")
            .first().position(first,calendar,defaults)
        assertEquals(97000L,data.assets)
        assertEquals(5000L,data.owed)
        assertEquals(92000L,data.net)
        assertEquals(92000L,data.trend[dec.minusMonths(1)])
        assertEquals(100000L,data.trend[first])
    }

    @Test fun separateBooksAndCurrenciesNeverShareTotalsOrActions() = fixture { db ->
        db.books().insert(Book("trip","旅行"))
        val scopes = listOf(BookScope(), BookScope("trip","HKD"), BookScope("trip","CNY"))
        val amounts = listOf(2800L,4200L,600L)
        val day = dec.atDay(10)
        val month = Span.month(day)
        scopes.forEachIndexed { i, scope ->
            val writer = LedgerWriter(db,scope)
            val request = Request("b$i",Kind.EXPENSE,Money(amounts[i],scope.currency),category = "food",date = day)
            assertTrue(writer.save(request))
            assertFalse(writer.save(request))
            val cap = 10000L + i
            db.applyPlans(listOf(Plan("",Cycle.MONTH,"2026-12-01",cap),Plan("food",Cycle.MONTH,"2026-12-01",cap),
                Plan("",Cycle.REPEAT,"2026-12-07",cap),Plan("",Cycle.CALENDAR,"2026-12-10",0)),scope)
        }
        scopes.forEachIndexed { i, scope ->
            val amount = amounts[i]
            val overview = db.overview(dec,scope.book,scope.currency).first()
            assertEquals(amount,overview.totals.expense)
            assertEquals(10000L+i-amount,overview.totals.remaining)
            val filter = HistoryFilter(dec.toString(),scope = scope)
            assertEquals("b$i",db.history().page(filter).single().id)
            assertEquals(amount,db.history().days(filter).single().expense)
            assertEquals(-amount,db.choices().balances(scope.book,scope.currency).first().single().minor)
            val data = db.insights(month,month.shift(Period.MONTH,-1),scope = scope).first()
            assertEquals(amount,data.trend.last().expense)
            assertEquals(amount,data.breakdown(month).expense)
            assertEquals(3,data.budgets(day).size)
            assertTrue(data.budgets(day).all { it.left == 10000L+i-amount })
            assertFalse(data.plans.isWorkday(day))
        }
        assertEquals(mapOf("HKD" to 1, "CNY" to 1),
            db.books().counts("trip").first().associate { it.currency to it.count })
        val writer = LedgerWriter(db,scopes.last())
        assertFalse(writer.void(listOf("b0","b2")))
        assertFalse(writer.void(listOf("b1")))
        assertTrue(runCatching { writer.save(Request("refund",Kind.REFUND,Money.parse("1"),originalId = "b0")) }.isFailure)
        assertTrue(runCatching { writer.save(Request("wrong",Kind.EXPENSE,Money.parse("1","HKD"))) }.isFailure)
        assertTrue(writer.void(listOf("b2")))
        assertTrue(writer.restore(listOf("b2")))
        db.books().archive("trip",true)
        assertTrue(runCatching { writer.save(Request("archived",Kind.EXPENSE,Money.parse("1"))) }.isFailure)
        db.books().archive("trip",false)
        assertEquals(600L,db.overview(dec,"trip").first().totals.expense)
    }

    @Test fun paydayAcrossNewYearUsesOneKeyForReportsAndBudgets() = fixture { db ->
        val calendar = BillingCalendar(25)
        val span = calendar.span(dec)
        listOf("2026-12-24","2026-12-25","2027-01-24","2027-01-25").forEachIndexed { i, date ->
            writer(db,date).save(Request("p$i",Kind.EXPENSE,Money.parse("${i+1}"),category = "food"))
        }
        val key = calendar.anchor(Cycle.MONTH,span.end)
        assertEquals("2026-12-01",key)
        db.applyPlans(listOf(Plan("",Cycle.MONTH,key,10000),Plan("food",Cycle.MONTH,key,6000),
            Plan("",Cycle.WORKDAY,key,8000),Plan("",Cycle.WEEKEND,key,15000)))
        val snapshot = db.insights(span,calendar.span(dec.minusMonths(1)),calendar = calendar).first()
        assertEquals(500L,db.overview(dec,calendar = calendar).first().totals.expense)
        assertEquals(500L,snapshot.breakdown(span).expense)
        assertEquals(500L,snapshot.trend.last().expense)
        assertEquals(100L,snapshot.trend[4].expense)
        val limits = snapshot.budgets(span.end)
        assertEquals(5500L,limits.single { it.category == "food" }.left)
        assertEquals(14700L,snapshot.dailyLeft(span.end))
        assertEquals(7800L,snapshot.dailyLeft(span.start))
        assertEquals(2,snapshot.details(limits.first()).size)
        assertEquals(listOf("2027-01-24","2026-12-25"),
            db.history().page(HistoryFilter(dec.toString(),calendar = calendar)).map { it.bookDate })
        assertEquals(300L,db.overview(dec).first().totals.expense)
        assertEquals(10000L,db.insights(Span.month(dec.atDay(1))).first().budgets(dec.atDay(1))
            .single { it.cycle == Cycle.MONTH && it.category == "" }.cap)
    }

    @Test fun s1AndBudgetIsolation() = fixture { db ->
        val dao = db.months()
        val pay = Request("salary", Kind.INCOME, Money.parse("12400"))
        writer(db, "2026-12-10").save(pay)
        listOf("6", "42", "28", "36").forEachIndexed { i, value ->
            writer(db, "2026-12-${11 + i / 2}").save(Request("e$i", Kind.EXPENSE, Money.parse(value)))
        }
        dao.put(Budget("personal", "CNY", "2026-12", 600000))
        val report = db.overview(dec).first()
        val span = Span.month(dec.atDay(1))
        val snapshot = db.insights(span,span.shift(Period.MONTH,-1)).first()
        val chart = snapshot.breakdown(span)
        assertEquals(11200L,chart.expense)
        assertEquals(1240000L,chart.income)
        assertEquals(6400L,chart.days.getValue(dec.atDay(12)).amount)
        assertEquals(11200L,snapshot.trend.last().expense)
        assertEquals(11200L,chart.categories.single().amount)
        assertEquals(588800L,snapshot.budgets(dec.atDay(12)).single().left)
        assertEquals(11200L, report.totals.expense)
        assertEquals(1240000L, report.totals.income)
        assertEquals(1228800L, report.totals.surplus)
        assertEquals(588800L, report.totals.remaining)
        assertEquals(3, report.latest.size)
        assertEquals(4, db.overview(dec, role = "EXPENSE", count = 50).first().latest.size)
        assertEquals("salary", db.overview(dec, role = "INCOME").first().latest.single().id)
        assertEquals(6400L, report.latest.filter { it.bookDate == "2026-12-12" }.sumOf { it.minor })
        assertEquals(4800L, db.overview(dec, count = 50).first().latest
            .filter { it.bookDate == "2026-12-11" }.sumOf { it.minor })
        dao.put(Budget("personal", "CNY", "2026-12", 10000))
        val over = db.overview(dec).first().totals
        assertEquals(-1200L, over.remaining)
        assertEquals("112", over.usedPercent)
        assertEquals(1f, over.fraction)
        assertNull(db.overview(dec.plusMonths(1)).first().totals.limit)
        assertNull(db.overview(dec, book = "other").first().totals.limit)
        dao.remove("personal", "CNY", dec.toString())
        assertNull(db.overview(dec).first().totals.remaining)
    }

    @Test fun transferFeesRefundsAndRepayment() = fixture { db ->
        val w = writer(db, "2026-12-12")
        val transfer = Request("t", Kind.TRANSFER, Money.parse("500"), "cash", "bank", fee = 200)
        assertTrue(w.save(transfer))
        assertFalse(w.save(transfer))
        assertEquals(-50200L, db.entries().balance("cash", "CNY"))
        assertEquals(50000L, db.entries().balance("bank", "CNY"))
        val buy = Request("buy", Kind.EXPENSE, Money.parse("100"), "credit", category = "food", note = "午餐")
        w.save(buy)
        for (v in listOf("30", "20")) {
            w.save(Request(v, Kind.REFUND, Money.parse(v), "credit", originalId = buy.id))
        }
        assertTrue(runCatching {
            w.save(Request("bad", Kind.REFUND, Money.parse("51"), "credit", originalId = buy.id))
        }.isFailure)
        w.save(Request("pay", Kind.REPAYMENT, Money.parse("50"), "bank", "credit"))
        assertEquals(0L, db.entries().balance("credit", "CNY"))
        assertEquals(45000L, db.entries().balance("bank", "CNY"))
        assertEquals(5200L, db.overview(dec).first().totals.expense)
        assertEquals(buy, db.entries().find("buy")!!.request())
        assertTrue(runCatching { w.save(buy.copy(note = "changed")) }.isFailure)
    }

    @Test fun backdateAndArchiveKeepHistory() = fixture { db ->
        val card = Choice("custom", Group.ACCOUNT, "日常卡")
        db.choices().put(card)
        val w = writer(db, "2027-01-01")
        val request = Request("old", Kind.INCOME, Money.parse("300"), card.id,
            category = "salary", date = dec.atEndOfMonth())
        w.save(request)
        db.choices().put(card.copy(archived = true))
        assertFalse(w.save(request))
        assertTrue(runCatching { w.save(request.copy(id = "new")) }.isFailure)
        assertEquals(30000L, db.overview(dec).first().totals.income)
        assertEquals(0L, db.overview(dec.plusMonths(1)).first().totals.income)
        assertTrue(runCatching {
            w.save(Request("bad", Kind.REPAYMENT, Money.parse("5"), "cash", "bank"))
        }.isFailure)
        assertEquals(30000L, db.entries().balance(card.id, "CNY"))
    }

    @Test fun completeMonthAndRefundDate() = fixture { db ->
        val old = writer(db, "2026-12-31")
        repeat(23) { old.save(Request("x$it", Kind.EXPENSE, Money.parse("10"))) }
        old.save(Request("t", Kind.TRANSFER, Money.parse("500"), destination = "bank"))
        old.save(Request("hk", Kind.EXPENSE, Money.parse("3", "HKD")))
        writer(db, "2027-01-01").save(Request("r", Kind.REFUND, Money.parse("8"), originalId = "x0"))
        assertEquals(23000L, db.overview(dec).first().totals.expense)
        assertEquals(300L, db.overview(dec, currency = "HKD").first().totals.expense)
        assertEquals(0L, db.overview(dec, book = "other").first().totals.expense)
        assertEquals(-800L, db.overview(dec.plusMonths(1)).first().totals.expense)
    }

    @Test fun nestedDailyAndMonthlyLimitsReconcileWithHome() = fixture { db ->
        val friday = dec.atDay(4)
        val saturday = friday.plusDays(1)
        db.applyPlans(listOf(
            Plan("",Cycle.MONTH,"2026-12-01",300000),
            Plan("food",Cycle.MONTH,"2026-12-01",100000),
            Plan("",Cycle.WORKDAY,"2026-12-01",8000),
            Plan("",Cycle.WEEKEND,"2026-12-01",15000)
        ))
        val writer = LedgerWriter(db)
        writer.save(Request("lunch",Kind.EXPENSE,Money.parse("60"),category = "food",date = friday))
        val span = Span.month(friday)
        for (summary in listOf(true,false)) {
            val data = db.insights(span,summaryOnly = summary).first()
            assertEquals(2000L,data.dailyLeft(friday))
            assertEquals(15000L,data.dailyLeft(saturday))
            assertEquals(94000L,data.budgets(friday).single { it.category == "food" }.left)
            assertEquals(294000L,data.budgets(friday).single { it.cycle == Cycle.MONTH && it.category == "" }.left)
        }
        db.applyPlans(listOf(Plan("",Cycle.CALENDAR,saturday.toString(),1)))
        assertEquals(8000L,db.insights(span).first().dailyLeft(saturday))
        db.applyPlans(listOf(Plan("",Cycle.CALENDAR,saturday.toString(),null)))
        assertEquals(15000L,db.insights(span).first().dailyLeft(saturday))
        assertEquals(294000L,db.overview(dec).first().totals.remaining)
        assertTrue(writer.void(listOf("lunch")))
        assertEquals(0L,db.insights(span).first().breakdown(span).expense)
        assertTrue(writer.restore(listOf("lunch")))
        assertEquals(6000L,db.insights(span).first().breakdown(span).expense)
    }

    @Test fun fullWeekAcrossYearsWithRefundAndCategoryChanges() = fixture { db ->
        val day = LocalDate.parse("2026-12-31")
        val span = Span.month(day.plusDays(1))
        val writer = LedgerWriter(db)
        db.choices().put(Choice("game",Group.EXPENSE,"游戏"))
        db.applyPlans(listOf(Plan("game",Cycle.REPEAT,"2026-12-28",12000)))
        writer.save(Request("a",Kind.EXPENSE,Money.parse("90"),category = "game",date = day))
        writer.save(Request("b",Kind.EXPENSE,Money.parse("40"),category = "game",date = day.plusDays(2)))
        suspend fun week() = db.insights(span).first().budgets(day.plusDays(2)).single()
        assertEquals(-1000L,week().left)
        writer.save(Request("r",Kind.REFUND,Money.parse("15"),originalId = "a",date = day.plusDays(3)))
        val data = db.insights(span,Span.month(day)).first()
        assertEquals(500L,week().left)
        assertEquals(11500L,Segment("",data.details(week())).amount)
        assertEquals(12000L,data.budgets(day.plusDays(4)).single().left)
        assertEquals(2500L,data.breakdown(span).expense)
        assertEquals(9000L,data.trend[4].expense)
        assertEquals(2500L,data.trend[5].expense)
        assertEquals(-1500L,data.breakdown(span).days.getValue(day.plusDays(3)).amount)
        val before = db.entries().findAll(listOf("a","b"))
        val after = writer.recategorize(before,"food")
        assertEquals(0L,week().used)
        writer.replaceCategories(after,before)
        assertEquals(11500L,week().used)
        db.choices().put(Choice("game",Group.EXPENSE,"已归档",true))
        assertEquals(11500L,week().used)
        assertTrue(runCatching { db.applyPlans(listOf(Plan("game",Cycle.WEEK,"2027-01-04",0))) }.isFailure)
    }

    @Test fun weeklyOverrideStopAndZeroAreDistinctFromUnset() = fixture { db ->
        val span = Span.month(dec.atDay(1))
        db.applyPlans(listOf(Plan("",Cycle.MONTH,"2026-12-01",0),
            Plan("",Cycle.REPEAT,"2026-11-30",15000), Plan("",Cycle.WEEK,"2026-12-07",0)))
        val data = db.insights(span).first()
        assertEquals(0L,db.overview(dec).first().totals.limit)
        assertNull(db.overview(dec).first().totals.usedPercent)
        assertEquals(0L,data.budgets(dec.atDay(8)).single { it.span.days == 7 }.cap)
        assertEquals(15000L,data.budgets(dec.atDay(15)).single { it.span.days == 7 }.cap)
        db.applyPlans(listOf(Plan("",Cycle.REPEAT,"2026-12-07",null), Plan("",Cycle.MONTH,"2026-12-01",null)))
        val stopped = db.insights(span).first()
        assertNull(db.overview(dec).first().totals.limit)
        assertTrue(stopped.budgets(dec.atDay(8)).isEmpty())
        assertEquals(15000L,stopped.budgets(dec.atDay(1)).single().cap)
        assertTrue(runCatching { db.applyPlans(listOf(Plan("",Cycle.MONTH,"2026-12-01",30000),
            Plan("missing",Cycle.MONTH,"2026-12-01",0))) }.isFailure)
        assertNull(db.overview(dec).first().totals.limit)
    }

    @Test fun transferOnlyContributesFeeToReportAndDetails() = fixture { db ->
        val day = dec.atDay(1)
        LedgerWriter(db).save(Request("move",Kind.TRANSFER,Money.parse("500"),"cash","bank",fee = 200,date = day))
        val span = Span.month(day)
        val report = db.insights(span).first().breakdown(span)
        assertEquals(200L,report.expense)
        assertEquals("#fee",report.categories.single().key)
        assertEquals(200L,report.expenses.single().amount)
        assertEquals(0L,report.income)
    }

    @Test fun typicalYearAndMonthlyReportProbe() = fixture { db ->
        val writer = LedgerWriter(db)
        val span = Span.month(dec.atDay(1))
        val previous = span.shift(Period.MONTH,-1)
        db.withTransaction {
            repeat(1200) { i ->
                val day = dec.minusMonths((i % 12).toLong()).atDay(i % 25 + 1)
                writer.save(Request("probe$i",Kind.EXPENSE,Money.parse("12"),category = "food",date = day))
            }
        }
        val times = List(20) {
            val start = System.nanoTime()
            val data = db.insights(span,previous).first()
            assertEquals(120000L,data.breakdown(span).expense)
            assertEquals(120000L,data.breakdown(previous).expense)
            assertEquals(6,data.trend.size)
            (System.nanoTime()-start)/1000000
        }.sorted()
        android.util.Log.i("M10Probe","1200 rows · monthly data P95=${times[18]} ms")
    }
}
