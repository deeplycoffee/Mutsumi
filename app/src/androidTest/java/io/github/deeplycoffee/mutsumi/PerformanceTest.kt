package io.github.deeplycoffee.mutsumi

import android.util.Log
import android.view.ViewTreeObserver
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.capture.PaymentParser
import io.github.deeplycoffee.mutsumi.capture.Source
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test

// Explicit opt-in on a disposable emulator. The normal suite must stay fast.
class PerformanceTest {
    @Test fun twoYears() = runBlocking {
        val runner = InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("perf") == "true")
        val context = runner.targetContext
        val name = "perf-" + java.util.UUID.randomUUID()
        val db = BookDatabase.open(context,name)
        try {
            val month = YearMonth.of(2026,12)
            val writer = LedgerWriter(db)
            seed(db,month)
            val filter = HistoryFilter(month.toString())
            val span = Span.month(month.atDay(1))
            probe("history") {
                check(db.history().page(filter).size == 40)
                check(db.history().days(filter).sumOf { it.count } == 4167)
            }
            probe("monthly") {
                val data = db.insights(span,span.shift(Period.MONTH,-1)).first()
                check(data.breakdown(span).expense == 416700L)
            }
            probe("album") { check(db.album(2026,BookScope(),BillingCalendar()).first().count == 50004L) }
            probe("commit") { i -> check(writer.save(Request("save$i",Kind.EXPENSE,Money.parse("1")))) }
        } finally {
            db.close()
            context.deleteDatabase(name)
            DatabaseKey(context,name).file.delete()
        }
    }

    // Only for the explicitly requested preview benchmark on an empty test installation.
    @Test fun preparePreview() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("seedPreview") == "empty-emulator")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk",ignoreCase = true))
        check(!context.getDatabasePath("book.db").exists())
        val db = (context.applicationContext as BookApplication).database
        val month = YearMonth.now()
        seed(db,month)
        val span = Span.month(month.atDay(1))
        probe("isolated-monthly") {
            val report = db.insights(span,span.shift(Period.MONTH,-1)).first()
            check(report.breakdown(span).expense == 416700L)
        }
        probe("payment") { i ->
            val event = PaymentParser.parse(Source.WeChat,"key$i",1L + i*180000L,Source.WeChat.title,
                "支付成功28元，商户：测试，交易号：${10000+i}")
            db.receive(checkNotNull(event))
        }
        check(db.inbox().count().first() == 100)
    }

    // Writes real test transactions. Only run after preparePreview on the same disposable emulator.
    @Test fun quickFrames() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("quickFrames") == "seeded-emulator")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(android.os.Build.MODEL.contains("sdk", ignoreCase = true))
        val db = (context.applicationContext as BookApplication).database
        runBlocking { check(db.entries().find("p99999")?.minor == 100L) }
        ActivityScenario.launch(MainActivity::class.java).use { scene ->
            lateinit var model: BookModel
            scene.onActivity { model = ViewModelProvider(it)[BookModel::class.java] }
            fun drawAfter(change: () -> Unit, ready: () -> Boolean): Long {
                val latch = CountDownLatch(1)
                var start = 0L
                var elapsed = -1L
                scene.onActivity { activity ->
                    val view = activity.window.decorView
                    val listener = object : ViewTreeObserver.OnDrawListener {
                        override fun onDraw() {
                            if (elapsed < 0 && ready()) {
                                elapsed = (System.nanoTime() - start) / 1_000_000
                                view.post { view.viewTreeObserver.removeOnDrawListener(this) }
                                latch.countDown()
                            }
                        }
                    }
                    view.viewTreeObserver.addOnDrawListener(listener)
                    start = System.nanoTime()
                    change()
                    view.invalidate()
                }
                check(latch.await(5, TimeUnit.SECONDS))
                return elapsed
            }
            val opens = mutableListOf<Long>()
            val saves = mutableListOf<Long>()
            repeat(100) {
                Thread.sleep(if (it == 0) 2000L else 450L)
                opens += drawAfter({ check(model.ready); model.edit(true) }) { model.editing }
                scene.onActivity { model.press("1") }
                Thread.sleep(100)
                val prior = model.savedAt
                saves += drawAfter(model::save) { !model.editing && model.savedAt > prior }
            }
            report("open-draw", opens.sorted())
            report("save-draw", saves.sorted())
        }
    }

    private suspend fun seed(db: BookDatabase, month: YearMonth) {
        val writer = LedgerWriter(db)
        val accounts = listOf("cash","bank","wechat","alipay","credit")
        db.withTransaction {
            repeat(100000) { i ->
                val day = month.minusMonths(i % 24L).atDay(1 + i / 24 % 28)
                check(writer.save(Request("p$i",Kind.EXPENSE,Money.parse("1"),accounts[i%5],category="food",date=day)))
                if (i%20000 == 0) Log.i("M15","seed $i")
            }
        }
    }

    private suspend fun probe(label: String, action: suspend (Int) -> Unit) {
        val samples = List(100) {
            val start = System.nanoTime()
            action(it)
            (System.nanoTime()-start)/1000000
        }.sorted()
        report(label, samples)
    }

    private fun report(label: String, samples: List<Long>) {
        Log.i("M15","$label ms median=${samples[49]} P95=${samples[94]} max=${samples.last()}")
    }
}
