# 健康数据管理与大模型辅助问答：学习指南

按“操作一个功能 → 观察请求与结果 → 跟踪代码 → 做一个练习 → 验证”学习。每次完成一章即可，无需先读完全部目录。运行方式见 [README](../README.md)，导入单位与范围见 [字段说明](wearable-data-fields.md)。

## 开始前：日期、数据和阅读方式

HTTP 示例是请求格式说明，可以结合浏览器 Network 面板阅读，不是直接粘贴到 PowerShell 的命令。`{{today}}` 表示练习当天，`{{yesterday}}` 表示前一天，执行时替换为真实 `yyyy-MM-dd` 日期。后端不会识别这些占位符；固定旧日期会使导入成功的记录落在看板查询范围外。

页面上的写入练习会改变 `data/health-manager.db`，包括同日记录的更新。使用合成数据在专门用于练习的数据库上操作；已保存日常健康数据时，先阅读示例、只读查询或运行第 6 节的隔离接口测试。生产代码的自定义数据源固定定位日常数据库，仅设置 `spring.datasource.url` 不能保证隔离；本项目的接口测试使用独立应用配置，明确排除该数据源和启动初始化器。

先认识这几个对象：

| 名称 | 在本项目中的职责 | 从哪里开始读 |
| --- | --- | --- |
| 前端 | 收集输入、发送请求、展示响应 | [api.js](../frontend/src/api.js)、[App.vue](../frontend/src/App.vue) |
| Controller | 接收 HTTP 请求，触发校验，再调用 Service | [HealthController](../backend/src/main/java/com/healthmanager/controller/HealthController.java) |
| 请求 DTO | 描述客户端需要提交的字段与限制 | [ManualHealthLogRequest](../backend/src/main/java/com/healthmanager/dto/ManualHealthLogRequest.java) |
| Service | 执行查询、合并、更新和规则判断 | [HealthDashboardService](../backend/src/main/java/com/healthmanager/service/HealthDashboardService.java) |
| Repository | 通过 JPA 查询和保存实体 | [ManualHealthLogRepository](../backend/src/main/java/com/healthmanager/repository/ManualHealthLogRepository.java) |
| 实体 | 将 Java 对象的字段映射到数据库表 | [ManualHealthLog](../backend/src/main/java/com/healthmanager/model/ManualHealthLog.java) |
| 响应 DTO | 规定页面收到的 JSON 结构 | [DashboardResponse](../backend/src/main/java/com/healthmanager/dto/DashboardResponse.java)、[DailyDashboardItem](../backend/src/main/java/com/healthmanager/dto/DailyDashboardItem.java) |

一条保存链路：`表单 → api.js → HealthController → 请求 DTO 校验 → HealthDashboardService → Repository → SQLite`。保存成功后，页面另发看板查询请求并刷新展示。构造方法中的依赖由 Spring 创建并传入，这就是项目使用的依赖注入。

## 1. 手动记录：从输入到保存

### 代码路线与请求

[App.vue](../frontend/src/App.vue) 的 `submitLog` → [api.js](../frontend/src/api.js) 的 `saveHealthLog` → [HealthController](../backend/src/main/java/com/healthmanager/controller/HealthController.java) 的 `saveManualLog` → [HealthDashboardService](../backend/src/main/java/com/healthmanager/service/HealthDashboardService.java) 的 `saveManualLog` → Repository 的 `findByRecordDate`、继承的 `save`。

```http
POST /api/health-logs HTTP/1.1
Content-Type: application/json

{
  "recordDate": "{{today}}",
  "weightKg": 65.5,
  "exerciseIntensity": 3,
  "exerciseMinutes": 30
}
```

正常响应为 `204 No Content`，没有 JSON 正文。随后页面按顶部当前选择的天数调用看板 GET；默认是 `GET /api/dashboard?days=14`。

### 观察点

