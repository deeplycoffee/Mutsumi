package io.github.deeplycoffee.mutsumi.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.data.*
import io.github.deeplycoffee.mutsumi.ledger.Money
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

private val modes = mapOf(BillMode.REMIND to "到期提醒",BillMode.AUTO to "自动记账",BillMode.MATCH to "等待扣款")

@Composable
internal fun BillPage(model: BookModel, parent: String, close: () -> Unit) {
    BackHandler(onBack = close)
    if (model.display.privateMode) return
    val bills by remember(model.selection) { model.bills(model.selection) }.collectAsState(emptyList())
    val today = LocalDate.now()
    var adding by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Recurring?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun change(item: Recurring, action: BillAction?, amount: Long) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                model.changeBill(item,action,amount)
                selected = null
                adding = false
                error = ""
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e.message == "same-day") "当天有同额流水，请先核对。已记过可跳过本期。" else "操作失败，请检查日期、账户与分类"
            } finally { busy = false }
        }
    }
    Column {
        SubHeader(parent,"周期账单",close) {
            TextButton({ error = ""; adding = true }) { Text("新增") }
        }
        LazyColumn(contentPadding = PaddingValues(Margin),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(sceneInk,sceneAccent)),
                    MaterialTheme.shapes.extraLarge)) {
                    Canvas(Modifier.matchParentSize()) {
                        val center = Offset(size.width * .85f,size.height * .32f)
                        repeat(5) { drawCircle(Amber.copy(alpha = .32f), (10 + it * 5).dp.toPx(), center, style = Stroke(1.dp.toPx())) }
                        drawCircle(Amber,4.dp.toPx(),center)
                    }
                    Column(Modifier.padding(20.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(model.bookName + "   /   " + model.selection.currency,color = Amber)
                        val first = bills.firstOrNull()
                        Text(when {
                            first == null -> "从房租或月卡开始"
                            first.date <= today -> "到期待处理  ·  ${bills.count { it.date <= today }} 笔"
                            else -> "下次  ·  ${first.due}"
                        },color = Color.White,style = MaterialTheme.typography.titleLarge)
                        Text("本期未记的固定支出会先从日均可用中预留。",color = Color.White,style = MaterialTheme.typography.bodyMedium)
                        if (first == null) Button({ adding = true },colors = ButtonDefaults.buttonColors(Amber,sceneInk)) {
                            Text("添加第一笔")
                        }
                    }
                }
            }
            items(bills,key = { it.id }) { bill ->
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface,MaterialTheme.shapes.large)
                    .clickable { error = ""; selected = bill }.padding(16.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text((if (bill.date <= today) "待处理  ·  " else "") + bill.due + "   /   " + modes[bill.mode],
                        color = MaterialTheme.colorScheme.primary,style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(bill.title,Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
                        Text((if (bill.income) "+" else "−") + funds(bill.minor,false),style = MaterialTheme.typography.titleMedium)
                    }
                    val account = model.choices.find { it.id == bill.account }?.name.orEmpty()
                    Text((if (bill.anchor == 0) "每 30 天" else "每月 ${bill.anchor} 日") + "  ·  $account  ›",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            item { QuietCompanion(model) }
            item { Text("系统提醒每天最多一次。后台受限时，打开小睦会补查。点账单可处理或停止。",style = MaterialTheme.typography.bodyMedium) }
        }
    }
    if (adding) BillEditor(model,busy,error,{ adding = false }) { change(it,null,it.minor) }
    selected?.let { item ->
        var input by remember(item) { mutableStateOf(Money(item.minor,item.currency).decimal()) }
        val amount = runCatching { Money.parse(input,item.currency).minor }.getOrNull()
        val due = item.date <= today
        var stop by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { if (!busy) selected = null },
            title = { Text(if (stop) "停止这项计划？" else item.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(if (stop) "已记流水保留，之后不再生成。" else "本次 ${item.due}  ·  下次 ${item.next().due}")
                    if (!stop && due) {
                        AmountInput(input) { input = it }
                        TextButton({ change(item,BillAction.SKIP,item.minor) },enabled = !busy) { Text("跳过本期") }
                    }
                    if (!stop) TextButton({ stop = true },enabled = !busy) { Text("停止计划") }
                    if (error.isNotEmpty()) Text(error,color = MaterialTheme.colorScheme.error)
                }
            },dismissButton = { TextButton({ selected = null },enabled = !busy) { Text("关闭") } },
            confirmButton = {
                if (stop) TextButton({ change(item,BillAction.STOP,item.minor) },enabled = !busy) { Text("确认停止") }
                else if (due) Button({ change(item,BillAction.POST,requireNotNull(amount)) },enabled = amount != null && !busy) { Text("记入本期") }
            })
    }
}

