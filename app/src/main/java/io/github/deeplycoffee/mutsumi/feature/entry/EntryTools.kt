package io.github.deeplycoffee.mutsumi.feature.entry

import android.os.Build
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import io.github.deeplycoffee.mutsumi.R
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.capture.ReceiptOcr
import io.github.deeplycoffee.mutsumi.data.QuickTemplate
import io.github.deeplycoffee.mutsumi.ledger.Kind
import io.github.deeplycoffee.mutsumi.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryTools(model: BookModel, close: () -> Unit) {
    val context = LocalContext.current
    var image by remember { mutableStateOf(model.shared?.image) }
    var text by remember { mutableStateOf(model.shared?.text.orEmpty()) }
    var status by remember { mutableStateOf("") }
    var reading by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    val voice = remember {
        LocalVoice {
            listening = false
            if (it != null) { image = null; text = it; status = "" }
            else status = "未获得离线语音结果，请改用文字"
        }
    }
    DisposableEffect(voice) { onDispose { voice.stop() } }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) { listening = true; voice.start(context) } else status = "未授权麦克风，可直接输入"
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        if (it != null) image = it
    }
    LaunchedEffect(image) {
        val uri = image ?: return@LaunchedEffect
        text = ""
        reading = true
        status = "本机识别中…"
        try {
            text = withContext(Dispatchers.IO) { ReceiptOcr.read(context, uri) }
            status = if (text.isBlank()) "未识别到文字，请手动输入" else "仅本次读取，请核对识别结果"
        } catch (_: Exception) { status = "无法读取截图，可改用文字" }
        finally { reading = false }
    }
    val input = remember(text, image) { quickInput(text, screenshot = image != null) }
    val rules by remember { model.rules.catch { status = "规则读取失败" } }.collectAsState(emptyList())
    ModalBottomSheet(onDismissRequest = close, containerColor = MaterialTheme.colorScheme.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Margin).imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (model.display.artwork) {
                Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(CoverInk)) {
                    Image(painterResource(R.drawable.rain), null, Modifier.matchParentSize(),
                        alignment = Alignment.CenterEnd, contentScale = ContentScale.Crop)
                    Column(Modifier.fillMaxWidth().background(Brush.horizontalGradient(
                        listOf(CoverInk, CoverInk.copy(alpha = .68f), Color.Transparent))).padding(16.dp)) {
                        Text("导入与补记", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.size(34.dp, 2.dp).background(Amber))
                        Spacer(Modifier.height(8.dp))
                        Text("本机识别  ·  确认后入账", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else Text("导入与补记", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton({ picker.launch("image/*") }, Modifier.weight(1f), enabled = !reading && !listening) { Text("选择截图") }
                OutlinedButton({
                    if (listening) { voice.stop(); listening = false }
                    else if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
                        mic.launch(android.Manifest.permission.RECORD_AUDIO)
                    else status = "设备没有可用的本机语音服务，请直接输入"
                }, Modifier.weight(1f), enabled = !reading) { Text(if (listening) "停止聆听" else "离线语音") }
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(text, { text = it.take(4096); status = "" }, Modifier.fillMaxWidth(),
                enabled = !reading, maxLines = 3, label = { Text("一句话或识别文字") },
                placeholder = { Text("昨天支付宝打车 36") })
            if (text.isNotBlank()) {
                val draft = input.draft
                val rule = rules.find { it.merchant == draft.note }?.category.takeIf { draft.kind == Kind.EXPENSE }
                val category = rule ?: draft.category
                val account = model.choices.find { it.id == draft.account }?.name ?: "现金"
                val label = model.choices.find { it.id == category }?.name ?: "未分类"
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("${draft.date} · ${modes[draft.kind]} · $account · $label", style = MaterialTheme.typography.bodyMedium)
                        if (draft.note.isNotBlank() && draft.note != text) Text(draft.note, maxLines = 2)
                        val single = input.amounts.singleOrNull()
                        if (single != null) Text("¥ $single", style = AmountStyle, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        input.warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        input.amounts.take(8).ifEmpty { listOf("") }.forEach { value ->
                            Button({ model.applyInput(draft.copy(category = category), value); close() },
                                Modifier.fillMaxWidth()) { Text(if (value.isEmpty()) "去手动补全" else if (single != null) "填入草稿" else "¥$value  ·  填入草稿") }
                        }
                    }
                }
            }
            BillImport(model, model.shared?.bill)
            Templates(model, close)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Templates(model: BookModel, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var fixed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val templates by remember { model.templates.catch { status = "无法读取模板" } }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    fun change(item: QuickTemplate, remove: Boolean) {
        scope.launch {
            status = runCatching { model.changeTemplate(item, remove) }
                .fold({ if (remove) "已移除" else "已保存" }, { "操作失败" })
        }
    }
    var adding by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("常用模板", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (!model.draft.kind.movesFunds) TextButton({ adding = !adding }) { Text(if (adding) "收起" else "＋ 新建") }
    }
    if (templates.isEmpty() && !adding) Text("先选好账户和分类，再将草稿保存为模板。", style = MaterialTheme.typography.bodyMedium)
    templates.forEach { item ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({
                if (model.choices.none { it.id == item.account && !it.archived } ||
                    item.category != null && model.choices.none { it.id == item.category && !it.archived }) {
                    status = "模板的账户或分类已归档，请先恢复"
                    return@TextButton
                }
                model.applyInput(Draft(if (item.income) Kind.INCOME else Kind.EXPENSE,
                    item.account, category = item.category), item.amount)
                close()
            }, Modifier.weight(1f)) { Text(item.name + "  ·  " + item.amount.ifEmpty { "自填金额" }) }
            TextButton({ change(item, true) }) { Text("移除") }
        }
    }
    val draft = model.draft
    if (status.isNotEmpty()) Text(status)
    if (!adding || draft.kind.movesFunds) return
    Text("用当前草稿的收支类型、账户和分类创建模板", style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(name, { name = it.take(16) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("新模板名称") })
    if (model.amount.isNotBlank()) Option("固定金额", model.amount, fixed) { fixed = it }
    OutlinedButton({
        runCatching { QuickTemplate(name.trim(), draft.kind == Kind.INCOME, draft.account, draft.category,
            if (fixed) model.amount else "") }.onSuccess { change(it, false) }.onFailure { status = "请检查草稿金额" }
    }, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && templates.none { it.name == name.trim() }) {
        Text("保存为模板")
    }
}
