# health-manager

健康管理系统 MVP，包含 Spring Boot 3 后端与 Vue 3 前端。

## 运行

### 1. 启动后端

```powershell
cd backend
mvn spring-boot:run
```

后端服务运行于 `http://localhost:8080`，SQLite 数据库文件自动创建在项目根目录的 `data/health-manager.db`，不受 IDEA Working directory 设置影响。

### 2. 启动前端

```powershell
cd frontend
cmd /c npm install
cmd /c npm run dev
```

浏览器访问终端输出的地址，默认是 `http://localhost:5173`。

### 构建

```powershell
cd backend
mvn package

cd ..\frontend
cmd /c npm run build
```
