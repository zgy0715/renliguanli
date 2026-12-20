# 开发验证与回归

需要 Java 17+ **完整 JDK**、Maven 3.8+、Node.js 18/20/22+、npm；启动脚本使用 Bash 4.3+。建议使用当前 Node LTS 版本。安装使用已提交的 `frontend/package-lock.json`。

## 构建与后端测试

```bash
mvn -B -ntp -f backend/pom.xml verify
cd frontend
npm ci --no-audit --no-fund
npm run build
```

`npm run build` 会先执行 `vue-tsc --noEmit`，再打包。`ProductWorkflowTest` 使用独立 H2 测试库和事务回滚，覆盖员工写入/筛选、角色权限、工资发布与状态机、招聘状态、年假、参数与 HTTP 错误。`AttendanceMetricsTest` 验证统一考勤口径。

## 启动与浏览器测试

先在一个终端启动服务；云环境可覆盖内部端口，避免使用系统保留端口：

```bash
BACKEND_PORT=8090 FRONTEND_PORT=3000 bash ./start.sh
```

服务在演示数据播种完成、前端代理也通过健康请求后才报告就绪。可用 `curl -f http://127.0.0.1:3000/api/health` 检查，预期 `{"status":"READY"}`。

在另一个终端中：

```bash
cd frontend
npx playwright install chromium
npm run test:e2e
cd ..
node scripts/verify-assistant-api.mjs
```

已有兼容 Chromium 时可以复用，不必重复下载：

```bash
cd frontend
PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH=/usr/bin/chromium npm run test:e2e
```

浏览器测试默认访问 `http://127.0.0.1:3000`，可用 `HRMS_WEB_URL` 覆盖；助手 API 回归默认访问 `http://127.0.0.1:3000/api`，可用 `HRMS_API_URL` 覆盖。Vue/Vite 单独启动时可以设置 `API_PROXY_TARGET` 指向后端。

浏览器测试通过真实登录和页面操作验证四种角色、助手问数/历史、表单、分页、个人工资、手机导航、布局偏好、查询竞态及失败重试。另有跨 HTTP 请求的薪酬状态持久化检查。测试会在当前演示服务中创建再删除一个无业务记录的测试员工，并对**下一个月**生成演示薪酬；请仅在隔离演示/测试实例运行。重启默认 H2 演示服务会恢复种子数据。

Playwright HTML 报告位于 `frontend/playwright-report/`，失败截图/trace 和测试截图位于 `frontend/test-results/`，均不入库。查看报告可运行 `npx playwright show-report`。不要把带有认证请求的 trace 当作公开文件发布。

## 本次检查结果

- 后端 Maven verify：39 项，全部通过，无跳过。
- Vue TypeScript 检查与 Vite 生产构建：通过。
- 浏览器回归：17 项全部通过，无跳过（系统 Chromium，桌面及 390px 手机视口）。
- 助手 API 回归：31 PASS / 0 FAIL。
- 前端 npm audit：本次升级后 0 项告警；未执行后端漏洞数据库扫描。
- 工资分项 HTTP 对账：本月 57 份工资，分项不一致数量由 14 降至 0。
- 启动脚本：已验证端口覆盖、就绪请求，以及停止后两个应用端口释放；仍需在目标部署环境配置 Java/Maven 的网络代理、受信任 CA 和可写依赖缓存。

本次使用 JDK 21、Maven 3.9.9、Node 24 和系统 Chromium。未运行 MySQL 或其他真实外部服务的集成测试。旧的 `scripts/debug-*.mjs`、`ui-smoke.mjs` 包含 Windows Edge 路径和历史端口，新的日常浏览器回归以 `frontend/e2e` 为准。
