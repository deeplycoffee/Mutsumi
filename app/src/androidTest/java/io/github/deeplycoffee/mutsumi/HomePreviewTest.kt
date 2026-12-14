package io.github.deeplycoffee.mutsumi

import androidx.test.platform.app.InstrumentationRegistry
import io.github.deeplycoffee.mutsumi.capture.Source
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Test

// Leave a small synthetic book on the disposable emulator for upgrade and visual checks.
class HomePreviewTest {
    @Test fun prepare() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("homePreview") == "empty-emulator")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as BookApplication
        check(android.os.Build.MODEL.contains("sdk",ignoreCase = true))
        check(!app.getDatabasePath("book.db").exists())
        val db = app.database
        val writer = LedgerWriter(db)
        val today = LocalDate.now()
        val anchor = today.withDayOfMonth(1).toString()
        db.applyPlans(listOf(Plan("",Cycle.MONTH,anchor,200000),Plan("food",Cycle.MONTH,anchor,95000),
            Plan("ride",Cycle.MONTH,anchor,18000),Plan("daily",Cycle.MONTH,anchor,30000)))
        repeat(15) { i ->
            val category = listOf("food","ride","daily")[i%3]
            val date = today.minusDays((i/2).toLong())
            val amount = listOf("68.20","30.00","27.90")[i%3]
            check(writer.save(Request("demo$i",Kind.EXPENSE,Money.parse(amount),"cash",category=category,date=date)))
        }
        val time = System.currentTimeMillis()
        db.inbox().insert(Candidate("demo-shop",Source.WeChat,time,"Asia/Shanghai",time,6820,"街角面馆",
            1,"food",state="已确认",entryId="demo0"))
        val model = BookModel(app)
        val original = requireNotNull(db.entries().find("demo0"))
        val changed = model.recategorize(listOf(original),"daily")
        check(db.inbox().category("街角面馆") == null)
        check(runCatching { model.recategorize(changed,"ride","错误商家") }.isFailure)
        check(db.entries().find("demo0")?.category == "daily")
        model.recategorize(changed,"food","街角面馆")
        check(db.inbox().category("街角面馆") == "food")
        check(app.getSharedPreferences("display",0).edit().putInt("company",3).putInt("cover",2)
            .putBoolean("dailyCategories",true).commit())
    }
}
