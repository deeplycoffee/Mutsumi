package io.github.deeplycoffee.mutsumi

import android.app.Application
import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.room.withTransaction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.deeplycoffee.mutsumi.feature.entry.Draft
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.Money
import io.github.deeplycoffee.mutsumi.ledger.Span
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import io.github.deeplycoffee.mutsumi.ledger.BillingCalendar
import java.time.YearMonth
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class SharedInput(val text: String? = null, val bill: android.net.Uri? = null)

data class Display(
    val privateMode: Boolean = false,
    val artwork: Boolean = true,
    val dark: Boolean? = null,
    val style: String = "若葉·日常",
    val company: Int = 1,
    val chibi: Boolean = true,
    val motion: Boolean = true,
    val dialogue: Boolean = true,
    val touch: Boolean = true,
    val hideWidget: Boolean = true,
    val weather: String = "",
    val city: String = "",
    val cover: Int = 0,
    val stageFolded: Boolean = false,
    val stageCover: Int = 0,
    val dailyRotation: Set<String> = emptySet(),
    val stageRotation: Set<String> = emptySet(),
    val maskHome: Boolean = false,
    val sumCategories: Boolean = false,
    val dailyCategories: Boolean = false,
    val randomTheme: Boolean = false,
    val temporaryKey: Int = 0,
    val temporarySlot: Long = -1L
) {
    val stage get() = style == "Mortis·舞台"
    val title get() = if (stage) "Mortis账本" else "小睦账本"
}

class BookModel(application: Application) : AndroidViewModel(application) {
    private val app = getApplication<BookApplication>()
    private val preferences = app.getSharedPreferences("display", 0)

    suspend fun exportCsv(output: java.io.OutputStream) = withContext(Dispatchers.IO) {
        LedgerCsv.write(app.database.entries().exportRows().asSequence(),output)
    }

    suspend fun exportBackup(password: CharArray, output: java.io.OutputStream) = withContext(Dispatchers.IO) {
        DatabaseArchive.write(app,app.database,password,output)
    }

    suspend fun inspectBackup(input: java.io.InputStream, password: CharArray) = withContext(Dispatchers.IO) {
        DatabaseArchive.inspect(input,password,app.cacheDir)
    }

    suspend fun stageRestore(input: java.io.InputStream, password: CharArray): BackupPreview = withContext(Dispatchers.IO) {
        DatabaseArchive.restore(input,password,app)
    }

    suspend fun confirmRestore() = withContext(Dispatchers.IO) { DatabaseArchive.activateRestore(app) }

    suspend fun cancelRestore() = withContext(Dispatchers.IO) { DatabaseArchive.cancelRestore(app) }
    var books by mutableStateOf(listOf(personal))
        private set
    var selection by mutableStateOf(BookScope(preferences.getString("book", null) ?: personal.id,
        preferences.getString("currency", null) ?: "CNY"))
        private set
    val scopeLabel get() = if (display.privateMode || selection.personalCny) null else "$bookName · ${selection.currency}"
    fun bookLabel(book: Book) = if (book.id == personal.id) display.title else book.name
    val bookName get() = books.find { it.id == selection.book }?.let(::bookLabel) ?: "账本"
    private val paydayKey get() = if (selection.book == personal.id) "payday" else "payday.${selection.book}"
    private val accountKey get() = if (selection.personalCny) "recentAccount" else "recentAccount.${selection.book}.${selection.currency}"

    fun lastCurrency(id: String) = preferences.getString("currency.$id", null) ?: "CNY"

    fun currencyCounts(book: String) = flow {
        val db = withContext(Dispatchers.IO) { app.database }
        emitAll(db.books().counts(book))
    }

    fun selectBook(next: BookScope) {
        if (saving || editing || selection == next) return
        selection = next
        preferences.edit().putString("book",next.book).putString("currency",next.currency)
            .putString("currency.${next.book}",next.currency).apply()
        calendar = BillingCalendar(preferences.getInt(paydayKey,1))
        historyRows = null
        historyDays = emptyList()
        historyCalendarDays = emptyList()
        invalidateHistory()
    }

