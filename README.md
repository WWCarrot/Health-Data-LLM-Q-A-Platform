# health-manager

本项目是一个本地单用户健康管理 MVP，包含 Spring Boot 3.5.9 后端和 Vue 3 前端，支持手动健康记录、手环 CSV/JSON 导入、趋势看板和可配置的 AI 生活方式顾问。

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

后端地址：`http://localhost:8080/api`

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

## 项目内文件位置

- 数据库：`data/health-manager.db`
- Maven 缓存：`.m2/maven-repository`
- npm 缓存：`.npm-cache`
- 上传临时目录：`backend/.runtime/upload-tmp`
- Tomcat 工作目录：`backend/.runtime/tomcat`
- AI 本地配置：`backend/config/application-local.yml`

上述运行数据、缓存、日志和本地配置不会提交到 Git。项目不会保存上传的手环原始文件。

## AI 顾问配置

复制 `backend/config/application-local.example.yml` 为 `backend/config/application-local.yml`，然后填写 AI 服务的 Base URL、API Key 和模型名称。

第一版使用 OpenAI-compatible Chat Completions 接口，默认 provider 名称为 `deepseek`。更换其他兼容服务时只需要修改本地配置，不需要修改代码。

AI Key 只在后端使用，不使用 `VITE_` 前端变量，也不会写入数据库或日志。AI 只提供睡眠、运动和恢复相关的生活方式建议，不能替代医生诊断。

后端通过 Spring AI `1.0.9` 的 `spring-ai-openai` 模块发送同步请求，继续使用项目原有的 `health.ai.*` 配置，不启用流式输出、工具调用、会话记忆或自动重试。Spring AI 依赖会沿用 `backend/.mvn/maven.config`，缓存到项目内 `.m2/maven-repository`。

## 手环文件导入

页面中的“导入手环文件”支持 CSV 和 JSON：

- CSV 第一行为表头，支持 UTF-8、UTF-8 BOM 和常见中文表头。
- JSON 可以是数组，也可以是 `{ "records": [] }`。
- 日期使用 `yyyy-MM-dd`。
- 睡眠时长使用小时数，例如 `7.5`；分钟字段使用整数；心率单位为 bpm；步数为步数；热量为 kcal。
- 文件最大 10 MB，最多 10,000 条记录。
- 一行至少包含日期和一个健康指标；无效行会被跳过并返回错误。
- 同一天重复导入会更新数据；API 同步数据优先于文件导入数据，文件导入优先于模拟数据。

标准模板位于：

- `docs/wearable-data-template.csv`
- `docs/wearable-data-template.json`
- `docs/wearable-data-fields.md`（字段、类型和单位说明）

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
