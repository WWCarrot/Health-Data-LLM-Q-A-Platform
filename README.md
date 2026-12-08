# health-manager

本项目定位为“健康数据管理与大模型辅助问答”，是一个本地单用户学习项目。包含 Spring Boot 3.5.9 后端和 Vue 3 前端，支持手动健康记录、标准 CSV/JSON 手环数据导入、趋势看板和可配置的 AI 生活方式顾问。

## 运行环境

- Java 21
- Maven 3.9.16
- Node.js 22+

项目不要求重新安装 JDK、Maven 或 Node。后端 Maven 本地仓库由 `backend/.mvn/maven.config` 指向项目内的 `.m2/maven-repository`，前端 npm 缓存由 `frontend/.npmrc` 指向项目内的 `.npm-cache`。

## 启动

### 后端

```powershell
cd backend
mvn spring-boot:run
```

后端接口前缀：`http://localhost:8080/api`。检查后端请打开 [看板接口](http://localhost:8080/api/dashboard?days=14)，正常返回 JSON。`http://localhost:8080/` 和 `/api/` 没有首页路由，返回 404 不代表后端没有启动。

### 前端

```powershell
cd frontend
npm run dev
```

前端默认地址：`http://localhost:5173`

如果本机没有 `frontend/node_modules`，再执行以下命令；缓存仍会写入项目目录：

```powershell
npm install --cache ..\.npm-cache
```

## 第一次体验

先启动前后端，打开 [前端页面](http://localhost:5173/)，同时在浏览器开发者工具中打开 Network（网络）面板。完整阅读路线见 [学习指南](docs/learning-guide.md)，每章都有实际方法、请求示例、观察点、练习和验证方式。

页面录入和导入会写入 `data/health-manager.db`。请使用合成数据在用于练习的数据库上体验；已经保存日常健康数据时，可以先只读查看接口，或运行下文的隔离接口测试，自动验证 HTTP—SQLite—看板链路而不改动日常数据库。

1. **看日期和来源**：概览展示查询范围内最近一条记录，日期以页面标注为准。`演示数据` 是模拟记录；`混合手环来源` 表示查询范围内存在多种手环来源。
2. **保存手动记录**：选择练习当天，录入体重 `65.5 kg`、强度 `3`、时长 `30 分钟`。观察 `POST /api/health-logs` 返回 `204`，随后 `GET /api/dashboard` 刷新数据。`204` 表示成功且没有响应正文。
3. **观察更新**：同一天把体重改为 `66.0 kg` 再保存，在看板响应的 `records` 中找到该日期，确认体重更新。同一天的手动记录按日期更新。
4. **导入标准文件**：在导入区域下载 CSV/JSON 模板，把固定的示例日期改为练习当天或当前查询范围内的日期，再选择文件。页面区分“导入成功”“部分导入成功”和“没有记录写入”；核对新增、更新、跳过和错误行，不能只看进度 100%。
5. **核对每日明细**：在表格中找到录入/导入日期，横向滚动查看指标和单位；点击一行可联动睡眠卡片和圆环。`--` 表示缺失，`0` 是实际数值；设备活动分钟与手动运动分钟是不同字段。
6. **切换查询范围**：顶部选择最近 7/14/30/90 天，观察 Network 中 `days`、表格、图表及规则提醒同步更新。默认 14 天；范围外的导入记录已保存，但不会出现在当前查询中。查询失败会保留上次结果并提示，不会将旧结果标成新范围。
7. **理解评分和提醒**：圆环显示记录中的 `sleepScore`，单位为分，不是恢复百分比。评分分段是前端参考说明，规则提醒由后端根据当前查询范围生成，具体依据日期见提醒内容。
8. **阅读 AI 流程**：从学习指南追踪系统提示词、问题和后端健康上下文。咨询使用最近一次成功查询的天数；旧回答保留提交时的范围。AI 未配置时返回明确错误；真实咨询会向配置的供应商发送问题和健康数据，调用应在确认后进行。

### 分批学习与交付

| 批次 | 内容 | 验收目标 |
| --- | --- | --- |
| 第一批（已完成） | 本 README、学习指南、导入说明、日期/评分/来源/运动字段展示修正 | 六条学习路线可追踪，展示不混淆日期、评分和数据来源 |
| 第二批（已完成） | 每日明细、日期范围与 AI 联动、导入结果状态 | 可核对现有响应的指标，区分全部成功、部分成功和零写入 |
| 第三批（已完成） | HTTP—SQLite—看板隔离测试及相应练习 | 13 项接口测试验证持久化、覆盖、优先级、事务回滚、模板和配置隔离 |

## 项目内文件位置

- 数据库：`data/health-manager.db`
- Maven 缓存：`.m2/maven-repository`
- npm 缓存：`.npm-cache`
- 上传临时目录：`backend/.runtime/upload-tmp`
- Tomcat 工作目录：`backend/.runtime/tomcat`
- 隔离接口测试数据库、上传临时文件和 SQLite 本地库：`backend/target/integration-tests/health-api-*`
- AI 本地配置：`backend/config/application-local.yml`

上述运行数据、缓存、日志和本地配置不会提交到 Git。项目不会保存上传的手环原始文件。

## AI 顾问配置

复制 `backend/config/application-local.example.yml` 为 `backend/config/application-local.yml`，然后填写 AI 服务的 Base URL、API Key 和模型名称。

第一版使用 OpenAI-compatible Chat Completions 接口，默认 provider 名称为 `deepseek`。更换其他兼容服务时只需要修改本地配置，不需要修改代码。

AI Key 只在后端使用，不使用 `VITE_` 前端变量，也不会写入数据库或日志。AI 只提供睡眠、运动和恢复相关的生活方式建议，不能替代医生诊断。

后端通过 Spring AI `1.0.9` 的 `spring-ai-openai` 模块发送同步请求，继续使用项目原有的 `health.ai.*` 配置，不启用流式输出、工具调用、会话记忆或自动重试。Spring AI 依赖会沿用 `backend/.mvn/maven.config`，缓存到项目内 `.m2/maven-repository`。

## 手环文件导入

页面中的“导入手环文件”提供模板下载，支持 CSV 和 JSON：

- CSV 第一行为表头，支持 UTF-8、UTF-8 BOM 和常见中文表头。
- JSON 可以是数组，也可以是 `{ "records": [] }`。
- 日期使用 `yyyy-MM-dd`。
- 睡眠时长使用小时数，例如 `7.5`；分钟字段使用整数；心率单位为 bpm；步数为步数；热量为 kcal。
- 文件最大 10 MB，最多 10,000 条记录。
- 一行至少包含日期和一个健康指标；无效行会被跳过并返回错误。
- 同一天重复导入会更新整条手环记录；后一个文件未提供的指标也会覆盖为缺失值，不是只补充非空字段。手动记录保存在另一张表，不受该更新影响。
- 同一个文件内同一天有多条有效记录时采用最后一条，并返回警告。新增/更新数量按最终处理的日期统计，不一定等于文件行数。
- 来源优先级为 `PROVIDER_API > FILE_IMPORT > SIMULATED`。`PROVIDER_API` 是预留数据来源，当前没有具体手环品牌云同步功能。
- 导入接口可能返回 `200`，但没有任何有效行写入；请检查 `imported + updated`、`skipped`、`errors` 和 `warnings`，不能只看 HTTP 状态。

标准模板位于：

- `docs/wearable-data-template.csv`
- `docs/wearable-data-template.json`
- [字段说明](docs/wearable-data-fields.md)（单位、校验范围、中文别名和覆盖规则）

后端接口：`POST /api/wearable-data/import`，字段名为 `file`。

## API

- `GET /api/dashboard?days=14`：获取看板数据。
- `POST /api/health-logs`：保存体重和运动手动记录。
- `POST /api/ai/consult`：根据最近健康数据进行单轮 AI 咨询。
- `POST /api/wearable-data/import`：导入 CSV/JSON 手环数据。
- `POST /api/wearable-data/regenerate?days=14`：重新生成演示数据，只影响 `SIMULATED` 数据。

## 构建和测试

```powershell
cd backend
mvn test

cd ..\frontend
npm run build
```

如果 Maven 缓存中缺少依赖，确认下载时请确保 Maven 使用项目内的 `.m2/maven-repository`，不要改回用户目录下的默认缓存。

AI 模型客户端的异常测试使用本地合成 HTTP 服务，不需要真实 API Key。真实模型联调需要在 `backend/config/application-local.yml` 中配置 Key，并且不会把 Key 放入前端或日志。

学习时可只运行相关测试，例如在 `backend` 目录执行：

```powershell
mvn -o -Dtest=HealthDashboardServiceTest test
```

`-o` 使用项目已有缓存；依赖不齐时先确认缺少内容再下载。Service 测试主要使用模拟 Repository，模型客户端测试使用本地 HTTP 服务，不需要真实模型密钥。

验证真实 Controller、multipart 上传、JPA 持久化和看板查询，可只运行隔离接口测试：

```powershell
mvn -o "-Dtest=HealthApiIntegrationTest" test
```

[HealthApiIntegrationTest](backend/src/test/java/com/healthmanager/integration/HealthApiIntegrationTest.java) 使用随机本地端口、独立测试应用和 [测试配置](backend/src/test/resources/application-integration-test.yml)，不加载正式数据源、启动演示初始化器或 AI 本地配置。测试数据库与运行文件全部放在 `backend/target/integration-tests`，并断言实际 JDBC 路径。原有 22 项回归测试及新增 13 项接口测试均通过；前端构建与两个模板的开发模式下载检查通过。模板内是同日期的合成示例，按当前日期修改后可练习导入。真实品牌导出文件、浏览器视觉验收和真实模型联调仍未验证，不能用合成测试替代这些结论。