- 在 Network 的 Payload 中核对日期和四个字段，在后续看板响应中找到同一天。
- `ManualHealthLogRequest` 的 `@NotNull`、范围注解由 Controller 的 `@Valid` 触发。体重为 25～300 kg，强度为 1～5，时长为 0～600 分钟。
- 在 Service 的 `findByRecordDate` 后设断点，看 `log` 是已存在的实体还是新对象。同一天再次保存会更新。
- `@Transactional` 管理事务边界。`save` 不等于已经提交完成；数据库写入可能在 flush 或事务提交时发生。
- 页面“最近记录”取查询结果最后一个日期；补录较早日期不会让它变成最新日期。在每日明细中找到并点击该日期，可核对其字段和睡眠卡片。

### 一个练习与验证

在练习当天保存 `65.5`，再保存 `66.0`。预期看板 `records` 中该日期只有一项，`weightKg` 为 `66.0`；其他日期不应被这个操作改动。再将 HTTP 示例的强度改为 `6`（页面控件本身限制为 1～5），应得到 `400`、`VALIDATION_ERROR`，而不是成功写入。

用看板 GET 响应和每日明细核对实际结果。[HealthDashboardServiceTest.manualOnlyDateIsStillDisplayed](../backend/src/test/java/com/healthmanager/service/HealthDashboardServiceTest.java) 使用 Mock Repository 验证业务逻辑；[HealthApiIntegrationTest](../backend/src/test/java/com/healthmanager/integration/HealthApiIntegrationTest.java) 的 `manualOnlyDateAndWearableDateFormASortedUnionAndManualSaveIsAnUpdate` 验证真实 HTTP 保存、SQLite 更新与看板查询，`realControllerValidationAndAiNotConfiguredKeepPublicErrorContracts` 验证参数校验失败不会写入。

## 2. 看板：查询、日期并集和缺失值

### 代码路线与请求

[HealthController.dashboard](../backend/src/main/java/com/healthmanager/controller/HealthController.java) → [HealthDashboardService.getDashboard / toDashboardItem](../backend/src/main/java/com/healthmanager/service/HealthDashboardService.java) → [WearableDailyRecordRepository](../backend/src/main/java/com/healthmanager/repository/WearableDailyRecordRepository.java) 与 `ManualHealthLogRepository` 的 `findByRecordDateBetweenOrderByRecordDateAsc` → 响应 DTO → `App.vue` 的 `loadDashboard`、`initCharts`。

```http
GET /api/dashboard?days=14 HTTP/1.1
```

响应为 `200`，包含 `records` 和 `warning`。`records` 按日期升序排列。

### 观察点

- 查询截止日为后端 `LocalDate.now()`，起始日为截止日减去 `days - 1` 天。看板将天数限制在 7～90，查询 14 天不保证存在 14 条记录。
- 两个 `Map` 用日期查找两类记录，`TreeSet` 得到日期并集并排序。没有任何记录的日期不会凭空补一行。
- `toDashboardItem` 把设备睡眠、心率、活动指标与手动体重、运动指标组合为同一日期的响应对象，不会将设备活动分钟赋给手动运动时长。
- 缺失字段在响应中可能被省略，因为 Jackson 配置了 `non_null`；前端 `?? '--'` 仍展示缺失值。真正的 `0` 应显示为 `0`。
- 概览展示最近记录；睡眠卡片和圆环展示当前选择的记录。查询范围内有多种手环来源时显示“混合手环来源”，选中记录的来源单独显示。
- 顶部的 `days` 是想查询的天数，`dashboardDays` 是最近一次成功查询的天数。`loadDashboard` 成功后才更新后者；请求编号防止较早发出的响应覆盖新结果。查询失败时保留原数据及范围并提供重试，不允许基于未成功的新范围发起 AI 咨询。
- [DailyRecordTable](../frontend/src/components/DailyRecordTable.vue) 直接展示 `records`，没有额外业务查询或重算指标。点击一行发出 `select` 事件，由 `App.vue` 更新 `selectedRecordDate`；缺失值与来源标签由 [healthDisplay.js](../frontend/src/utils/healthDisplay.js) 统一展示。