    suspend fun createBook(name: String, currency: String) {
        val item = Book(java.util.UUID.randomUUID().toString(),name.trim())
        require(item.name.length in 1..16 && currency in currencies)
        withContext(Dispatchers.IO) { app.database.books().insert(item) }
        selectBook(BookScope(item.id,currency))
    }

    suspend fun archiveBook(item: Book) {
        require(item.id != selection.book && item.id != personal.id)
        withContext(Dispatchers.IO) { app.database.books().archive(item.id,!item.archived) }
    }

    var display by mutableStateOf(
        Display(
            preferences.getBoolean("private", false),
            preferences.getBoolean("artwork", true),
            if (preferences.contains("dark")) preferences.getBoolean("dark", false) else null,
            preferences.getString("style",null) ?: "若葉·日常",
            preferences.getInt("company",1).coerceIn(0,3),
            preferences.getBoolean("chibi",true), preferences.getBoolean("motion",true),
            preferences.getBoolean("dialogue",true), preferences.getBoolean("touch",true),
            preferences.getBoolean("hideWidget",true),
            preferences.getString("weather",null).orEmpty(), preferences.getString("city",null).orEmpty(),
            preferences.getInt("cover",0).takeIf { it in 0..6 || it in 8..12 || it in 1000..9999 } ?: 0,
            preferences.getBoolean("stageFolded",preferences.getInt("cover",0) == 6),
            preferences.getInt("stageCover",0).takeIf { it in 0..11 || it in 1000..9999 } ?: 0,
            preferences.getStringSet("dailyRotation",null).orEmpty(),
            preferences.getStringSet("stageRotation",null).orEmpty(),
            preferences.getBoolean("maskHome",false), preferences.getBoolean("sumCategories",false),
            preferences.getBoolean("dailyCategories",false), preferences.getBoolean("randomTheme",false),
            preferences.getInt("temporaryKey",0), preferences.getLong("temporarySlot",-1L)
        )
    )
        private set

    fun changeDisplay(next: Display) {
        display = next
        preferences.edit().apply {
            putInt("temporaryKey",next.temporaryKey).putLong("temporarySlot",next.temporarySlot)
            putString("style",next.style).putInt("company",next.company)
            putBoolean("chibi",next.chibi).putBoolean("motion",next.motion)
            putBoolean("dialogue",next.dialogue).putBoolean("touch",next.touch)
            putBoolean("hideWidget",next.hideWidget)
            putInt("cover",next.cover).putBoolean("stageFolded",next.stageFolded)
            putInt("stageCover",next.stageCover)
            putStringSet("dailyRotation",next.dailyRotation).putStringSet("stageRotation",next.stageRotation)
            putString("weather",next.weather).putString("city",next.city)
            putBoolean("maskHome",next.maskHome).putBoolean("sumCategories",next.sumCategories)
            putBoolean("dailyCategories",next.dailyCategories).putBoolean("randomTheme",next.randomTheme)
            putBoolean("private", next.privateMode)
            putBoolean("artwork", next.artwork)
            if (next.dark == null) remove("dark") else putBoolean("dark", next.dark)
        }.apply()
    }

    var appLockEnabled by mutableStateOf(preferences.getBoolean("app_lock", false))
        private set
    var savedAt by mutableStateOf(0L)
        private set
    val appLockTimeout: Long get() = preferences.getLong("lock_timeout", 30_000L)

    fun changeAppLock(enabled: Boolean) {
        appLockEnabled = enabled
        preferences.edit().putBoolean("app_lock", enabled)
            .remove("lock_grace_until").apply()
    }

    fun setAppLockTimeout(timeout: Long) {
        require(timeout in setOf(0L,30_000L,60_000L,300_000L))
        preferences.edit().putLong("lock_timeout",timeout)
            .remove("lock_grace_until").apply()
    }