@Composable
private fun AmountInput(value: String, update: (String) -> Unit) {
    OutlinedTextField(value,{ if (it.length <= 20) update(it) },singleLine = true,label = { Text("金额") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

@Composable
private fun BillEditor(model: BookModel, busy: Boolean, error: String, cancel: () -> Unit, save: (Recurring) -> Unit) {
    val scope = model.selection
    var title by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var day by remember { mutableStateOf(LocalDate.now()) }
    var monthly by remember { mutableStateOf(true) }
    var income by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf("bank") }
    var category by remember { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf(BillMode.REMIND) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val amount = runCatching { Money.parse(input,scope.currency).minor }.getOrNull()
    val accounts = model.choices.filter { it.type.account && !it.archived }
    val options = modes.filterKeys { it != BillMode.MATCH || scope.personalCny && !income && account in setOf("bank","wechat","alipay") }
    AlertDialog(onDismissRequest = { if (!busy) cancel() },title = { Text("新增周期账单") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(title,{ if (it.length <= 60) title = it },label = { Text("名称或商家全称") },singleLine = true)
                AmountInput(input) { input = it }
                Row {
                    FilterChip(!income,{ income = false; category = null },{ Text("支出") })
                    Spacer(Modifier.width(10.dp))
                    FilterChip(income,{ income = true; category = null; mode = BillMode.REMIND },{ Text("收入") })
                }
                HistoryPicker("账户",accounts.find { it.id == account }?.name ?: "请选择",accounts.map { it.name to it.id }) {
                    account = requireNotNull(it)
                    if (mode == BillMode.MATCH) mode = BillMode.REMIND
                }
                ExpensePicker(model,category,income) { category = it }
                DateButton(day,"首次 · $day") { day = it }
                HistoryPicker("重复",if (monthly) "每月" else "每 30 天",listOf("每月" to "month","每 30 天" to "days")) { monthly = it == "month" }
                HistoryPicker("处理",modes.getValue(mode),options.map { it.value to it.key.name }) { mode = BillMode.valueOf(requireNotNull(it)) }
                Text(when (mode) {
                    BillMode.AUTO -> "到期直接入账，今天到期会立即记入。"
                    BillMode.REMIND -> "到期后确认实际金额再入账。"
                    BillMode.MATCH -> "按同日、同额、同渠道和商家全称匹配，缺少信息时手动核对。"
                },style = MaterialTheme.typography.bodyMedium)
                if (day < LocalDate.now()) Text("请选择今天或以后的日期")
                if (error.isNotEmpty()) Text(error,color = MaterialTheme.colorScheme.error)
            }
        },dismissButton = { TextButton(cancel,enabled = !busy) { Text("取消") } },confirmButton = {
            Button({
                if (android.os.Build.VERSION.SDK_INT >= 33 && mode != BillMode.AUTO)
                    request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                save(Recurring(UUID.randomUUID().toString(),scope.book,scope.currency,title.trim(),requireNotNull(amount),
                    account,category,income,mode,if (monthly) day.dayOfMonth else 0,day.toString()))
            },enabled = !busy && title.isNotBlank() && amount != null && day >= LocalDate.now() && accounts.any { it.id == account }) { Text("保存") }
        })
}