### 一个练习与验证

在顶部切换 7 天和 30 天，比较 Network 中的 GET 请求和表格日期。预期返回的日期都在相应范围内；范围内没有更多记录时，两次结果也可能相同。点击一个不是最新日期的明细行，确认睡眠卡片日期跟着改变，但“最近记录”仍取最新日期。

在 `backend` 目录运行 `mvn -o -Dtest=HealthDashboardServiceTest test`，阅读日期并集测试。再阅读隔离接口测试的 `historicalImportAppearsOnlyWhenRequestedDaysIncludeItsDate`：导入 20 天前的合成数据，7/14 天查不到，30/90 天可查到；这验证了“已保存但当前范围不可见”，不是导入丢失。

## 3. 手环导入：解析、校验和按日期更新

### 代码路线与请求

[WearableImportPanel.handleFileChange](../frontend/src/components/WearableImportPanel.vue) → [api.js.importWearableData](../frontend/src/api.js) 的 `FormData.append('file', file)` → [HealthController.importWearableData](../backend/src/main/java/com/healthmanager/controller/HealthController.java) → [WearableImportService.importFile / parseCsv / parseJson / toMetrics](../backend/src/main/java/com/healthmanager/service/WearableImportService.java) → [WearableDailyRecord.update](../backend/src/main/java/com/healthmanager/model/WearableDailyRecord.java) 与 Repository。

在项目内保存一个小 CSV（UTF-8），把占位日期换成实际日期；或编辑现有 [CSV 模板](wearable-data-template.csv)。示例包含一条有效行和一条错误行：

```csv
recordDate,sleepHours,sleepScore,steps,activeMinutes
{{today}},7.5,82,8000,42
{{yesterday}},not-a-number,80,7000,30
```

页面上传生成的请求类似：

```http
POST /api/wearable-data/import HTTP/1.1
Content-Type: multipart/form-data; boundary=example-boundary

--example-boundary
Content-Disposition: form-data; name="file"; filename="learning.csv"
Content-Type: text/csv

recordDate,sleepHours,sleepScore,steps,activeMinutes
{{today}},7.5,82,8000,42
{{yesterday}},not-a-number,80,7000,30
--example-boundary--
```

boundary 由浏览器生成，不需要手动填写。JSON 也走同一个上传接口，文件内容可以是数组或 `{ "records": [...] }`，示例见 [JSON 模板](wearable-data-template.json)。

### 观察点

- 先检查文件大小、扩展名并完整解析文件结构，再校验各行，最后写数据库。结构错误抛异常，单行错误记入 `errors` 并跳过。
- `latestByDate` 用日期归并有效行。同一文件同日重复采用最后一条有效记录；重复行产生警告，返回计数按最终处理的日期统计。
- 在没有更高优先级 API 记录的练习日期，上例应有 `imported + updated = 1`、`skipped = 1`，错误为 CSV 第 3 行的 `sleepHours`。已存在演示或文件记录时计入 `updated`。
- `sourceFileHash` 是内容的 SHA-256；判定更新仍依据日期和来源优先级，不是按文件摘要去重。
- `FILE_IMPORT` 可更新演示/文件记录，但跳过 `PROVIDER_API`。此枚举是未来扩展预留，当前没有厂商云 API 同步实现。
- `WearableDailyRecord.update` 会覆盖整条手环记录。后一次仅提交步数时，原睡眠指标会变为空；独立表中的手动记录不变。
- 接口 `200` 可能带所有行的校验错误而没有写入；上传进度 100% 只表示传输完成，处理结果要看响应计数与错误列表。

页面 `WearableImportPanel.importSummary` 按既有返回字段解释结果，不改变导入规则：