    var reviewId by mutableStateOf<String?>(null)
    val reminder = io.github.deeplycoffee.mutsumi.capture.Reminder(app)
    val capture = io.github.deeplycoffee.mutsumi.capture.CaptureSettings(app)
    private fun <T> observeInbox(query: Inbox.() -> kotlinx.coroutines.flow.Flow<T>) = flow {
        val db = withContext(Dispatchers.IO) { app.database }
        emitAll(db.inbox().query())
    }
    val recentShops = observeInbox { recentShops(System.currentTimeMillis() - RETENTION) }

    val templates = observeInbox { templates() }
    val batches = observeInbox { batches() }

    suspend fun changeTemplate(item: QuickTemplate, remove: Boolean) = withContext(Dispatchers.IO) {
        val dao = app.database.inbox()
        if (remove) dao.deleteTemplate(item) else dao.saveTemplate(item)
    }

    suspend fun undoBatch(id: String) = withContext(Dispatchers.IO) {
        app.database.undoBatch(id)
    }.also { if (it > 0) invalidateHistory() }

    suspend fun previewFile(file: io.github.deeplycoffee.mutsumi.capture.BillFile, mapping: Map<String, Int>) =
        withContext(Dispatchers.IO) {
            val job = coroutineContext[kotlinx.coroutines.Job]!!
            app.database.previewWechat(file.preview(mapping) { job.ensureActive() })
        }

    suspend fun correctFile(sheet: io.github.deeplycoffee.mutsumi.capture.SheetPreview,
        payment: io.github.deeplycoffee.mutsumi.capture.Payment, day: java.time.LocalDate, value: String) =
        withContext(Dispatchers.IO) { app.database.previewWechat(sheet.correct(payment, day, value)) }

    suspend fun queueFile(lines: List<ImportLine>, overrides: Map<String, String?>, account: String?,
        progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        app.database.queueWechat(lines, overrides, account, progress)
    }

    val latestLive = observeInbox { latestLive() }
    fun shortcuts(row: Candidate) = observeInbox {
        habits(row.time - 90L * 86400000, row.time)
    }.combine(observeInbox { collision(row.id) }) { samples, conflict ->
        if (conflict) emptyList() else row.shortcuts(choices, samples)
    }

    suspend fun quickPost(row: Candidate, category: String): Candidate? {
        if (display.privateMode) return null
        val posted = withContext(Dispatchers.IO) { app.database.quickPost(row, category) } ?: return null
        reminder.dismiss(row.id)
        invalidateHistory()
        return posted
    }

    suspend fun reviewBatch(rows: List<Candidate>, category: String?): List<Candidate> {
        check(!display.privateMode && selection.personalCny)
        val result = withContext(Dispatchers.IO) { app.database.reviewBatch(rows, category) }
        invalidateHistory()
        rows.forEach { reminder.dismiss(it.id) }
        return result
    }

    suspend fun undoReviews(rows: List<Candidate>) {
        check(!display.privateMode && selection.personalCny)
        withContext(Dispatchers.IO) { app.database.undoReviews(rows) }
        invalidateHistory()
    }

