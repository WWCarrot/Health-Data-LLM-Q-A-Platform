# 健康数据管理与大模型辅助问答：学习指南

按“操作一个功能 → 观察请求与结果 → 跟踪代码 → 做一个练习 → 验证”学习。每次完成一章即可，无需先读完全部目录。运行方式见 [README](../README.md)，导入单位与范围见 [字段说明](wearable-data-fields.md)。

## 开始前：日期、数据和阅读方式

HTTP 示例是请求格式说明，可以结合浏览器 Network 面板阅读，不是直接粘贴到 PowerShell 的命令。`{{today}}` 表示练习当天，`{{yesterday}}` 表示前一天，执行时替换为真实 `yyyy-MM-dd` 日期。后端不会识别这些占位符；固定旧日期会使导入成功的记录落在看板查询范围外。

写入练习会改变 `data/health-manager.db`，包括同日记录的更新。使用合成数据在专门用于练习的数据库上操作；已保存日常健康数据时，先阅读示例、只读查询或运行现有单元测试。第三批将提供自动隔离的 HTTP—SQLite 测试。当前自定义数据源固定定位该数据库，仅设置 `spring.datasource.url` 不能保证隔离。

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

正常响应为 `204 No Content`，没有 JSON 正文。随后页面调用 `GET /api/dashboard?days=14` 获取更新后的记录。

### 观察点

- 在 Network 的 Payload 中核对日期和四个字段，在后续看板响应中找到同一天。
- `ManualHealthLogRequest` 的 `@NotNull`、范围注解由 Controller 的 `@Valid` 触发。体重为 25～300 kg，强度为 1～5，时长为 0～600 分钟。
- 在 Service 的 `findByRecordDate` 后设断点，看 `log` 是已存在的实体还是新对象。同一天再次保存会更新。
- `@Transactional` 管理事务边界。`save` 不等于已经提交完成；数据库写入可能在 flush 或事务提交时发生。
- 页面“最近记录”取查询结果最后一个日期；补录较早日期不会让它变成最新日期。该日详情可通过看板响应核对。

### 一个练习与验证

在练习当天保存 `65.5`，再保存 `66.0`。预期看板 `records` 中该日期只有一项，`weightKg` 为 `66.0`；其他日期不应被这个操作改动。再将 HTTP 示例的强度改为 `6`（页面控件本身限制为 1～5），应得到 `400`、`VALIDATION_ERROR`，而不是成功写入。

用看板 GET 响应核对实际结果。现有 [HealthDashboardServiceTest.manualOnlyDateIsStillDisplayed](../backend/src/test/java/com/healthmanager/service/HealthDashboardServiceTest.java) 验证仅手动记录日期可展示；它使用 Mock Repository，不证明上述真实 HTTP 保存和 SQLite 提交已被自动测试覆盖。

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

### 一个练习与验证

将请求改为 `GET /api/dashboard?days=7`，比较 14 天查询。预期返回的日期都在最近 7 天内，且长范围没有记录时两次结果也可能相同。第一批页面仍固定 14 天，接口实验不会自动改变页面范围。

在 `backend` 目录运行 `mvn -o -Dtest=HealthDashboardServiceTest test`。重点阅读 `dashboardUsesUnionOfWearableAndManualDates` 和 `manualOnlyDateIsStillDisplayed` 的输入日期、返回顺序及空字段断言。这些是合成数据的业务测试。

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

### 一个练习与验证

在练习日期导入上例，之后只导入同日 `recordDate,steps`，把步数改为 `9000`。预期第二次 `updated = 1`，看板该日 `steps = 9000`，睡眠时长和睡眠评分缺失；手动体重和运动时长保留。此练习专门观察现有覆盖规则，应在合成数据上进行。

看板响应可以核对所有字段，第一批页面展示设备活动分钟但尚无每日明细表。运行 `mvn -o -Dtest=WearableImportServiceTest test`，阅读 `importsUtf8BomCsvWithChineseHeadersAndSkipsInvalidRows`、`importsJsonRecordsAndRepeatedImportIsIdempotentUpdate`。现有测试用内存 Map 模拟 Repository，真实 multipart、SQLite 和事务组合尚待第三批验证。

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

先读测试的准备数据，再读实际方法调用，最后读断言。JUnit 运行测试；AssertJ 核对结果；Mockito 模拟依赖。现有 [后端测试目录](../backend/src/test/java/com/healthmanager/service) 中的 Service 测试直接构造对象，不会启动完整 Spring 应用。

一个接口验证目标仍然是：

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

第三批需验证 `HTTP 上传 → 实际 Service → SQLite → 看板查询`，并验证同日更新、结构错误不写入等场景。[SqliteDataSourceConfig.dataSource](../backend/src/main/java/com/healthmanager/config/SqliteDataSourceConfig.java) 自定义了数据库路径；测试必须正确替换或排除它，并处理启动演示数据的影响，不能只修改一个标准 JDBC 属性就认为已隔离。临时数据库放在项目内，断言实际数据源路径；不得初始化 `data/health-manager.db`。

### 一个练习与验证

打开 [WearableImportServiceTest.importsJsonRecordsAndRepeatedImportIsIdempotentUpdate](../backend/src/test/java/com/healthmanager/service/WearableImportServiceTest.java)，给测试中的步数换一个合成数值，并同步修改对实际保存值的断言，然后运行该测试类。解释 `stored` Map 为什么能验证业务更新、为什么不能证明 SQLite 提交。完成后用 Git diff 检查练习改动，保留有效断言。

在 `backend` 目录按需要运行一个类：

```powershell
mvn -o -Dtest=WearableImportServiceTest test
```

`-o` 使用项目内已有依赖；缺少依赖时先说明并确认下载。前端改动在 `frontend` 目录运行 `npm run build`。构建通过证明代码能编译打包，不等于浏览器布局、真实上传和真实 AI 都已验证。

## 本轮范围与后续学习

第一批提供上述文档、日期和评分含义修正、来源展示及手动/设备运动字段说明。接口、健康规则和数据存储方式保持原契约。第二批再增加每日明细、查询天数联动、导入结果状态；第三批补 HTTP—SQLite 隔离测试。

尚待单独决定的业务问题：睡眠各阶段的一致性校验、时区名称校验、再次导入是否改为仅补充非空字段、不同设备评分是否可比，以及范围提醒和前端分段参考是否统一。本轮仅描述现状，不增设这些规则。

完成六章后，尝试不看代码回答：一条记录从页面保存到看板经历了哪些步骤？同日只重新导入步数会改变什么？为什么本地模型测试通过还不能说明真实供应商调用成功？回答时指出一处实际方法或断言作为依据。