| 页面状态 | 判断依据 | 应做的核对 |
| --- | --- | --- |
| 导入成功 | `imported + updated > 0`，且无跳过/行错误 | 检查可能存在的未知字段或重复日期警告 |
| 部分导入成功 | 已写入至少一个日期，同时有跳过/行错误 | 到错误行修改日期、数字或单位，再决定是否重导 |
| 没有记录写入 | `imported + updated = 0` | 区分全部无效与被更高优先级来源跳过 |

结构错误等非成功 HTTP 响应单独显示“导入失败”，不会伪装成上述成功状态。只有确实写入日期后，组件才通知页面刷新看板。导入区可下载标准模板；模板日期固定，须按练习日期修改。大于 10 MB 的文件在前端直接拒绝，后端仍保留自己的校验。

### 一个练习与验证

在练习日期导入上例，之后只导入同日 `recordDate,steps`，把步数改为 `9000`。预期第二次 `updated = 1`，看板该日 `steps = 9000`，睡眠时长和睡眠评分缺失；手动体重和运动时长保留。此练习专门观察现有覆盖规则，应在合成数据上进行。

在每日明细中核对 `9000`、睡眠列的 `--` 和保留的手动指标；横向滚动可查看阶段睡眠、心率、步数、活动分钟等现有响应字段。先运行 `mvn -o -Dtest=WearableImportServiceTest test` 理解解析单元测试，再运行第 6 节的接口测试。重点读 `uploadsChineseBomCsvCommitsValidRowAndDisplaysItOnDashboard` 和 `repeatedJsonImportUpdatesOneDateClearsOmittedMetricsAndPreservesManualRecord`，它们用真实 multipart 与隔离 SQLite 验证上述行为。

## 4. 规则提醒：把条件转换成可验证结果

### 代码路线与请求

规则提醒在看板 GET 中返回，没有独立建议生成接口。[HealthDashboardService.evaluateWarning](../backend/src/main/java/com/healthmanager/service/HealthDashboardService.java) 调用 `hasSleepData`、`hasPoorSleep`、`hasPoorSleepAndHighIntensity`；前端按 `warning.level` 展示。

```http
GET /api/dashboard?days=14 HTTP/1.1
```

### 观察点

当前代码依次检查以下条件；这是应用逻辑说明：

| 顺序 | 条件 | 结果 |
| --- | --- | --- |
| 1 | 范围内没有睡眠时长或睡眠评分 | `INFO`，数据不足 |
| 2 | 某日睡眠时长、评分、手动强度都存在，强度 ≥4，且睡眠时长 <6 或评分 <60 | `HIGH`，取符合条件的最近日期 |
| 3 | 没有 HIGH，某日睡眠时长 <6 或评分 <60 | `MEDIUM`，取符合条件的最近日期 |
| 4 | 有睡眠数据但不满足以上风险条件 | `NORMAL` |

- HIGH 分支要求两种睡眠字段都存在，即使只知道睡眠时长很短且强度高，也不能省略当前的评分存在条件。
- 先找整个范围的 HIGH，再找 MEDIUM；最新一天正常不代表范围内不会有较早的 HIGH。提醒依据日期看响应 `message`。
- 前端 `App.vue.sleepAssessment` 按评分进行分段展示，与后端规则提醒是两套现有逻辑；它们都不是模型调用。
- 圆环来自记录的 `sleepScore`，`100 - sleepScore` 只表示距满分差值，不能解释为身体“未恢复百分比”。
- 提醒区域标注的是最近一次成功查询的天数。切换范围可能让旧的 HIGH 记录被排除，从而改变提醒；这是现有后端在不同数据范围上执行同一规则，不是修改阈值。

### 一个练习与验证

先预测同日 `sleepHours = 5.5`、`sleepScore = 55`、`exerciseIntensity = 4` 的结果，再阅读 [HealthDashboardServiceTest.completePoorSleepAndHighIntensityTriggersHighRisk](../backend/src/test/java/com/healthmanager/service/HealthDashboardServiceTest.java)。预期为 HIGH。然后阅读 `missingSleepMetricsDoNotTriggerHighRisk`，解释为什么只提供步数不会触发 HIGH。