    val pending = observeInbox { count() }
    val rules = observeInbox { rules() }
    fun records(limit: Int, pendingOnly: Boolean, filter: Int = 0) = observeInbox {
        records(System.currentTimeMillis() - RETENTION, limit, pendingOnly, filter, reviewId)
    }
    fun related(row: Candidate) = observeInbox { related(row.id) }
    fun matches(row: Candidate, minor: Long) = observeInbox { matches(row.id, minor) }
    fun originals(row: Candidate, search: String, limit: Int) = observeInbox {
        originals(row.localTime.toLocalDate().toString(), search, limit)
    }
    suspend fun remaining(row: EntryRow) = withContext(Dispatchers.IO) {
        row.minor - app.database.entries().refunded(row.id)
    }
    suspend fun refund(row: EntryRow, amount: Money, date: java.time.LocalDate, id: String): Boolean {
        require(date.toString() >= row.bookDate && date <= java.time.LocalDate.now())
        val db = withContext(Dispatchers.IO) { app.database }
        val request = io.github.deeplycoffee.mutsumi.ledger.Request(id,
            io.github.deeplycoffee.mutsumi.ledger.Kind.REFUND, amount, row.account, originalId = row.id,
            note = row.note, date = date)
        return LedgerWriter(db,selection).save(request).also { if (it) invalidateHistory() }
    }
    suspend fun merge(row: Candidate, target: String, minor: Long? = row.minor, complete: Boolean = false) = withContext(Dispatchers.IO) {
        app.database.merge(row, target, minor, complete).also { if (it) reminder.dismiss(row.id) }
    }.also { if (it && complete) invalidateHistory() }
    suspend fun undo(row: Candidate): Boolean {
        val db = withContext(Dispatchers.IO) { app.database }
        return db.undo(row).also { if (it) invalidateHistory() }
    }
    suspend fun clearRecords() = withContext(Dispatchers.IO) { app.database.inbox().clear(Long.MAX_VALUE) }
    suspend fun removeRule(rule: MerchantRule) = withContext(Dispatchers.IO) { app.database.inbox().remove(rule) }
    suspend fun resolve(row: Candidate, money: Money?, account: String, category: String?, remember: Boolean,
        originalId: String?, compared: List<String>, paired: Candidate? = null, enteredShop: String? = null): Boolean {
        val db = withContext(Dispatchers.IO) { app.database }
        val changed = db.resolve(row, money, account, category, remember, originalId, compared, paired, enteredShop)
        if (changed) {
            reminder.dismiss(row.id)
            if (money != null && paired != null) reminder.dismiss(paired.id)
        }
        if (changed && money != null) invalidateHistory()
        return changed
    }

    var choices by mutableStateOf(defaults)
        private set
    var budgetHints by mutableStateOf(preferences.getBoolean("budgetHints",true))
        private set

    fun showHints(value: Boolean) {
        budgetHints = value
        preferences.edit().putBoolean("budgetHints",value).apply()
    }

    fun checkBills() {
        viewModelScope.launch {
            if (withContext(Dispatchers.IO) { runCatching { app.refreshBills() }.getOrDefault(false) })
                invalidateHistory()
        }
    }

    fun bills(scope: BookScope) = flow {
        emitAll(app.database.recurring().observe(scope.book,scope.currency))
    }.flowOn(Dispatchers.IO)

    suspend fun changeBill(item: Recurring, action: BillAction? = null, amount: Long = item.minor) {
        require(!display.privateMode && selection == BookScope(item.book,item.currency))
        withContext(Dispatchers.IO) {
            val today = java.time.LocalDate.now()
            if (action == null) app.database.addBill(item,today)
            else app.database.processBill(item,action,today,amount)
            runCatching { app.refreshBills() }
        }
        invalidateHistory()
    }

    fun position() = flow {
        val today = java.time.LocalDate.now()
        val rule = calendar
        val first = rule.monthOf(today).minusMonths(5)
        val dao = app.database.choices()
        val changes = dao.changes(selection.book,selection.currency,rule.start(first).toString(),today.toString())
        emitAll(combine(changes,dao.observe()) { lines, items -> lines.position(first,rule,items) })
    }.flowOn(Dispatchers.IO)

    var draft by mutableStateOf(Draft())
        private set

    fun updateDraft(next: Draft) {
        if (saving || !editing) return
        draft = next
        error = null
    }

