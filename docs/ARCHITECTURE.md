# 架构决策 001 · Android 首发

2026-12-12 · M01 设计决策。目标是让一人能维护整套应用，同时允许将来替换采集方式、接入其他平台。

## 工程边界

采用 Kotlin、Jetpack Compose、Material 3 基础组件与自定义主题。起步仅两个 Gradle 模块，单向依赖为 `:app → :ledger`。把最易出错的金额与记账规则放在纯 Kotlin/JVM 中，直接在电脑上跑测试。其余功能先按包组织，只有独立构建、按需下载或复用产生明确收益时再拆模块。

M05 由 feature/entry/Draft 组织草稿和金额校验，QuickFields 管理选择与弹窗，EntryPanel 沿用 AmountPad。BookModel 只在成功提交后更新最近付款账户 ID。ui/Catalog 按需订阅人民币账户余额，离开页面停止订阅。data/Choices 管理账户、信用卡和两套分类。LedgerWriter 在同一事务校验有效选项并交给 ledger/Ledger 生成分录。仍为两个模块，没有新增依赖。后续按账户或分类查历史用稳定 ID，显示名称从当前字典映射。

M07 使用 app 主源集 capture/PaymentService 接收通知，capture/Payment 负责来源及模板匹配。data/Inbox 持久化结构化候选和商家规则。BookModel 向 ui/Automation 和 ui/InboxPage 提供查询与确认入口。确认走 LedgerWriter，首页通过 Room 订阅待确认数。通知服务不持有页面，不轮询。保留独立 debug 探针。Room v5，无新增依赖或模块。

M08 的 data/Reconcile.kt 在 Room v6 事务中处理事件映射、重复对照、撤回及退款关联。data/Inbox.kt 负责查询和结构化决策记录。ui/Reconciliation.kt 承载对照卡与退款选择。capture/Reminder.kt 仅发通用提示，点击通过 MainActivity 把待办置顶，保留未完成的快记草稿。没有后台直接入账或新增外部依赖。

M06 将历史查询放在 data/History.kt 与 Room 的 HistoryDao；40 笔分页、日汇总与月份标记在同一数据库事务读取，查询按日期、时间与 ID 稳定排序。ui/HistoryPage 将列表、周历、月历和组合筛选保持为同一 HistoryFilter，ui/EntriesPage 继续放置交易行和封面组件。撤销与恢复由 LedgerWriter 原子改写 entry.voided，posting 永不删除；月报、余额、退款校验都排除已撤销记录。Room 升至 v4，只新增默认 false 的状态列并保存 v3 加密快照；没有新模块、依赖或后台常驻任务。

M04 的 ui/OverviewPage 按所选年月和明细类型订阅 BookModel.report。data/Months 用 Room 失效通知触发查询，在同一只读事务中取分录汇总、预算和稳定排序的交易行。总览取三笔，点数字按分录角色筛选，明细按 50 笔递增加载。M06 历史页在 data/HistoryDao 分页，金额和日期汇总与筛选口径一致，具体行为见上文及 [M06 验收](M06.md)。ledger/MonthlyTotals 负责结余、预算余额和用量，金额以分计算，浮点只供进度条绘制。预算和交易共用输入面板，预算设置不生成交易。Room 迁移见[数据契约](DATABASE.md)，androidTest 单独读取历史 schema，无运行时依赖变动。

M03 实际入口为根包 MainActivity、BookModel 和 ui/BookRoot。四个页面共用一个模型，保留各自可保存状态，列表状态提升到根层，按交易 ID 稳定定位。feature/entry 处理临时操作，提交仍经 LedgerWriter。草稿只留在模型内，进程被回收后丢弃，不自动重提。ui/Theme 管理调色、字号与窗口分档。未增加依赖、模块或数据库版本。

下列为计划路径，随首个使用者建立文件。根包暂定 `io.github.deeplycoffee.mutsumi`，首次分发前锁定 applicationId 与签名策略。

```text
settings.gradle.kts                  模块与仓库
build.gradle.kts                     通用插件声明
gradle/libs.versions.toml             固定版本，配套 Gradle Wrapper
ledger/src/main/kotlin/io/github/deeplycoffee/mutsumi/ledger/
  model/                             Money、Entry、Posting、Book
  posting/                           交易校验、退款冲销、转账配平
  matching/                          候选判定、精确重放、疑似重复
  reporting/                         预算、净支出、汇率与汇总规则
ledger/src/test/                     纯业务样例
app/src/main/
  AndroidManifest.xml                最小权限与外部入口
  java/io/github/deeplycoffee/mutsumi/
    app/                             Application、依赖组装、导航
    ui/                              主题、金额、图表、角色组件
    feature/                         overview、history、entry、reports
                                     settings、review、accounts、album
    data/                            Room、事务、仓储、查询、迁移
    capture/                         通知、文字分享、渠道适配
    transfer/                        账单文件、加密归档、恢复与校验
    platform/                        密钥、提醒、组件、后台任务
  res/                               字符串、图标、首装资源
app/src/test/                        解析与状态测试
app/src/androidTest/                 迁移、恢复、Compose 与平台测试
```

