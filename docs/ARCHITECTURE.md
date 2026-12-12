# 架构决策 001 · Android 首发

2026-12-12 · M01 设计决策。目标是让一人能维护整套应用，同时允许将来替换采集方式、接入其他平台。

## 工程边界

采用 Kotlin、Jetpack Compose、Material 3 基础组件与自定义主题。起步仅两个 Gradle 模块，单向依赖为 `:app → :ledger`。把最易出错的金额与记账规则放在纯 Kotlin/JVM 中，直接在电脑上跑测试。其余功能先按包组织，只有独立构建、按需下载或复用产生明确收益时再拆模块。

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
    capture/                         通知、分享、OCR、渠道适配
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
4. 使用 Room + SQLite 存账务，DataStore 只放非账务显示偏好。密钥由 Android Keystore 保护。M02 验证兼容 Room 的加密驱动、备份密码库、体积和授权，未通过时记录阻断，禁止用明文库交付。加密文件与库版本独立。
5. 系统通知监听只做筛选和短时排队。协程处理即时工作，WorkManager 负责可延迟的重试、周期检查和汇总。进程重启从未完成事件恢复。文件采用系统选择器。平台能力不可用时可手填。
6. 主题与角色订阅脱敏状态，如“保存成功”。动作使用原生位移、透明度和少量分层素材，按需加载。画册按月读取摘要、逐页导出，避免同时解码十二张原图。

## 构建和演进

- M02 先盘点 JDK、SDK、设备，再确定兼容的 Kotlin、AGP、Gradle、Compose BOM、Room 版本及最低系统，提交锁定版本、校验值和可复现构建命令。当前目录未配置工具链，不能把计划命令当已运行结果。
- Wrapper 就绪后的 Windows 基线为 `.\gradlew.bat :ledger:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`。接入设备后再跑 `.\gradlew.bat :app:connectedDebugAndroidTest`。通知、冷启动、耗电与备份仍需真机测量。
- 现在只承诺 Android 交付。未来 iOS 可复用交换格式、金额规则样例和验收数据。纯 JVM 模块迁移到 Kotlin Multiplatform 前先验证依赖，不预设原生通知机制可跨端共用。
