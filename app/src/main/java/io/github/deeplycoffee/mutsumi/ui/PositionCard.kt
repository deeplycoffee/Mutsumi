package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.deeplycoffee.mutsumi.data.Position

@Composable
internal fun PositionCard(data: Position, currency: String) {
    var selected by remember(data) { mutableIntStateOf(5) }
    val points = data.trend.values.toList()
    val months = data.trend.keys.toList()
    Column(Modifier.padding(horizontal = Margin,vertical = 6.dp).fillMaxWidth()
        .background(Brush.linearGradient(listOf(sceneInk,sceneAccent)),MaterialTheme.shapes.extraLarge).padding(16.dp)) {
        Text(if (selected == 5) "当前净额  ·  $currency" else "${months[selected]} 期末净额  ·  $currency",color = Color.White)
        Text(funds(points[selected],false),style = AmountStyle.copy(fontSize = 28.sp),color = Color.White)
        Canvas(Modifier.fillMaxWidth().height(64.dp).pointerInput(data) {
            detectTapGestures { tap ->
                selected = (tap.x / size.width * points.size).toInt().coerceIn(points.indices)
            }
        }.padding(vertical = 8.dp)) {
            val low = points.min().toDouble()
            val range = (points.max().toDouble() - low).coerceAtLeast(1.0)
            val dots = points.mapIndexed { i,n ->
                Offset(size.width * (i+.5f)/6, if (points.min() == points.max()) size.height/2
                    else size.height * (1 - (n-low)/range).toFloat())
            }
            drawPoints(dots,PointMode.Polygon,Color.White.copy(.75f),2.dp.toPx(),StrokeCap.Round)
            dots.forEachIndexed { i,p -> drawCircle(if (selected == i) Amber else Color.White,
                if (selected == i) 5.dp.toPx() else 2.dp.toPx(),p) }
        }
        Row {
            months.forEachIndexed { i,month ->
                Box(Modifier.weight(1f).heightIn(min = 44.dp).clickable { selected = i },
                    contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text("${month.monthValue}月",color = if (selected == i) Amber else Color.White,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        HorizontalDivider(color = Color.White.copy(.2f))
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("账户余额" to data.assets,"信用卡欠款" to data.owed).forEach { (label,n) ->
                Column(Modifier.weight(1f)) {
                    Text(if (selected == 5) label else "当前$label",color = Color.White,style = MaterialTheme.typography.labelMedium)
                    Text(funds(n,false),color = Color.White,style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
