package io.github.deeplycoffee.mutsumi.data

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ledger.Request
import kotlinx.coroutines.flow.Flow

enum class Group(val label: String) {
    ACCOUNT("账户"), CREDIT("信用卡"), EXPENSE("支出分类"), INCOME("收入分类");
    val account get() = this == ACCOUNT || this == CREDIT
}

@Entity(tableName = "choice")
data class Choice(@PrimaryKey val id: String, val type: Group, val name: String, val archived: Boolean = false)

val defaults = listOf(
    Choice("cash", Group.ACCOUNT, "现金"), Choice("bank", Group.ACCOUNT, "银行卡"),
    Choice("wechat", Group.ACCOUNT, "微信"), Choice("alipay", Group.ACCOUNT, "支付宝"),
    Choice("credit", Group.CREDIT, "信用卡"),
    Choice("food", Group.EXPENSE, "餐饮"), Choice("ride", Group.EXPENSE, "交通"),
    Choice("daily", Group.EXPENSE, "日用"), Choice("fun", Group.EXPENSE, "娱乐"),
    Choice("salary", Group.INCOME, "工资"), Choice("bonus", Group.INCOME, "奖金"),
    Choice("other", Group.INCOME, "其他")
)

internal fun seedChoices(db: SupportSQLiteDatabase) {
    defaults.forEach {
        db.execSQL("INSERT INTO choice VALUES(?,?,?,0)", arrayOf(it.id, it.type.name, it.name))
    }
}

data class Balance(val account: String, val minor: Long)

@Dao
interface Choices {
    @Query("SELECT * FROM choice ORDER BY rowid")
    fun observe(): Flow<List<Choice>>

    @Query("SELECT * FROM choice WHERE id=:id")
    suspend fun find(id: String): Choice?

    @Query("""SELECT p.account, SUM(p.minor) AS minor FROM posting p JOIN entry e ON p.entryId=e.id
        WHERE e.book=:book AND e.currency=:currency AND e.voided=0 AND p.role='ACCOUNT' GROUP BY p.account""")
    fun balances(book: String = "personal", currency: String = "CNY"): Flow<List<Balance>>

    @Query("""SELECT p.account, MAX(e.bookDate,:start) AS day, SUM(p.minor) AS minor
        FROM posting p JOIN entry e ON p.entryId=e.id
        WHERE e.book=:book AND e.currency=:currency AND e.voided=0 AND p.role='ACCOUNT' AND e.bookDate<=:today
        GROUP BY p.account, MAX(e.bookDate,:start)""")
    fun changes(book: String, currency: String, start: String, today: String): Flow<List<AccountChange>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(choice: Choice)
}

internal suspend fun Choices.validate(request: Request) {
    suspend fun active(id: String) = requireNotNull(find(id)?.takeUnless { it.archived }).type
    val source = active(request.account)
    require(source.account)
    request.destination?.let {
        val target = active(it)
        require(target.account)
        if (request.kind == Kind.REPAYMENT) require(source == Group.ACCOUNT && target == Group.CREDIT)
    }
    request.category?.let {
        require(active(it) == if (request.kind == Kind.INCOME) Group.INCOME else Group.EXPENSE)
    }
}
