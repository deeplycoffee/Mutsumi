package io.github.deeplycoffee.mutsumi.data

import androidx.room.withTransaction
import io.github.deeplycoffee.mutsumi.capture.Source
import io.github.deeplycoffee.mutsumi.ledger.Money
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

data class ExpenseSample(val minor: Long, val category: String, val createdAt: Long,
    val zoneId: String, val source: Source?)

data class Shortcut(val choice: Choice, val reason: String?)

fun Candidate.quickAccount(choices: List<Choice>): Choice? {
    if (state != "待确认" || refund || income || minor == null || batch != null || source == Source.File) return null
    return choices.find { it.id == source.account && it.type.account && !it.archived }
}

// Only rank choices. Amount and time are never evidence for a merchant or an automatic posting.
fun Candidate.shortcuts(choices: List<Choice>, samples: List<ExpenseSample>): List<Shortcut> {
    val active = choices.filter { it.type == Group.EXPENSE && !it.archived }
    val hour = localTime.hour
    val scores = mutableMapOf<String, Int>()
    val repeated = mutableMapOf<String, Int>()
    for (sample in samples) {
        val delta = abs(Instant.ofEpochMilli(sample.createdAt).atZone(ZoneId.of(sample.zoneId)).hour - hour)
        val sameSource = sample.source == source
        val sameAmount = sample.minor == minor && sameSource
        val points = 1 + (if (sameSource) 2 else 0) + (if (sameAmount) 5 else 0) +
            (if (delta <= 1 || delta == 23) 1 else 0)
        scores[sample.category] = (scores[sample.category] ?: 0) + points
        if (sameAmount) repeated[sample.category] = (repeated[sample.category] ?: 0) + 1
    }
    return active.sortedWith(compareByDescending<Choice> { it.id == category }
        .thenByDescending { scores[it.id] ?: 0 }).take(3).map {
        val reason = when {
            it.id == category && merchant != null -> "商家建议"
            (repeated[it.id] ?: 0) >= 2 -> "同额常用"
            else -> null
        }
        Shortcut(it, reason)
    }
}

suspend fun BookDatabase.quickPost(row: Candidate, category: String): Candidate? = withTransaction {
    val choices = choices().observe().first()
    val account = row.quickAccount(choices) ?: return@withTransaction null
    if (choices.none { it.id == category && it.type == Group.EXPENSE && !it.archived }) return@withTransaction null
    if (inbox().collision(row.id).first()) return@withTransaction null
    // resolve compares the whole candidate and rechecks matching entries with an empty comparison list.
    if (!resolve(row, Money(requireNotNull(row.minor), "CNY"), account.id, category, false)) return@withTransaction null
    inbox().find(row.id)
}

// Null category means an explicit ignore. A failed comparison must roll back the whole selection.
suspend fun BookDatabase.reviewBatch(rows: List<Candidate>, category: String?): List<Candidate> = withTransaction {
    require(rows.size in 1..30 && rows.distinctBy { it.id }.size == rows.size)
    val choices = choices().observe().first()
    rows.map { row ->
        require(row.quickAccount(choices) != null)
        if (category != null) checkNotNull(quickPost(row, category))
        else {
            check(resolve(row, null, "", null, false))
            checkNotNull(inbox().find(row.id))
        }
    }
}

suspend fun BookDatabase.undoReviews(rows: List<Candidate>) = withTransaction {
    rows.asReversed().forEach { check(undo(it)) }
}