    suspend fun storeChoice(item: Choice): Boolean {
        if (item.name.isBlank() || item.name.length > 16 || item.id == "cash" && item.archived) return false
        if (choices.any { it.id != item.id && it.name == item.name &&
                (it.type == item.type || it.type.account && item.type.account) }) return false
        return try {
            val db = withContext(Dispatchers.IO) { app.database }
            db.choices().put(item)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    var editing by mutableStateOf(false)
        private set

    // The save button and the underlying + share the same touch position.
    private var reopenAfter = 0L

    var calendar by mutableStateOf(BillingCalendar(preferences.getInt(paydayKey, 1)))
        private set

    fun setPayday(day: Int) {
        val next = BillingCalendar(day)
        if (calendar == next) return
        preferences.edit().putInt(paydayKey, day).apply()
        calendar = next
        invalidateHistory()
    }

    enum class HomeSection(val label: String) {
        WEATHER("封面天气"), TOTAL("总预算"), CATEGORIES("分类余量"), OTHER("其他支出"),
        SUMMARY("今日摘要与陪伴"), PENDING("待确认入口"), DUE("周期账单提醒"), RECENT("最近流水")
    }
    private var hiddenSections by mutableStateOf(preferences.getStringSet("home.hidden", emptySet()).orEmpty())
    fun shows(section: HomeSection) = section.name !in hiddenSections
    fun show(section: HomeSection, enabled: Boolean) {
        hiddenSections = if (enabled) hiddenSections - section.name else hiddenSections + section.name
        preferences.edit().putStringSet("home.hidden",hiddenSections).apply()
    }

    private val homeKey get() = "overview.${selection.book}.${selection.currency}."
    internal val maxHomeCategories = 6
    fun pinnedCategories() = (0 until maxHomeCategories).mapNotNull { preferences.getString(homeKey + "pin$it", null) }
    fun pinCategories(ids: List<String>) {
        val edit = preferences.edit()
        (0 until maxHomeCategories).forEach { edit.putString(homeKey + "pin$it", ids.getOrNull(it)) }
        edit.apply()
    }

    internal fun categoryWindow(id: String) = Window.entries.find {
        it.name == preferences.getString(homeKey + "window.$id", null)
    }
    internal fun saveWindow(id: String, window: Window) {
        preferences.edit().putString(homeKey + "window.$id", window.name).apply()
    }

    var showAvailable: Boolean
        get() = preferences.getBoolean(homeKey + "available", false)
        set(value) { preferences.edit().putBoolean(homeKey + "available", value).apply() }

    fun insights(span: Span,
                 previous: Span? = null, summaryOnly: Boolean = false) = flow {
        val db = withContext(Dispatchers.IO) { app.database }
        emitAll(db.insights(span, previous, summaryOnly, calendar, selection))
    }

    suspend fun savePlans(changes: List<Plan>) = withContext(Dispatchers.IO) {
        check(!display.privateMode)
        app.database.applyPlans(changes,selection)
    }

    internal fun todaySummary(day: java.time.LocalDate) = flow {
        val db = app.database
        val scope = selection
        val month = calendar.monthOf(day)
        db.invalidationTracker.createFlow("entry","posting","budget").collect {
            emit(db.withTransaction {
                val today = db.months().totals(scope.book,scope.currency,month.toString(),day.toString(),day.plusDays(1).toString())
                val period = db.months().totals(scope.book,scope.currency,month.toString(),
                    calendar.start(month).toString(),calendar.start(month.plusMonths(1)).toString())
                today.expense to period.remaining
            })
        }
    }.flowOn(Dispatchers.IO)

    internal fun album(year: Int) = flow {
        emitAll(app.database.album(year, selection, calendar))
    }.flowOn(Dispatchers.IO)

    fun report(month: YearMonth, role: String?, count: Int) = flow {
        val db = withContext(Dispatchers.IO) { app.database }
        emitAll(db.overview(month, selection.book, selection.currency, role = role, count = count, calendar = calendar))
    }

    fun edit(open: Boolean) {
        if (saving || editing == open || (open && SystemClock.uptimeMillis() < reopenAfter)) return
        val last = preferences.getString(accountKey, "cash")
        draft = Draft(account = choices.find { it.id == last && !it.archived }?.id ?: "cash")
        if (!open) shared = null
        editing = open
        amount = ""
        error = null
    }

    var shared by mutableStateOf<SharedInput?>(null)

    fun share(input: SharedInput) {
        if (saving || display.privateMode) return
        if (input.bill != null) {
            if (editing) return
            selectBook(BookScope())
        }
        edit(true)
        if (editing) shared = input
    }

    fun applyInput(next: Draft, value: String) {
        if (saving || !editing) return
        val active = choices.filterNot { it.archived }
        updateDraft(next.copy(account = active.find { it.id == next.account && it.type.account }?.id ?: "cash",
            category = active.find { it.id == next.category }?.id))
        amount = value
    }

    var amount by mutableStateOf("")
        private set
    var saving by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    data class HistoryPageData(val rows: List<EntryRow>, val hasMore: Boolean) {
        val grouped = rows.groupBy { it.bookDate }
    }
    var historyRows by mutableStateOf<HistoryPageData?>(null)
        private set
    var historyDays by mutableStateOf<List<DayTotal>>(emptyList())
        private set
    var historyCalendarDays by mutableStateOf<List<DayTotal>>(emptyList())
        private set
    var historyLoading by mutableStateOf(false)
        private set
    var historyHasMore by mutableStateOf(false)
        private set
    var historyError by mutableStateOf<String?>(null)
        private set
    var historyRevision by mutableIntStateOf(0)
        private set
    var historyLoadedFilter by mutableStateOf<HistoryFilter?>(null)
        private set
    private var historyFilter: HistoryFilter? = null
    private var historyRequest = 0
    private val historyPageSize = 40
    var unavailable by mutableStateOf(false)
        private set

    private fun invalidateHistory() {
        historyRequest++
        historyLoading = false
        historyLoadedFilter = null
        historyRevision++
    }

    fun loadHistory(filter: HistoryFilter, append: Boolean = false) {
        if (append && (historyLoading || !historyHasMore || historyFilter != filter)) return
        if (!append && historyFilter == filter && (historyLoadedFilter == filter && historyError == null || historyLoading)) return
        if (!append) {
            historyRequest++
            historyFilter = filter
            historyLoadedFilter = null
            historyRows = null
            historyDays = emptyList()
            historyCalendarDays = emptyList()
            historyHasMore = false
            historyError = null
        }
        val request = historyRequest
        val previous = if (append) historyRows?.rows.orEmpty() else emptyList()
        // The first page already covers every day. Writes invalidate the whole request.
        val loadedDays = historyDays.takeIf { append }
        val loadedCalendar = historyCalendarDays.takeIf { append }
        historyLoading = true
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val database = app.database
                    database.withTransaction {
                        val dao = database.history()
                        val page = dao.page(filter, historyPageSize, after = previous.lastOrNull())
                        val days = loadedDays ?: dao.days(filter)
                        val calendarDays = loadedCalendar ?: if (filter.selectedDate != null && filter.rangeStart == null) {
                            dao.days(filter.copy(selectedDate = null))
                        } else days
                        Triple(HistoryPageData(previous + page, page.size == historyPageSize), days, calendarDays)
                    }
                }
                if (request == historyRequest) {
                    historyRows = result.first
                    historyDays = result.second
                    historyCalendarDays = result.third
                    historyHasMore = result.first.hasMore
                    historyError = null
                    historyLoadedFilter = filter
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (request == historyRequest) historyError = "流水读取失败，请稍后重试。"
            } finally {
                if (request == historyRequest) historyLoading = false
            }
        }
    }