## 数据流及所有权

1. Compose 页面接收不可变 UiState，动作交给 ViewModel。StateFlow 订阅当前账本的查询结果，页面不持有数据库和权限对象。首版手动组装依赖，避免额外容器。
2. 通知、分享、导入和手动输入分别转换为候选交易。解析器只返回字段、来源以及判定依据。领域层返回排除、补全、疑似重复、关联或可入账的决定。规则见需求第 4 节。
3. app 的 LedgerWriter 在同一 Room 事务内重查来源与约束，调用 ledger 生成分录，原子写入来源、分录及待办。余额由分录推导，提交成功后通知 UI。前台看似可入账的候选仍须通过事务内去重。
4. 使用 Room + SQLite 存账务，M03 的明暗、插画和隐私开关只需三个本地标量，使用系统私有 SharedPreferences 以免增加依赖，不存金额。若后续需要 DataStore，先迁移并核对原值，尤其不能重置隐私开关。密钥由 Android Keystore 保护。M02 验证兼容 Room 的加密驱动、备份密码库、体积和授权，未通过时记录阻断，禁止用明文库交付。加密文件与库版本独立。
5. 系统通知监听只做筛选和短时排队。协程处理即时工作，WorkManager 负责可延迟的重试、周期检查和汇总。进程重启从未完成事件恢复。文件采用系统选择器。平台能力不可用时可手填。
6. 主题与角色订阅脱敏状态，如“保存成功”。动作使用原生位移、透明度和少量分层素材，按需加载。画册按月读取摘要、逐页导出，避免同时解码十二张原图。

## 构建和演进

- M02 采用 JDK 17、Gradle 8.11.1（Wrapper 固定 SHA-256）、AGP 8.9.2、Kotlin 2.1.20、KSP 2.1.20-1.0.32、Compose BOM 2025.04.01、Room 2.7.1 和 SQLCipher Android 4.9.0。minSdk 26，compileSdk/targetSdk 35。依赖版本以 [版本目录](../gradle/libs.versions.toml) 为准。发布前复核目标 API 要求、原生库兼容性与 SQLCipher 许可声明。
- Windows 安装 JDK 17，配置 JAVA_HOME 和 ANDROID_HOME，SDK 包含 platforms;android-35、build-tools;35.0.0 和 platform-tools。使用项目 Wrapper。调试验证命令见 [M02](M02.md)。
- 当前 MainActivity.kt 包含 Application、入口与最小录入页。BookModel.kt 管理录入状态。data/LedgerWriter.kt 持有唯一写事务，BookDatabase.kt 放置表和 DAO，DatabaseKey.kt 负责密钥。ledger 暂用同一包。KSP 生成的 Room schema 纳入版本控制。
- 调试源集隔离通知探针和密码样例。通知服务只接受本应用合成消息，仅记录连接状态与固定成功标志。主源集的监听器独立授权，渠道模板仍需实机校准。
- 现在只承诺 Android 交付。未来 iOS 可复用交换格式、金额规则样例和验收数据。纯 JVM 模块迁移到 Kotlin Multiplatform 前先验证依赖，不预设原生通知机制可跨端共用。

## M08.1 · 设备采集

继续使用 app → ledger 两模块。PaymentService 处理微信及默认短信应用的通知。可选的 BankReceiver 接收系统新短信广播，解决短信通知隐藏正文的问题，授权后关闭短信通知解析避免双来源。ReceiptService 只订阅微信窗口和内容变化，通过支付成功、返回商家两个锚点识别短暂停留的页面，无截屏、模拟点击或网络传输。服务与接收器是 Android 系统回调要求的组件，原监听器无法收到这两类事件。

Formats.kt 负责合成模板和本地分类建议，WechatSheet.kt 以平台 ZIP、SAX 读取受限的微信导出，无第三方依赖。WechatFile.kt 只处理文件选择及预览，BookModel 调用现有事务与候选队列。调试通用 APK 相对 M08 增加约 404 KiB（调试增量构建，非发布体积）。采用受限格式以避免引入完整 Office 引擎。

## M08.2 · 支付窗口

沿用 ReceiptService 和现有授权，不增加模块和依赖。声明微信与支付宝两个应用，读取前逐来源检查开关。优先核对活动窗口 ID 与包名，浮窗抢焦点时从交互窗口按事件 ID 和应用类型定位并再次核对包名。缺窗口或版式尚未就绪时最多两次短延迟复核，新的事件取消旧任务。检测进度只保留内存中的阶段，不记录节点树或截图。