运行该测试类验证预测，不需要改动日常数据库。这里保留原有阈值和优先顺序；睡眠时长上限、阶段和是否相等、评分来源间是否可比等问题只记录，未擅自增设业务规则。

## 5. AI：问题、提示词与后端上下文

### 代码路线与请求

[AiConsultantPanel.ask](../frontend/src/components/AiConsultantPanel.vue) → `api.js.consultAi` → [HealthController.consult](../backend/src/main/java/com/healthmanager/controller/HealthController.java) → [AiConsultationService.consult / validateConfiguration / serializeContext](../backend/src/main/java/com/healthmanager/service/AiConsultationService.java) → [AiProviderClient.chat](../backend/src/main/java/com/healthmanager/service/AiProviderClient.java) → [OpenAiCompatibleClient.chat / createClient / extractAnswer](../backend/src/main/java/com/healthmanager/service/OpenAiCompatibleClient.java) → Spring AI → 配置的供应商。

```http
POST /api/ai/consult HTTP/1.1
Content-Type: application/json

{
  "question": "最近的睡眠记录是否完整？给我一条作息建议。",
  "days": 14
}
```

请求问题必填且不超过 1000 字符，天数为 7～90，省略时为 14。前端只提交问题和天数，健康数据由后端读取。配置有效时实际发送到模型；该请求不是免费的本地模拟。

### 观察点

| 输入 | 代码来源 | 作用 |
| --- | --- | --- |
| 系统提示词 | `AiConsultationService.SYSTEM_PROMPT` | 约束语言、建议范围、缺失数据表达和危险症状提示 |
| 用户问题 | `AiConsultRequest.question` | 本次需要回答的问题 |
| 健康上下文 | `getDashboard(days)` + `serializeContext` | JSON 中包含每日指标、数据来源及现有规则提醒 |

- `OpenAiCompatibleClient.chat` 将系统提示词放入 `SystemMessage`；问题和 `<health-data>` 中的 JSON 放入 `UserMessage`，再调用 Spring AI 的同步模型接口。
- `AiProviderClient` 是业务与供应商实现之间的边界。Service 负责健康数据和提示词，客户端负责模型协议、超时与错误映射。
- 配置来自后端 `health.ai.*`。Key 放在被 Git 忽略的本地配置，不进入前端、数据库或教学示例。
- 请求 14 天，响应可能只有 3 条记录；`dataStartDate`、`dataEndDate` 是实际记录范围，`recordCount` 是实际数量。
- AI 区域跟随看板最近一次成功查询的天数。`ask` 在提交时保存 `requestDays`，返回后用 `answerDays` 标明本次范围；等待回答时切换看板，不会把旧回答标成新范围。查询加载中或失败时暂不能咨询。
- 咨询是单轮且不保存问答历史；规则提醒随健康上下文一起发送，提示词约束不等于对每次真实回答的可靠性证明。

当前公开错误示例：

| 场景 | HTTP / code |
| --- | --- |
| 未启用或缺 Key、Base URL、模型 | `503 / AI_NOT_CONFIGURED` |
| Base URL 不合法 | `503 / AI_INVALID_CONFIG` |
| 明确的 Socket 超时原因 | `504 / AI_TIMEOUT` |
| 非超时连接失败、其他上游错误 | `502 / AI_PROVIDER_ERROR` |
| 上游 429 | `503 / AI_RATE_LIMITED` |
| 空白回答、无法识别的模型结果 | `502 / AI_EMPTY_RESPONSE` 或 `AI_INVALID_RESPONSE` |

### 一个练习与验证

