package io.github.deeplycoffee.mutsumi.ui

import android.content.res.Resources
import android.graphics.*
import io.github.deeplycoffee.mutsumi.R
import androidx.core.graphics.createBitmap
import io.github.deeplycoffee.mutsumi.data.Album
import java.util.Locale

private val verses = listOf("十二个月，留在这一页。","风停在第一扇窗。","雪落得很轻。","枝头有了新绿。",
    "花影掠过车窗。","想把今天留久一点。","雨声里，有一段和弦。","蝉鸣比昨天更近。",
    "晚风吹过站台。","灯暗了，听见心跳。","月光落在琴弦上。","最后一个音，还没散。","这一年，辛苦了。")

// Frozen at preview time. No transaction descriptions, account names or unmasked values in hidden prints.
internal data class AlbumPrint(
    val year: Int, val page: Int, val art: Int?, val ink: Int, val currency: String,
    val period: String, val summary: String, val expense: String, val income: String,
    val amounts: List<String>, val surplus: String?, val peek: Boolean, val title: String = "小睦账本"
)

internal fun Album.print(page: Int, art: Int?, ink: Int, currency: String, period: String, hidden: Boolean, peek: Boolean = false): AlbumPrint {
    val leaf = months.getOrNull(page - 1)
    val entries = leaf?.count ?: count
    fun amount(value: Long) = if (entries == 0L) "—" else yuan(value,hidden,"")
    return AlbumPrint(months.first().month.year,page,art,ink,currency,period,
        if (entries == 0L) "无数据" else if (hidden) "金额已隐藏" else "共 $entries 笔",
        amount(leaf?.totals?.expense ?: expense),amount(leaf?.totals?.income ?: income),
        if (leaf != null) emptyList() else months.map { if (it.count == 0L) "—" else amount(it.totals.expense) },
        leaf?.let { amount(it.totals.surplus) },peek)
}

internal fun AlbumPrint.render(resources: Resources): Bitmap {
    val bitmap = createBitmap(900,1200)
    val canvas = Canvas(bitmap)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val pearl = Color.rgb(250,249,245)
    val gold = Color.rgb(244,211,155)
    val serif = Typeface.SERIF
    fun type(text: String,x: Int,y: Int,size: Int,color: Int,width: Int = 790,font: Typeface = Typeface.DEFAULT) {
        brush.color = color
        brush.textSize = size.toFloat()
        brush.typeface = font
        val length = brush.measureText(text)
        if (length > width) brush.textSize *= width / length
        canvas.drawText(text,x.toFloat(),y.toFloat(),brush)
    }
    canvas.drawColor(ink)
    painting(resources,art)?.let {
        canvas.drawBitmap(it,null,Rect(0,0,900,600),brush)
        brush.shader = LinearGradient(0f,330f,0f,600f,Color.TRANSPARENT,ink,Shader.TileMode.CLAMP)
        canvas.drawRect(0f,330f,900f,600f,brush)
        brush.shader = null
    }
    type("${title.toList().joinToString(" ")}    /    $year",56,84,27,pearl)
    type(if (page == 0) "$year" else "%02d".format(Locale.ROOT,page),48,269,134,pearl,390,serif)
    type(if (page == 0) "年 度 画 册" else "月 度 回 望",56,329,32,gold)
    type(verses[page],56,537,34,pearl)
    type(period,56,607,26,gold)
    type(summary,646,607,26,gold,202)
    brush.color = pearl
    canvas.drawRect(0f,656f,900f,1200f,brush)
    type("净支出  ·  $currency",56,735,28,ink)
    type("收入  ·  $currency",478,735,28,ink)
    type(expense,56,818,58,ink,365,serif)
    type(income,478,818,58,ink,365,serif)
    brush.color = ink
    canvas.drawLine(56f,868f,844f,868f,brush)
    if (page == 0) {
        type("每月净支出    /    —  无数据",56,921,25,ink)
        amounts.forEachIndexed { i, value ->
            val x = 56 + i % 3 * 268
            val y = 983 + i / 3 * 55
            type("%02d".format(Locale.ROOT,i+1),x,y,25,ink,40,serif)
            type(value,x+52,y,28,ink,195)
        }
    } else {
        type("本期结余  ·  $currency",56,952,28,ink)
        type(surplus.orEmpty(),56,1038,58,ink,490,serif)
        val signature = if (title == "墨提斯账本") "M O R T I S" else "M U T S U M I"
        type("$signature      /      $year     —     $page",56,1140,26,ink)
        if (peek) {
            val face = when (page % 4) {
                1 -> R.drawable.eyes_sleep
                2 -> R.drawable.eyes_watch
                3 -> R.drawable.eyes_wink
                else -> R.drawable.eyes_joy
            }
            for (id in listOfNotNull(R.drawable.peek, R.drawable.beret.takeIf { art == R.drawable.mortis }, face)) {
                val layer = resources.getDrawable(id,null)
                layer.setBounds(594,955,846,1095)
                layer.draw(canvas)
            }
        }
        canvas.drawLine(591f,1095f,850f,1095f,brush)
    }
    return bitmap
}