    suspend fun selectedRows(ids: List<String>) = withContext(Dispatchers.IO) {
        LedgerWriter(app.database,selection).selectedRows(ids).also { require(it.size == ids.size) }
    }

    suspend fun merchantFor(id: String) = withContext(Dispatchers.IO) { app.database.inbox().merchantFor(id) }

    suspend fun rememberMerchant(shop: String, category: String) = withContext(Dispatchers.IO) {
        require(selection.personalCny && shop.isNotBlank() && !display.privateMode)
        app.database.inbox().put(MerchantRule(shop,category))
    }

    suspend fun recategorize(before: List<EntryRow>, category: String?, shop: String? = null) = withContext(Dispatchers.IO) {
        val db = app.database
        db.withTransaction {
            val updated = LedgerWriter(db,selection).recategorize(before,category)
            if (shop != null) {
                require(selection.personalCny && db.inbox().merchantFor(before.single().id) == shop)
                db.inbox().put(MerchantRule(shop,requireNotNull(category)))
            }
            updated
        }
    }.also { invalidateHistory() }

    suspend fun undoCategories(after: List<EntryRow>, before: List<EntryRow>) {
        withContext(Dispatchers.IO) { LedgerWriter(app.database,selection).replaceCategories(after, before) }
        invalidateHistory()
    }