保持真实模型配置不动，运行 `mvn -o "-Dtest=AiConsultationServiceTest,OpenAiCompatibleClientTest" test`。阅读 `successfulConsultationUsesDashboardContextAndDefaultDays`，找到系统提示词、用户问题和健康数据如何分别传入 Provider；再阅读 `sendsPromptThroughSpringAiAndExtractsAnswer`，观察本地 HTTP 服务捕获的请求。

预期断言验证合成健康数据出现在模型请求中，测试用的假 Key 在 Authorization 请求头中、不在 JSON 正文中；超时和限流返回错误，不能替换成固定健康建议。上游正常回答在此来自明确标注的测试服务，不代表真实供应商已联调。完整问题和健康上下文也不应通过临时日志输出。

## 6. 测试：理解证据能覆盖到哪一层

### 代码路线与请求目标

先读测试的准备数据，再读实际方法调用，最后读断言。JUnit 运行测试；AssertJ 核对结果；Mockito 模拟依赖。[Service 测试目录](../backend/src/test/java/com/healthmanager/service) 主要直接构造对象；[HealthApiIntegrationTest](../backend/src/test/java/com/healthmanager/integration/HealthApiIntegrationTest.java) 则启动随机本地 HTTP 端口，通过真实 Controller、Service 和 JPA 访问临时 SQLite。

其中一个已覆盖的接口验证目标是：

```http
POST /api/health-logs HTTP/1.1
Content-Type: application/json

{
  "recordDate": "{{today}}",
  "weightKg": 65.5,
  "exerciseIntensity": 6,
  "exerciseMinutes": 30
}
```

应该通过真实 Controller 校验得到 `400 / VALIDATION_ERROR`。直接构造 DTO 再调用 Service 不会自动触发 Controller 的 `@Valid`，不能用这种单元测试冒充 HTTP 校验测试。[ApiExceptionHandler.handleValidation](../backend/src/main/java/com/healthmanager/config/ApiExceptionHandler.java) 将错误转换为 `code`、`message`、`details`。

### 观察点

| 现有测试 | 实际验证范围 | 当前没有证明的部分 |
| --- | --- | --- |
| `HealthDashboardServiceTest` | 日期并集、手动记录、缺失值和规则分支 | 真实 Repository 查询与 SQLite |
| `WearableImportServiceTest` | CSV/JSON、错误行、重复更新、来源优先级 | HTTP multipart、真实数据库、事务提交/回滚 |
| `WearableSimulationServiceTest` | 模拟更新保护真实来源、启动演示判断 | 完整应用启动与真实 SQLite |
| `AiConsultationServiceTest` | 配置检查、健康上下文、失败不冒充成功 | 真实供应商响应 |
| `OpenAiCompatibleClientTest` | Spring AI 请求及本地 HTTP 正常/异常响应 | 真实供应商账户、网络和模型表现 |
| `HealthApiIntegrationTest` | HTTP 校验/上传、SQLite 写入/更新/回滚、看板与查询范围、来源优先级、临时文件清理 | 浏览器实际操作、真实品牌文件格式、真实模型回答 |

### 隔离测试为什么不会初始化日常数据库

[SqliteDataSourceConfig.dataSource](../backend/src/main/java/com/healthmanager/config/SqliteDataSourceConfig.java) 自定义了生产数据库路径。接口测试不是简单地覆盖 `spring.datasource.url`，而是采取以下措施：

1. `@SpringBootTest(classes = IsolatedApplication.class)` 使用单独的测试应用，只导入需要验证的 Controller、异常处理和 Service，不扫描生产配置；测试断言 `SqliteDataSourceConfig`、`BootstrapConfig` 均未加载，且只有一个 DataSource。
2. `spring.config.location` 仅加载 [application-integration-test.yml](../backend/src/test/resources/application-integration-test.yml)，不导入 `application-local.yml`。AI 显式关闭且 Key 为空，随机端口绑定本地地址。
3. `IsolatedApplication.dataSource` 建立项目内唯一临时 SQLite，断言 JDBC URL 指向 `backend/target/integration-tests/health-api-*/isolated.db`，不是日常数据库。`create-drop` 仅作用于该测试数据库。
4. 上传、Tomcat 和 SQLite 本地库解压目录都位于同一测试目录；测试结束清理 JPA 表，构建目录可能保留少量测试产物，不冒充完全零文件。
5. 每个用例先清空隔离表，使用相对当天日期的合成记录。模拟数据接口可以测试，但生产启动初始化器不会自动写演示数据。