## M09.1 · 金额核验与微信预览

沿用 app → ledger。WechatSheet 解析文件，data/WechatReview.kt 负责数据库快照比对、分类汇总与事务排队，BookModel 在 IO 调度器执行。InboxPage 与 WechatFile 共用 ExpensePicker 和既有分类写入方法。权限入口复用 Automation，避免维护两套授权逻辑。未引入新依赖或权限。

## M09.2 · 补记与批量管理（历史，截图已移除）

仍为 app → ledger 两模块。feature/entry/EntryTools 负责系统入口和模板，QuickInput 提取字段，LocalVoice 仅调用 API 31 及以上的本机服务。ReceiptOcr 串行解码用户指定图片，限制边长、在应用缓存准备中文模型，释放识别实例。无网络和全盘存储权限。

Android 旧版本没有项目可直接使用的本机中文识别实现，目标设备也不能假设有外部模型服务。采用 [Tesseract4Android 4.9.0](https://github.com/adaptech-cz/Tesseract4Android) 与 [简中 fast 模型](https://github.com/tesseract-ocr/tessdata_fast)，JitPack 仅开放该库的组，Gradle 版本目录固定版本。模型 SHA-256 为 a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730，随包保留 Apache 2.0 许可。采用压缩 JNI 库以控制通用 APK，首次使用无需下载，代价是安装时解压和缓存一份模型。替代的独立下载器需要网络权限、完整性检查与断网回退。

capture/BillFile 共用表头、编码、状态与订单校验。WechatSheet 作为已有 SAX 读表器。ui/BillImport 替代 WechatFile，沿用 data/WechatReview 的比对与汇总。ImportBatch 管理整批撤销，LedgerWriter 负责账务修改和有条件还原。

## M09.3 · 即时分类

删除 ReceiptOcr、图像分享、Tesseract、字库和 JitPack 源。保留语音和文字，文件对账从设置进入。InstantDeck 复用于总览与待确认，BookModel 订阅 Room 结果，data/InstantReview 只为有效分类排序并在事务内复核，复用 resolve 和原入账路径。没有新增模块、依赖、权限或后台任务。

## M10 · 报表与预算

仍为 app → ledger。ledger/Spending 管理周期、净用额和时间进度。data/Insights 读取同一 Room 快照，选择生效规则，管理预算写入与复制。首页只取日分类小计，统计与预算页按需取交易和分录。data/Breakdown 为环图、日历、商家榜和明细提供同一组记录。

ui/Reports 处理期间选择及明细，ReportCharts 使用 Compose Canvas 和数字表。BudgetPage 显示月、周、日使用情况，PlanEditor 复用已有选择器。移除旧快记面板中的第二套月预算编辑路径，无新依赖。

## M10.1 · 导航与实测构建

底栏切换时移除离开页的保存状态，快记与旋转仍保留。SubHeader 统一返回和来源，CategoryPicker 复用 storeChoice。流水按已加载页缓存分组，同一筛选追加时复用首批日汇总，写账或条件变化后重新查询。普通浏览靠近末尾预取下一页，多选保留手动边界。

新增 :app:assemblePreview。继承 release，使用本地调试签名、R8 优化与默认 Android 规则，排除 src/debug 探针。供测试机覆盖安装，严禁作为正式发行签名。未增加依赖、权限或数据库版本。

## M11.1 · 月度边界

ledger 的 BillingCalendar 计算账期、归属及月切换。BookModel 持有本机偏好。Months 与 History 用左闭右开查询，Insights 用含两端的 Span。近六期趋势先以 SQL 按日期合计，再按同一账期分组，避免加载半年流水。预算按起始月取键，日历与复制使用相同算法。沿用两模块、原依赖和事务入口。

## M11.2 · 账本与币种

BookScope 绑定账本 ID 和币种。BookModel 在切换时清理分页与日期汇总，BookRoot 按选择重建页面状态，旧明细和选中项不复用。移除只为判断就绪而订阅的最近二十笔查询，改用已有字典与账本目录判断。币种笔数只在打开选择器时读取。LedgerWriter 继续作为交易写入口，手工写入带选中范围，后台通知与文件对账保持个人 CNY。Books.kt 管理账本目录和作用范围，BookPicker.kt 负责两处入口的共用对话框。没有新增模块或库。

## M11.3 账户与转账

Choices.changes 在数据库压缩历史，Position 按 BillingCalendar 累计六期。BookModel 在 IO 上订阅，Catalog 展示，PositionCard 只管理选中点。HistoryDao 月历和分页共用筛选表达式。Ledger.plan 标记到账币种，LedgerWriter 按币种分配分录，无新增依赖。

## M11.4 周期处理

data/Recurring.kt 管理日期、作用域和事务。BillJob 使用 Android JobScheduler 在存在计划时约每六小时检查，MainActivity 恢复时补查。无常驻进程、无新库。系统重启或强停后需再次打开小睦以恢复调度。通知渠道 due_bills 只发通用提示。首页从同一 Room 快照获取汇总与预留，避免记账时临时重复抵扣。

## M12 · 备份、恢复与应用锁

`data/PortableBackup` 负责带认证的口令密文封装，`data/DatabaseArchive` 在 SQLite 锁内创建 SQLCipher 整库快照、摘要及偏好载荷，并限制恢复 ZIP 的条目名、重复项和解压大小。`data/LedgerCsv` 从 `Entries.exportRows` 导出有效流水。`BookModel` 只把这些操作调度至 IO；`ui/Settings` 负责 SAF 文件选择、二次口令录入与恢复摘要确认。无新模块或依赖。

恢复文件仅在 noBackup 暂存目录完成解密及结构检查，用户确认后写 READY 标记；`BookApplication` 在进程启动阶段切换，Room 能打开并完成原有迁移后才提交。切换前保存数据库、WAL/SHM、设备密钥和可携带偏好的回滚副本。APPLYING 用于进程中断自恢复。应用锁由 MainActivity 发起系统设备凭据验证，偏好保存在 display 中，可设立即、30 秒、1 分钟或 5 分钟；锁定时 FLAG_SECURE 隐藏任务缩略图。系统安全凭据未设置时不允许启用。账务模块边界、写入口和既有视觉系统保持不变。

## M13 · 外观和桌面

app 内 Theme 提供配色，Companion 渲染外观子页和流水问候。BookModel 按可见生命周期订阅现有月度汇总。BookWidget 使用系统 RemoteViews 和显式 PendingIntent，经 MainActivity 进入现有快记或核对流程。组件挂载时才监听 Room 变更，偏好变化也触发刷新，串行发布避免旧结果覆盖。未增加模块、网络权限、后台常驻服务或依赖。

## M14 · 画册

app/data/Months 在同一 Room 快照内读取 12 个月，BookModel 提供当前范围的数据流。ui/CoverArt 负责随时间选图和两张解码缓存，AlbumPage 负责翻页、预览和系统创建文件入口，AlbumPrint 将可公开字段排成单张图片。翻页仅预取相邻页，后台线程排版，不预先保存整套位图。没有新依赖或网络权限。

M15 报表分类计算移到后台。PerformanceTest 位于 app 的 androidTest 源集，仅显式启用，常规运行不造大库。未新增模块或依赖。

M15 第四轮沿用两个模块。BookRoot 中的 BookTabs 统一选中状态和触控尺寸。Reports 中的 datePicker 复用系统日历和资源 values/calendar.xml，离开页面时销毁对话框。Companion 中 Pose 按角色映射 drawable-nodpi，AlbumPrint 复用静态图。BookModel 在后台生成 HistoryPageData，HistoryDao 续载以末行定位。tools/Measure-Scroll.ps1 仅供开发机采集 Android 帧计数，不打包进应用。

## M15 第八轮 · 可选网络与资源

仍为 app → ledger。app/data/Weather 只接收搜索词或城市坐标，使用系统 HTTPS、JSON 与 Open-Meteo，两域名固定、不跟随跳转。新增 INTERNET，不申请定位，不添加 SDK 或后台任务。ui/WeatherPanel 按 RESUMED 和小时边界更新，手选与离线记账互不依赖。免费服务限非商业用途，发行前复核[条款](https://open-meteo.com/en/terms)与[接口](https://open-meteo.com/en/docs)。
ui/CharacterPack 在 IO 线程校验本地 ZIP、原子替换，界面按需解码，封面只在内存使用负图号。封面偏好保存主题内键，Q 版按既有语义动作对应。文件约定见 [M15](M15.md)。

### M16.3 / M17.3

app/data/HomeBudget 基于 Snapshot 计算七天支出、其他、均值与今日可用。ui/HomeCategories 处理固定位置、周期选择和下钻。app/src/main/res/font 只打包两份 Bodoni Moda 字形子集，共 7536 字节，许可保存在 assets/licenses。字体来自 Google Fonts 的 ofl/bodonimoda，使用 fontTools 离线固定 opsz 14、数字 wght 465、斜体 wght 430，仅保留金额及 Mortis 所需字符。无新运行依赖。

## M16.4 资源

沿用两模块。app/src/main/res/font 新增 brush、signature、figures、wenkai，分别来自 Google Fonts 的 Ma Shan Zheng、Allura、Lora、LXGW WenKai TC。仅打包改名的字体子集，OFL 随 app/src/main/assets/licenses 分发。两张透明探头图位于 drawable-nodpi。无新运行依赖。
