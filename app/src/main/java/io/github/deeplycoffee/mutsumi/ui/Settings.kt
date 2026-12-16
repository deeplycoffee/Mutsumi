package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import io.github.deeplycoffee.mutsumi.BookModel
import io.github.deeplycoffee.mutsumi.BookModel.HomeSection
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch

@Composable
internal fun Settings(model: BookModel) {
    val display = model.display
    val update = model::changeDisplay
    var appearance by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (appearance) {
        Appearance(model) { appearance = false }
        return
    }
    var automation by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (automation) {
        Automation(model) { automation = false }
        return
    }
    var manage by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (manage) {
        Catalog(model) { manage = false }
        return
    }
    var inbox by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Boolean?>(null) }
    inbox?.let { pending ->
        androidx.activity.compose.BackHandler { inbox = null }
        InboxPage(model, pending, "设置") { inbox = null }
        return
    }
    var payday by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (payday) PaydayDialog(model) { payday = false }
    var picking by remember { mutableStateOf(false) }
    if (picking) BookPicker(model) { picking = false }
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportState by remember { mutableStateOf("") }
    var lockTimeout by remember { mutableStateOf(model.appLockTimeout) }
    var lockMenu by remember { mutableStateOf(false) }
    val lockSetup = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            model.changeAppLock(true)
            exportState = "应用锁已开启，离开小睦后需通过系统设备凭据验证。"
        } else exportState = "未完成设备验证，应用锁保持关闭。"
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            exportState = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { model.exportCsv(it) }
                    ?: error("无法写入所选文件")
                "CSV 已导出。文件为明文，请妥善保存。"
            }.getOrElse { "导出失败，请更换位置后重试。" }
        }
    }
    var passwordAction by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var passwordConfirm by remember { mutableStateOf("") }
    var restorePreview by remember { mutableStateOf(false) }
    var backupSummary by remember { mutableStateOf("") }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch {
            exportState = runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    model.exportBackup(password.toCharArray(),it)
                } ?: error("无法写入所选文件")
                "加密备份已保存。请牢记备份密码。"
            }.getOrElse { "备份失败，请更换位置后重试。" }
            password = ""
            passwordConfirm = ""
        } else { password = ""; passwordConfirm = "" }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            exportState = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    val preview = model.stageRestore(it,password.toCharArray())
                    backupSummary = "备份时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(preview.createdAt))}\n数据版本：Room v${preview.databaseVersion}\n账簿：${preview.books} 本 · 有效流水：${preview.rows} 笔\n净支出：${preview.expenses}"
                } ?: error("无法读取备份文件")
                restorePreview = true
                "备份通过密码和文件结构验证；当前账本尚未更改。"
            }.getOrElse { "备份无效、损坏或密码错误，当前账本未更改。" }
            password = ""
            passwordConfirm = ""
        } else { password = ""; passwordConfirm = "" }
    }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        BookHeader("设置") { TextButton({ automation = true }) { Text("权限管理") } }
        val art = currentArt(display,java.time.LocalDate.now().monthValue)
        if (art != null) {
            Cover(true,compact = true,imageId = art) {
                Column(Modifier.padding(Margin)) {
                    Text(display.title, style = MaterialTheme.typography.titleLarge, color = Color.White)
                    CoverFlourish()
                }
            }
        }
        Column(Modifier.padding(horizontal = Margin,vertical = 10.dp)) {
            MenuLine("主题与陪伴", if (display.randomTheme) "随机" else themeLabel(display.style), io.github.deeplycoffee.mutsumi.R.drawable.ic_style) { appearance = true }
            HorizontalDivider(thickness = .5.dp)
            WeatherEntry(display,update)
            HorizontalDivider()
            var layout by remember { mutableStateOf(false) }
            MenuLine("首页布局","自定义",io.github.deeplycoffee.mutsumi.R.drawable.ic_ledgers) { layout = true }
            if (layout) AlertDialog(onDismissRequest = { layout = false },title = { Text("首页布局") }, text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("仅影响总览。天气需要先在天气陪伴选择城市或手动设置。",style = MaterialTheme.typography.bodyMedium)
                    HomeSection.entries.forEach { section ->
                        Row(Modifier.fillMaxWidth().toggleable(value = model.shows(section),role = Role.Switch,
                            onValueChange = { model.show(section,it) }).heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(section.label,Modifier.weight(1f))
                            Switch(model.shows(section),null)
                        }
                    }
                }
            },confirmButton = { TextButton({ layout = false }) { Text("完成") } })
            HorizontalDivider(thickness = .5.dp)
            Option("隐私模式", "隐藏金额并限制截屏", display.privateMode) { update(display.copy(privateMode = it)) }
            SettingsTitle("记账与核对")
            MenuLine("自动记账", "权限与来源",
                io.github.deeplycoffee.mutsumi.R.drawable.ic_capture) { automation = true }
            HorizontalDivider()
            if (model.selection.personalCny) {
                val count by remember { model.pending.catch { emit(0) } }.collectAsState(0)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp),verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable { inbox = true },
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(androidx.compose.ui.res.painterResource(io.github.deeplycoffee.mutsumi.R.drawable.ic_book),
                            null,tint = colors.primary)
                        Text("待确认",Modifier.padding(horizontal = 12.dp))
                        if (count > 0 && !display.privateMode) Text(count.toString(),
                            Modifier.background(Amber.copy(alpha = .24f),CircleShape).padding(horizontal = 10.dp,vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton({ inbox = false }) { Text("识别记录") }
                }
                HorizontalDivider(thickness = .5.dp)
                BillImport(model)
            } else {
                TextButton({ model.selectBook(io.github.deeplycoffee.mutsumi.data.BookScope()) }) {
                    Text("返回个人 CNY 查看待确认与文件对账")
                }
            }
            SettingsTitle("我的账本")
            MenuLine("账户与分类", "管理", io.github.deeplycoffee.mutsumi.R.drawable.ic_wallet) { manage = true }
            if (!display.privateMode) MenuLine("账本与币种", model.selection.currency,
                io.github.deeplycoffee.mutsumi.R.drawable.ic_ledgers) { picking = true }
            MenuLine("发薪日与账期", "每月 ${model.calendar.payday} 日", io.github.deeplycoffee.mutsumi.R.drawable.ic_payday) { payday = true }
            SettingsTitle("隐私与安全")
            Text("本机加密存储",style = MaterialTheme.typography.labelMedium,color = colors.onSurfaceVariant)
            Option("应用锁", "使用手机锁屏密码验证；离开应用后自动锁定", model.appLockEnabled) { enabled ->
                if (!enabled) {
                    model.changeAppLock(false)
                    exportState = "应用锁已关闭。"
                } else {
                    val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
                    if (keyguard?.isDeviceSecure == true) {
                        keyguard.createConfirmDeviceCredentialIntent("验证设备身份", "为小睦账本开启应用锁")
                            ?.let(lockSetup::launch)
                            ?: run { exportState = "系统无法启动设备凭据验证。" }
                    } else exportState = "请先在手机系统设置中设置锁屏密码，再开启应用锁。"
                }
            }
            if (model.appLockEnabled) Box {
                TextButton({ lockMenu = true }) {
                    Text("自动锁定 · " + when(lockTimeout) {
                        0L -> "立即"
                        30_000L -> "30 秒"
                        60_000L -> "1 分钟"
                        else -> "5 分钟"
                    })
                }
                DropdownMenu(lockMenu,{ lockMenu = false }) {
                    listOf(0L to "立即",30_000L to "30 秒",60_000L to "1 分钟",300_000L to "5 分钟").forEach { (duration,label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            model.setAppLockTimeout(duration)
                            lockTimeout = duration
                            lockMenu = false
                        })
                    }
                }
            }
            Option("桌面隐藏金额", "隐私模式或应用锁开启时始终隐藏", display.hideWidget) {
                update(display.copy(hideWidget = it))
            }
            SettingsTitle("本机数据")
            MenuLine("导出流水 CSV", "明文 · 有效流水", io.github.deeplycoffee.mutsumi.R.drawable.ic_ledgers) {
                csv.launch("小睦账本-流水.csv")
            }
            MenuLine("创建加密备份", "备份密码独立于设备", io.github.deeplycoffee.mutsumi.R.drawable.ic_ledgers) {
                passwordAction = "backup"
            }
            MenuLine("验证与恢复备份", "先预览，再确认", io.github.deeplycoffee.mutsumi.R.drawable.ic_ledgers) {
                passwordAction = "restore"
            }
            if (exportState.isNotEmpty()) Text(exportState,style = MaterialTheme.typography.bodyMedium)
            SettingsTitle("显示模式")
            Row(Modifier.fillMaxWidth().selectableGroup().clip(CircleShape).background(colors.primaryContainer)) {
                listOf(null to "系统", false to "浅色", true to "深色").forEach { (dark, label) ->
                    val active = display.dark == dark
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp)
                            .background(if (active) colors.primary else colors.primaryContainer, CircleShape)
                            .selectable(active, role = Role.RadioButton) { update(display.copy(dark = dark)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (active) colors.onPrimary else colors.onPrimaryContainer)
                    }
                }
            }
            QuietCompanion(model)
            Spacer(Modifier.height(Section))
        }
    }
    passwordAction?.let { action ->
        AlertDialog(onDismissRequest = { passwordAction = null; password = ""; passwordConfirm = "" },
            title = { Text(if (action == "backup") "加密备份" else "验证备份") },
            text = {
                Column {
                    OutlinedTextField(password,{ if (it.length <= 128) password = it },
                        label = { Text("备份密码（至少 10 个字符）") },singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                    if (action == "backup") OutlinedTextField(passwordConfirm,{ if (it.length <= 128) passwordConfirm = it },
                        label = { Text("再次输入备份密码") },singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                    Text(if (action == "backup") "文件可在其他设备用此密码解开，请妥善保存。" else "验证不会覆盖或修改当前账本。")
                }
            },
            dismissButton = { TextButton({ passwordAction = null; password = ""; passwordConfirm = "" }) { Text("取消") } },
            confirmButton = { Button({
                val next = passwordAction
                passwordAction = null
                if (next == "backup") backup.launch("小睦账本-备份-${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(java.util.Date())}.mutsu")
                else restore.launch(arrayOf("application/octet-stream","application/zip","*/*"))
            },enabled = password.length >= 10 && (action != "backup" || password == passwordConfirm)) { Text(if (action == "backup") "选择保存位置" else "选择文件") } })
    }
    if (restorePreview) AlertDialog(
        onDismissRequest = { restorePreview = false; scope.launch { model.cancelRestore() } },
        title = { Text("确认恢复整本账簿？") },
        text = { Text("$backupSummary\n\n恢复模式：整库替换，不与本机数据合并。下一次启动时应用；当前数据库、密钥和偏好会先保留回退副本。") },
        dismissButton = { TextButton({ restorePreview = false; scope.launch { model.cancelRestore() } }) { Text("暂不恢复") } },
        confirmButton = { Button({
            restorePreview = false
            scope.launch {
                exportState = runCatching {
                    model.confirmRestore()
                    "已确认恢复。完全关闭并重新打开小睦以应用备份。"
                }.getOrElse {
                    model.cancelRestore()
                    "无法确认恢复；当前账本未更改。"
                }
            }
        }) { Text("确认替换") } }
    )
}

@Composable
internal fun Option(title: String, hint: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingsTitle(label: String) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp,bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label,style = MaterialTheme.typography.labelLarge,color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.weight(1f).padding(start = 14.dp))
    }
}