链路为 `本地 HTTP → 实际 Controller/Service → JPA → 临时 SQLite → 看板 GET → 断言`。13 个用例包含重复覆盖、日期并集、范围查询、零有效行、结构错误、来源优先级、模拟数据保护、参数校验和上传临时文件清理。`standardLearningTemplatesContainImportableSyntheticRecords` 读取真实模板文件，将示例日期改为当天后上传，验证 CSV 新增、同日 JSON 更新以及看板指标。`databaseFailureRollsBackAllRowsAndReturnsSanitizedError` 仅在临时库添加测试触发器，让第二条记录写入失败；断言第一条也回滚，并且客户端只收到统一错误，不含 SQLite 内部异常。

### 一个练习与验证

打开 `HealthApiIntegrationTest.uploadsChineseBomCsvCommitsValidRowAndDisplaysItOnDashboard`，把有效行的步数 `8000` 改为另一合成数值，同步修改 JDBC 和看板断言，然后只运行该方法。解释两个断言分别证明什么，以及为什么替换 `spring.datasource.url` 不足以隔离当前生产数据源。完成后用 Git diff 检查练习改动，保留有效断言；也可不修改代码，先逐项预测现有断言。

在 `backend` 目录按需要运行一个方法或一个类：

```powershell
mvn -o "-Dtest=HealthApiIntegrationTest#uploadsChineseBomCsvCommitsValidRowAndDisplaysItOnDashboard" test
mvn -o "-Dtest=HealthApiIntegrationTest" test
```

`-o` 使用项目内已有依赖；缺少依赖时先说明并确认下载。前端改动在 `frontend` 目录运行 `npm run build`。构建通过证明代码能编译打包，不等于浏览器布局、真实上传和真实 AI 都已验证。

## 分批交付与验证边界

| 批次 | 改动原因与对应学习点 | 验证结果 | 未验证部分 |
| --- | --- | --- | --- |
| 第一批 | 学会从页面追踪到实际方法，避免把最近日期、睡眠评分和设备活动误解为今天、恢复百分比或手动运动 | 文档与展示逻辑核对，前端构建通过 | 真实设备指标的含义与评分可比性 |
| 第二批 | 明细让数据变化可观察；范围选择展示请求参数联动；导入状态体现 HTTP 成功不等于写入成功 | 前端构建通过；范围竞态、AI 提交范围、明细和导入状态使用合成数据检查；CSV/JSON 模板下载返回 200 | 浏览器视觉验收、真实品牌文件 |
| 第三批 | 区分 Mock 业务测试和真实 HTTP/数据库测试，理解隔离、校验与事务提交/回滚 | 新增 13 项接口测试通过；原有 22 项回归测试通过，合计 35 项；日常数据库文件与测试前一致 | 真实供应商网络、额度、模型回答 |

接口、健康规则、依赖版本和生产数据源保持原契约。本轮未使用真实健康数据测试、未调用真实模型，也没有新增依赖。构建通过不等于浏览器视觉或真实模型验证完成。

尚待单独决定的业务问题：睡眠各阶段的一致性校验、时区名称校验、再次导入是否改为仅补充非空字段、不同设备评分是否可比，以及范围提醒和前端分段参考是否统一。本轮仅描述现状，不增设这些规则。

完成六章后，尝试不看代码回答：一条记录从页面保存到看板经历了哪些步骤？同日只重新导入步数会改变什么？为什么本地模型测试通过还不能说明真实供应商调用成功？回答时指出一处实际方法或断言作为依据。
