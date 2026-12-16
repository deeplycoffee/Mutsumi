package io.github.deeplycoffee.mutsumi.ui

import android.content.Intent
import android.provider.Settings as SystemSettings
import android.service.notification.NotificationListenerService
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.deeplycoffee.mutsumi.R
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.MainActivity
import io.github.deeplycoffee.mutsumi.capture.*
import io.github.deeplycoffee.mutsumi.data.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
internal fun MenuLine(label: String, value: String, icon: Int, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = colors.primary)
        Spacer(Modifier.width(12.dp))
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f || value.length > 8) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(label)
                Text(value, style = MaterialTheme.typography.labelMedium,color = colors.onSurfaceVariant)
            }
        } else {
            Text(label,Modifier.weight(1f))
            Text(value,style = MaterialTheme.typography.bodyMedium,color = colors.primary)
        }
        Text("  ›", color = colors.primary)
    }
}

@Composable
internal fun SectionLabel(title: String) {
    val colors = MaterialTheme.colorScheme
    Text(title, Modifier.padding(vertical = 8.dp).fillMaxWidth().background(colors.primaryContainer, CircleShape)
        .padding(horizontal = 14.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium,
        color = colors.onPrimaryContainer)
}

@Composable
internal fun Automation(model: BookModel, back: () -> Unit) {
    var records by rememberSaveable { mutableStateOf(false) }
    if (records) {
        androidx.activity.compose.BackHandler { records = false }
        InboxPage(model, false, "权限管理") { records = false }
        return
    }
    androidx.activity.compose.BackHandler(onBack = back)
    val settings = model.capture
    val context = LocalContext.current
    val lifecycle = (context as MainActivity).lifecycle
    var granted by remember { mutableStateOf(settings.granted()) }
    var smsGranted by remember { mutableStateOf(settings.smsAccess()) }
    var sms by remember { mutableStateOf(settings.enabled(Source.Sms)) }
    val pageSources = listOf(Source.Receipt, Source.AlipayReceipt)
    val pages = remember { mutableStateMapOf<Source, Boolean>().apply {
        pageSources.forEach { put(it, settings.enabled(it)) }
    } }
    val receipt = pages.values.any { it }
    val pageConnected by ReceiptService.connected.collectAsState()
    var consent by remember { mutableStateOf<Source?>(null) }
    val allowSms = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { smsGranted = settings.smsAccess() }
    var enabled by remember { mutableStateOf(settings.enabled()) }
    var missing by remember { mutableStateOf(settings.missed()) }
    var message by remember { mutableStateOf<String?>(null) }
    var permission by remember { mutableStateOf(false) }
    var sample by remember { mutableStateOf<Source?>(null) }
    val connected by PaymentService.connected.collectAsState()
    val scope = rememberCoroutineScope()
    val rules by remember { model.rules.catch { message = "规则读取失败" } }.collectAsState(emptyList())
    val recent by remember { model.records(1, false).catch { message = "记录读取失败" } }.collectAsState(emptyList())
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = settings.granted()
                smsGranted = settings.smsAccess()
                missing = settings.missed()
                if (!granted) { settings.set(null, false); enabled = false }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SubHeader("设置", "权限管理", back)
        Column(Modifier.padding(horizontal = Margin)) {
            SectionLabel("通知使用权 · " + if (granted) "已授权" else "未授权")
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.padding(horizontal = 14.dp)) {
                    Option("识别支付提醒", when {
                        !granted -> "未授权 · 可照常手动记账"
                        !enabled -> "已授权 · 采集暂停"
                        connected -> "已连接 · 入账前由你确认"
                        else -> "服务未连接 · 可能漏记"
                    }, enabled && granted) {
                        if (it && !granted) permission = true
                        else { settings.set(null, it); enabled = it }
                    }
                }
            }
            if (granted) Row {
                TextButton({ permission = true }) { Text("管理授权") }
                if (!connected && enabled) TextButton({
                    NotificationListenerService.requestRebind(settings.component)
                }) { Text("重新连接") }
            }
            if (missing) TextButton({ settings.gap(false); missing = false }) {
                Text("有提醒未能保存，请用 ＋ 补记。知道了")
            }
            SectionLabel("最近识别    " + (recent.firstOrNull()?.let { stamp(it.received) } ?: "暂无记录"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({ records = true }, Modifier.weight(1f)) { Text("识别记录") }
                Button({ sample = Source.WeChat }, Modifier.weight(1f)) { Text("测试识别") }
            }
            SectionLabel("支付来源偏好")
            listOf(Source.WeChat, Source.Alipay, Source.Bank).forEach { source ->
                var on by remember { mutableStateOf(settings.enabled(source)) }
                MenuLine(if (source == Source.Bank) "招商银行 App 通知" else source.title, if (on) "先确认" else "关闭",
                    when (source) {
                        Source.WeChat -> R.drawable.ic_wechat
                        Source.Alipay -> R.drawable.ic_alipay
                        else -> R.drawable.ic_wallet
                    }) {
                    on = !on
                    settings.set(source, on)
                }
                HorizontalDivider()
            }
            SectionLabel("直接接收短信 · " + if (smsGranted) "已授权" else "未授权")
            Option("银行短信", if (!sms) "中国银行、招商银行、工商银行" else
                if (smsGranted) "接收新短信 · 不查历史" else "只匹配默认短信应用通知", sms) {
                settings.set(Source.Sms, it)
                sms = it
            }
            if (sms && !smsGranted) TextButton({ consent = Source.Sms }) { Text("可选 · 直接接收银行短信") }
            SectionLabel("实验 · 支付成功页")
            Text("无障碍服务连接后仍可能读不到商家。可保留浮窗，在待补全中核对。", style = MaterialTheme.typography.bodyMedium)
            pageSources.forEach { source ->
                val on = pages[source] == true
                Option(source.title, when {
                    on && pageConnected -> "已连接 · 保留付款通知浮窗"
                    on -> "等待系统无障碍授权"
                    else -> "可选 · 仅尝试提取商家和金额"
                }, on) {
                    if (it) consent = source else {
                        settings.set(source, false)
                        pages[source] = false
                    }
                }
            }
            if (receipt || pageConnected) TextButton({
                runCatching { context.startActivity(Intent(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onFailure { message = "请从系统无障碍设置中管理小睦账本" }
            }) { Text(if (pageConnected) "管理系统无障碍授权" else "连接支付成功页") }
            val reminder = model.reminder
            var remind by remember { mutableStateOf(reminder.enabled) }
            val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
            ) { allowed ->
                reminder.enabled = allowed
                remind = allowed
                if (!allowed) message = "系统提醒未开启，仍可在待确认中核对"
            }
            Option("逐笔提醒", if (remind && !reminder.available()) "系统已关闭提醒，请在系统设置中开启"
                else "仅提示有待办，锁屏隐藏详情", remind) {
                if (it && android.os.Build.VERSION.SDK_INT >= 33)
                    launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else { reminder.enabled = it; remind = it }
            }
            SectionLabel("商家分类")
            if (rules.isEmpty()) Text("确认时可记住分类，仅对后续提醒生效。", style = MaterialTheme.typography.bodyMedium)
            rules.forEach { rule ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (model.display.privateMode) "••••" else rule.merchant, Modifier.weight(1f))
                    Text(model.choices.find { it.id == rule.category }?.name ?: "未分类")
                    if (!model.display.privateMode && model.selection.personalCny) MerchantButton(model,rule.merchant)
                    TextButton({ scope.launch { runCatching { model.removeRule(rule) }.onFailure { message = "移除失败" } } }) { Text("移除") }
                }
            }
            val checks by ChannelCheck.results.collectAsState()
            if (checks.isNotEmpty()) {
                var expired by remember { mutableStateOf(ChannelCheck.expired()) }
                LaunchedEffect(checks) {
                    while (!ChannelCheck.expired()) kotlinx.coroutines.delay(1000)
                    expired = true
                }
                SectionLabel(if (expired) "检测已结束" else "检测中 · 5 分钟内有效")
                checks.forEach { (source, result) -> Text(source.title + " · " + result) }
                Text("检测状态仅留在内存，正常识别仍会生成待确认项。", style = MaterialTheme.typography.bodyMedium)
                TextButton({ ChannelCheck.finish() }) { Text("结束并清除") }
            } else if ((granted && enabled && connected) || (receipt && pageConnected)) {
                TextButton({
                    val sources = Source.entries.filter { it != Source.File && settings.enabled(it) && (if (it.isPage) pageConnected else enabled && granted && connected) }
                    if (sources.isEmpty()) message = "请先开启一个支付来源"
                    else { message = null; ChannelCheck.start(sources) }
                }) { Text("检测支付页与通知 · 5 分钟") }
            }
            message?.let { Text(it) }
            QuietCompanion(model)
            Spacer(Modifier.height(Section))
        }
    }
    consent?.let { source ->
        val bank = source == Source.Sms
        AlertDialog(onDismissRequest = { consent = null }, title = { Text(source.title) },
            text = { Text(if (bank) "此权限允许接收所有新短信。仅处理三家银行服务号的扣款格式，不保存短信、卡号或余额。拒绝时继续尝试短信通知。可在系统设置撤权。"
                else "系统无障碍服务可访问界面内容。仅处理已开启的支付应用，检查成功页标识后提取商家和金额。浮窗出现时尝试定位原支付窗口，不截图、不点击。此开关独立于通知，系统授权可随时撤回。") },
            confirmButton = { TextButton({
                consent = null
                if (bank) allowSms.launch(android.Manifest.permission.RECEIVE_SMS)
                else {
                    settings.set(source, true)
                    pages[source] = true
                    if (!pageConnected) runCatching { context.startActivity(Intent(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        .onFailure { message = "请从系统无障碍设置中管理小睦账本" }
                }
            }) { Text(if (!bank && pageConnected) "同意开启" else "前往授权") } }, dismissButton = { TextButton({ consent = null }) { Text("取消") } })
    }
    if (permission) AlertDialog(onDismissRequest = { permission = false },
        title = { Text("通知使用权") },
        text = { Text("系统授权允许读取所有通知。小睦账本只在本机检查你开启的来源，丢弃聊天与验证码，仅加密保存交易摘要。授权后请返回开启识别。可随时在系统撤权。") },
        confirmButton = { TextButton({
            permission = false
            runCatching { context.startActivity(Intent(SystemSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                .onFailure { message = "请在系统设置中搜索通知使用权" }
        }) { Text("前往系统设置") } },
        dismissButton = { TextButton({ permission = false }) { Text("取消") } })
    sample?.let { source ->
        val result = PaymentParser.parse(source, "demo", 1, source.title, "支付成功28.00元，商户：雨窗咖啡")
        AlertDialog(onDismissRequest = { sample = null }, title = { Text("测试识别") }, text = {
            Column {
                listOf(Source.WeChat, Source.Alipay, Source.Bank).forEach { item ->
                    TextButton({ sample = item }) { Text(if (item == source) "✓  " + item.title else item.title) }
                }
                Text(result?.let { "支出  " + yuan(it.minor!!, model.display.privateMode) } ?: "未匹配")
                Text("本机合成样例，仅测试模板，不入账。", style = MaterialTheme.typography.bodyMedium)
            }
        }, confirmButton = { TextButton({ sample = null }) { Text("完成") } })
    }
}