    suspend fun voidHistory(ids: List<String>): Boolean = withContext(Dispatchers.IO) {
        LedgerWriter(app.database,selection).void(ids)
    }.also { changed -> if (changed) invalidateHistory() }

    suspend fun restoreHistory(ids: List<String>): Boolean = withContext(Dispatchers.IO) {
        LedgerWriter(app.database,selection).restore(ids)
    }.also { changed -> if (changed) invalidateHistory() }

    suspend fun recentCategories(scope: BookScope) = withContext(Dispatchers.IO) {
        app.database.entries().recent(scope.book,scope.currency).first()
            .mapNotNull { it.category }.groupingBy { it }.eachCount()
    }

    fun clearAmount() {
        if (!editing || saving) return
        amount = ""
        error = null
    }

    fun press(key: String) {
        if (!editing || saving) return
        if (key != "⌫" && amount.length >= 22) {
            error = "金额过长，请退格修改"
            return
        }
        amount = when {
            key == "⌫" -> amount.dropLast(1)
            key == "." && amount.isEmpty() -> "0."
            key == "." && '.' in amount -> return
            amount == "0" && key != "." -> key
            else -> amount + key
        }
        error = null
    }

    init {
        viewModelScope.launch {
            try {
                val db = withContext(Dispatchers.IO) { app.database }
                combine(db.books().observe(), db.choices().observe()) { catalog, items ->
                    catalog to items
                }.collect { (catalog, items) ->
                    books = catalog
                    choices = items
                    if (!ready && catalog.none { it.id == selection.book && !it.archived }) selectBook(BookScope())
                    ready = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                unavailable = true
            }
        }
    }

    fun save(again: Boolean = false) {
        if (!editing || saving || !ready || unavailable) return
        val money = try {
            Money.parse(amount,selection.currency)
        } catch (_: IllegalArgumentException) {
            error = "请输入正数，最多两位小数"
            return
        }
        if (draft.kind.movesFunds && draft.target == null) {
            error = "请先选择不同的收款账户"
            return
        }
        val request = try {
            draft.request(money)
        } catch (_: IllegalArgumentException) {
            error = "请检查到账金额与手续费，最多两位小数"
            return
        }
        saving = true
        error = null
        viewModelScope.launch {
            try {
                val db = withContext(Dispatchers.IO) { app.database }
                if (LedgerWriter(db,selection).save(request)) {
                    invalidateHistory()
                    savedAt = SystemClock.elapsedRealtime()
                }
                preferences.edit().putString(accountKey, request.account).apply()
                reopenAfter = SystemClock.uptimeMillis() + ViewConfiguration.getDoubleTapTimeout()
                draft = if (again) Draft(account = request.account, date = draft.date, kind = draft.kind) else Draft()
                editing = again
                amount = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "保存失败，请检查账户、分类和可用空间后重试"
            } finally {
                saving = false
            }
        }
    }
}
