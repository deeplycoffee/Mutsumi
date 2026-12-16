package io.github.deeplycoffee.mutsumi

import android.os.SystemClock
import io.github.deeplycoffee.mutsumi.capture.PaymentParser
import io.github.deeplycoffee.mutsumi.capture.Source
import io.github.deeplycoffee.mutsumi.data.receive
import io.github.deeplycoffee.mutsumi.data.resolve
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.lifecycle.ViewModelProvider
import io.github.deeplycoffee.mutsumi.ui.Pose
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import io.github.deeplycoffee.mutsumi.data.EntryRow
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ui.BookTheme
import io.github.deeplycoffee.mutsumi.ui.TransactionRow
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class NavigationTest {
    private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun AccessibilityNodeInfo.match(label: String): AccessibilityNodeInfo? {
        if (text?.toString() == label || contentDescription?.toString() == label) return this
        for (index in 0 until childCount) getChild(index)?.match(label)?.let { return it }
        return null
    }

    private fun find(label: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 5000
        while (SystemClock.uptimeMillis() < deadline) {
            val root = automation.rootInActiveWindow ?: automation.windows.firstOrNull { it.isFocused }?.root
            root?.match(label)
                ?.let { return it }
            SystemClock.sleep(60)
        }
        error("未找到 $label")
    }

    private fun click(label: String) {
        var node = find(label)
        while (!node.isClickable) node = checkNotNull(node.parent) { "$label 不可点击" }
        assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    @Test fun batchSheetCanIgnoreAndReturnTwoAlerts() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as BookApplication
        val queue = app.database.inbox()
        val previousInfo = automation.serviceInfo
        val ids = runBlocking {
            check(queue.count().first() == 0) { "需要空白测试账本" }
            listOf(28, 12).map { amount ->
                val event = PaymentParser.parse(Source.WeChat, "sample-$amount", System.currentTimeMillis(),
                    Source.WeChat.title, "已支付¥$amount.00")
                checkNotNull(app.database.receive(checkNotNull(event))).id
            }
        }
        try {
            automation.serviceInfo = automation.serviceInfo.apply {
                flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                click("设置")
                click("待确认")
                click("批量处理")
                find("已选 0 笔")
                click("¥28.00")
                click("¥12.00")
                find("已选 2 笔")
                click("忽略")
                click("确认忽略")
                runBlocking {
                    kotlinx.coroutines.withTimeout(5000) { queue.count().first { it == 0 } }
                }
                automation.waitForIdle(150, 3000)
                click("整批撤回")
                find("已退回待确认")
                runBlocking { assertEquals(2, queue.count().first()) }
            }
        } finally {
            automation.serviceInfo = previousInfo
            runBlocking {
                ids.mapNotNull { queue.find(it) }.filter { it.state == "待确认" }.forEach {
                    app.database.resolve(it, null, "", null, false)
                }
            }
        }
    }

    @Test fun paydayPreviewCancelApplyAndRecreate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("display",0)
        val original = prefs.getInt("payday",1)
        // API 28 can temporarily lose the active root after a dialog closes.
        val previousInfo = automation.serviceInfo
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                click("统计")
                click("预算")
                find("本月能花多少")
                click("发薪日 · ${original}日")
                click("31")
                find("当月没有这一天时，从月末开始。")
                click("取消")
                click("发薪日 · ${original}日")
                click("25")
                click("应用账期")
                find("发薪日 · 25日")
                assertEquals(25,prefs.getInt("payday",1))
                screen.recreate()
                find("发薪日 · 25日")
                click("返回")
                click("流水")
                val range = io.github.deeplycoffee.mutsumi.ledger.BillingCalendar(25).periodOf(java.time.LocalDate.now())
                find("${range.start} 至 ${range.end}")
            }
        } finally {
            automation.serviceInfo = previousInfo
            prefs.edit().putInt("payday",original).apply()
        }
    }

    @Test fun longAccountAndForeignAmountRemainReadable() {
        val account = "城际交通联合储值账户（测试专用）"
        val row = EntryRow("test", Kind.EXPENSE, 123456789, "HKD", account,
            null, null, 0L, "UTC", "1970-01-01")
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { activity ->
                activity.setContent { BookTheme(false) { TransactionRow(row, false, true) } }
            }
            find(account + "支出")
            find("−HKD 1234567.89")
        }
    }

    @Test fun permissionShortcutAndReviewAreVisible() {
        ActivityScenario.launch(MainActivity::class.java).use {
            click("设置")
            click("权限管理")
            find("识别支付提醒")
            click("返回")
            click("待确认")
            find("待补全")
        }
    }

    @Test fun privacyHidesDraftAndSecuresWindow() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            click("设置")
            click("隐私模式")
            try {
                click("统计")
                find("隐私模式已隐藏报表")
                assertNull(automation.rootInActiveWindow.match("数字表"))
                click("设置")
                click("记一笔")
                click("数字 3")
                click("数字 6")
                find("••••")
                assertNull(automation.rootInActiveWindow.match("¥ 36"))
                screen.onActivity { assertTrue(it.window.attributes.flags and FLAG_SECURE != 0) }
            } finally {
                screen.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                click("隐私模式")
            }
        }
    }

    @Test fun monthSelectionSurvivesDetailAndRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            val previous = java.time.YearMonth.now().minusMonths(1)
            val label = "${previous.year} 年 ${previous.monthValue} 月"
            val current = previous.plusMonths(1)
            click("${current.year} 年 ${current.monthValue} 月")
            if (previous.year != current.year) click("上一年")
            click("${previous.monthValue} 月")
            find(label)
            find("最近流水")
            click("净支出")
            find("$previous  净支出")
            click("返回总览")
            find(label)
            screen.recreate()
            find(label)
            click("隐藏汇总金额")
            try {
                find("••••")
                assertNull(automation.rootInActiveWindow.match("¥0.00"))
            } finally {
                click("显示汇总金额")
            }
        }
    }

    @Test fun modesAndDraftSurviveRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            click("记一笔")
            click("收入")
            click("工资")
            click("数字 5")
            find("保存收入")
            screen.recreate()
            find("¥ 5")
            find("保存收入")
            click("转账")
            find("手续费")
            find("保存转账")
            click("还款")
            find("信用卡  ›")
            click("取消记账")
            find("最近流水")
        }
    }

    @Test fun entrySurvivesRecreationAndBackReturnsToHistory() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            click("流水")
            find("月历")
            click("记一笔")
            click("数字 2")
            click("数字 8")
            find("¥ 28")
            screen.recreate()
            find("¥ 28")
            screen.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            find("月历")
            click("记一笔")
            find("¥ 0.00")
            click("取消记账")
            find("月历")
            click("统计")
            click("预算")
            find("添加限制")
            click("返回")
            find("数字表")
            click("设置")
            find("隐私模式")
            click("总览")
            find("最近流水")
        }
    }

    @Test fun tabSwitchResetsNestedPagesAndHistoryStartsWithCalendar() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            click("流水")
            find("上一个月份")
            find(java.time.LocalDate.now().withDayOfMonth(1).toString())
            click("周历")
            find("上一个星期")
            screen.recreate()
            find("上一个星期")
            click("统计")
            click("预算")
            find("统计  ›")
            click("设置")
            click("权限管理")
            find("设置  ›")
            click("统计")
            find("数字表")
            // The toolbar appears before the report finishes updating the accessibility tree.
            automation.waitForIdle(150, 5000)
            click("设置")
            find("隐私模式")
            click("流水")
            find("上一个月份")
        }
    }

    @Test fun historyCalendarFiltersAndSelectionSurviveRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            click("流水")
            find("月历")
            click("周历")
            find("筛选")
            click("搜索")
            find("搜索备注")
            screen.recreate()
            find("周历")
            click("筛选")
            find("组合筛选")
            find("显示已撤销")
            click("清除筛选")
            click("多选")
            find("完成")
            screen.recreate()
            find("完成")
            click("完成")
            find("流水")
        }
    }

    @Test fun automationTestDoesNotRequireAccess() {
        ActivityScenario.launch(MainActivity::class.java).use {
            click("设置")
            click("自动记账")
            find("识别支付提醒")
            click("识别记录")
            click("待确认")
            find("疑似重复")
            click("退款")
            find("没有符合条件的提醒")
            click("返回")
            click("测试识别")
            find("本机合成样例，仅测试模板，不入账。")
            // Android 9 may briefly lose the active accessibility root when a dialog closes.
            val info = automation.serviceInfo
            val flags = info.flags
            try {
                info.flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                automation.serviceInfo = info
                click("完成")
                automation.waitForIdle(300, 3000)
                val window = automation.windows.first { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
                assertNotNull(window.root?.match("识别支付提醒"))
            } finally {
                info.flags = flags
                automation.serviceInfo = info
            }
        }
    }

    @Test fun historyBackExitsSelectionAndSearchBeforeLeaving() {
        ActivityScenario.launch(MainActivity::class.java).use { scene ->
            click("流水")
            click("搜索")
            find("搜索备注")
            click("多选")
            find("已选 0 笔")
            scene.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            find("多选")
            find("搜索备注")
            scene.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            find("月历")
            find("多选")
            automation.waitForIdle(150, 3000)
            assertNull(automation.rootInActiveWindow.match("搜索备注"))
        }
    }

    @Test fun eachThemeHasEightSeparatePoses() {
        val daily = Pose.entries.map { it.image(false) }.toSet()
        val stage = Pose.entries.map { it.image(true) }.toSet()
        assertTrue(daily.size >= 8 && stage.size >= 8)
        assertTrue(daily.intersect(stage).isEmpty())
    }

    @Test fun decimalAndClearLeaveDraftIntact() {
        ActivityScenario.launch(MainActivity::class.java).use { scene ->
            scene.onActivity {
                val model = ViewModelProvider(it)[BookModel::class.java]
                model.edit(true)
                val draft = model.draft
                "..05".forEach { key -> model.press(key.toString()) }
                assertEquals("0.05", model.amount)
                model.clearAmount()
                assertEquals("", model.amount)
                assertEquals(draft, model.draft)
                "0008⌫".forEach { key -> model.press(key.toString()) }
                assertEquals("", model.amount)
                model.edit(false)
            }
        }
    }
}
