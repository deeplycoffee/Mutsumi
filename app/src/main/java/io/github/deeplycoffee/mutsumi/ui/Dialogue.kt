package io.github.deeplycoffee.mutsumi.ui

import io.github.deeplycoffee.mutsumi.Display
import io.github.deeplycoffee.mutsumi.ui.Pose.*
import java.time.LocalDateTime

internal enum class Scene { HISTORY, HOME, REPORT, ENTRY, REVIEW, DONE }

internal data class LineReading(val text: String, val pose: Pose)

internal fun List<LineReading>.nextReading(last: LineReading?): LineReading =
    filter { it.text != last?.text && it.pose != last?.pose }.randomOrNull() ?: random()

internal fun readings(d: Display, now: LocalDateTime, scene: Scene, expense: Long? = null,
                      remaining: Long? = null, saved: Boolean = false) = buildList {
    fun say(daily: String, stage: String, vararg poses: Pose) {
        for (pose in poses) add(LineReading(if (d.stage) stage else daily, pose))
    }
    if (!d.privateMode) {
        if (saved && d.company == 3) say("嗯，刚才那笔记好了。", "记好了。漂亮的收尾！", CHEER)
        if (expense != null && expense < 0) say("今天的退款比支出多。", "今天退款反超支出了。", CHECK, THINK)
        when {
            remaining == null -> Unit
            remaining < 0 -> say("本期已超预算。一起看看吧。", "本期超预算了。先看看明细？", CHECK, WATCH)
            remaining == 0L -> say("本期预算刚好用完了。", "本期额度用完了。先歇一幕？", THINK, WATCH)
            else -> say("本期还有余量。慢慢安排。", "预算还有余地，留给哪一幕？", WATCH, CHECK)
        }
        if (d.company == 3 && d.weather.startsWith("${now.toLocalDate()}|")) {
            val place = d.city.ifBlank { "今天" }
            when (d.weather.substringAfter('|')) {
                "雨" -> say("$place 有雨。伞，要一起撑吗？", "$place 下雨了。伞下给你留了位置。", HUG, WATCH)
                "雪" -> say("$place 下雪了。脚步声好轻。", "$place 下雪啦。像散场的纸花。", WATCH, MUSIC)
                "阴" -> say("$place 阴天。听一段低音吧。", "$place 阴天。正好试试暗场。", MUSIC)
                "晴" -> say("$place 天晴了。去看看菜园？", "$place 放晴了。帽檐借你挡挡光？", HUG, WATCH)
            }
        }
    }
    when (now.hour) {
        in 5..10 -> say("早。今天也慢慢来。", "早安。今天的开场，交给我吧。", WATCH, HUG)
        in 11..13 -> say("午饭吃了吗？我带了黄瓜。", "午休时间。她也要一起坐。", HUG)
        in 14..17 -> say("下午好。要听首歌吗？", "下午场，只给你留了座。", MUSIC, WATCH)
        in 18..21 -> say("晚上好。今天辛苦啦。", "晚上好。要看今晚的彩排吗？", WATCH, MUSIC)
        else -> say("夜深了。早点休息吧。", "嘘，今晚就到这里吧。", REST, THINK)
    }
    if (!d.privateMode) when (scene) {
        Scene.HOME -> say("回来了。今天过得好吗？", "等你很久啦，主角。", WATCH, HUG)
        Scene.HISTORY -> say("这一页，我陪你翻。", "这一页，让我仔细瞧瞧。", CHECK)
        Scene.REPORT -> say("把每天连起来，像一段旋律。", "曲线起伏，像不像一场演出？", MUSIC, CHECK)
        Scene.ENTRY -> say("先写金额。其他的，慢慢想。", "先报个数，剩下的慢慢来。", THINK, CHECK)
        Scene.REVIEW -> say("别急。一起对一下金额。", "让我看看，有没有重复登场的？", CHECK)
        Scene.DONE -> say("核对完了。歇一会儿吧。", "全部核对完毕，谢幕！", CHEER)
    }
    say("刚学了一小段。想听吗？", "面具后面，猜猜是什么表情？", MUSIC)
    say("黄瓜长大了一点点。", "她说，今天也要陪你。", HUG)
    say("……我在听。", "嘘。听，有没有听见？", THINK)
    say("茶还热着。要一杯吗？", "哼，别忘了给我留块点心。", PAUSE)
    if (now.hour !in 7..20) say("再靠一会儿……就一会儿。", "闭幕了。借我靠一下。", REST)
}

internal fun greeting(d: Display, now: LocalDateTime, expense: Long?, remaining: Long?, saved: Boolean) =
    readings(d, now, Scene.HISTORY, expense, remaining, saved).first().text
