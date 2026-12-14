# 过关 Preflight

> 基于可配置验收清单的课程作业提交前自检平台
> Vue 3 + Spring Boot 3 + MySQL 8 ｜ 已本地跑通 ｜ 可部署上线

---

## 一句话

**学生交作业前先自己评一遍，系统按老师给的清单逐条检查，当场给红黄绿；老师这边看到的是全班哪一条最卡。**

---

## 为什么不是"又一个管理系统"

| 极域电子教室能做 | 做不到 |
| --- | --- |
| 广播、监控、锁定、文件分发、电子举手 | 管不了"你这份作业能不能跑"；下课清零，无跨课沉淀 |

**Preflight 落在极域的结构性盲区里**：它管学生屏幕，管不了学生产物的技术合格性；它实时，但它不沉淀。

三个真实痛点：

1. **学生交上去才知道错** —— 机械性错误（端口没改、数据库脚本没交、`node_modules` 提交了、README 没写启动步骤）占比极高，但要等一周才知道
2. **教师在当人肉日志解析器** —— 同一个错误在三十份作业里出现三十次
3. **班级共性缺陷看不见** —— 教师无法回答"这次全班到底卡在哪一条"，教学改进靠印象

---

## 现在能做什么（已实测）

```
教师：注册 → 建课（生成 6 位课程码）→ 建作业 → 写 YAML 清单 → 发布
学生：凭码加入 → 看"这次会检查什么" → 拖入 zip → 实时看进度 → 看红绿报告
教师：看全班分布图 → 拿到"下节课该讲什么"的一句话建议
```

实测数据（合格 / 不合格工程各一份）：

| 提交 | 得分 | 结果 |
| --- | --- | --- |
| good.zip | **100** | 5 条全通过，编译检查真实执行 1.85s |
| bad.zip | **50** | 编译、数据源通过；README、node_modules、建表脚本 3 条失败 |

---

## 技术栈

| 层 | 选型 |
| --- | --- |
| 前端 | Vue 3.4 + Vite 5 + Vue Router 4 + Pinia 2 + ECharts 5 |
| 后端 | Spring Boot 3.2.5 + Java 17 + MyBatis 3.0.3 |
| 数据库 | MySQL 8.0（utf8mb4，9 张表） |
| 执行器 | `ProcessBuilder`（argv 数组，不经 shell）+ 可选 Docker 沙箱 |
| 鉴权 | JWT（jjwt 0.12.5）+ BCrypt |
| 部署 | nginx + systemd（阿里云 2C2G） |
| CI/CD | GitHub Actions |

---

## 目录

```
Preflight/
├─ docs/                       设计文档
│   ├─ 01-需求规格说明书.md     28 条功能、架构、安全、验收标准
│   ├─ 02-接口清单.md           29 个接口
│   ├─ 03-清单规范.md           YAML 格式、6 类检查、路径安全
│   ├─ 04-数据库设计.md         9 张表 + 关键查询
│   └─ 05-本地开发与常见问题.md  启动步骤 + 真实踩坑记录
├─ backend/                    Spring Boot 3.2.5
│   └─ src/main/java/com/preflight/
│       ├─ checker/            检查执行器（策略模式，可扩展）
│       │   ├─ CheckExecutor.java      接口
│       │   ├─ SpecParser.java         清单解析与三层校验
│       │   ├─ SafeUnzipper.java       防 zip slip / zip 炸弹
│       │   └─ executors/              command / file / git
│       ├─ controller/  service/  mapper/  entity/
│       └─ config/             安全、跨域、线程池
├─ frontend/                   Vue 3 + Vite
│   └─ src/
│       ├─ views/student/      课程、作业上传、检查报告
│       └─ views/teacher/      课程、清单编辑器、分布大屏
├─ sql/schema.sql              可直接执行
├─ scripts/                    端到端验证 + 静态服务器
├─ deploy/                     nginx / systemd / deploy.sh
└─ .github/workflows/          CI/CD
```

---

## 快速启动

```bash
# 1. 建库建表
mysql -u root -p < sql/schema.sql

# 2. 后端（端口 8083）
cd backend && mvn spring-boot:run

# 3. 前端（端口 5174）
cd frontend && npm install && npm run dev

# 4. 验证
node scripts/e2e-full.mjs
```

详细步骤和常见问题见 [05-本地开发与常见问题](docs/05-本地开发与常见问题.md)。

**演示账号**：`teacher@demo.com` / `Teacher123`，`stu1@demo.com` / `Student123`

> ⚠️ 项目路径不能含中文，否则 Vite 会报 `Failed to load url /src/main.js`。
> 已在中文目录下就用 junction 映射到英文路径，文档里有做法。

---

## 核心技术决策（答辩要点）

### 为什么用轮询而不是 SSE / WebSocket

检查是重任务（含 `mvn` 编译，分钟级），学生不需要毫秒级进度。2 秒轮询足够，比长连接简单一个数量级，**且响应报文短小，对弱网更友好**——尤其适合运营商回收长连接的教学网络环境。

### 为什么清单要版本化

作业发布后教师可能发现某条检查写错。若覆盖，已跑过的历史结果失去解释依据。版本化后 `pf_submission.spec_id` 记录当时用的版本，成绩可追溯、可复议。

### 为什么 `pf_check_stat` 要冗余

教师端分布图是最热查询。每次提交完成后增量更新（`fail_count + 1`），查询变成单表单行读取，O(1)。否则每次都要扫全表 `pf_check_result` 聚合。

### 检查器四层安全

1. **发布时**过滤黑名单命令（`rm`/`curl`/`shutdown`…）
2. **执行时**用 `ProcessBuilder` 传 argv 数组，不经 shell —— 杜绝 `;` `|` 注入
3. **路径**一律校验必须在提交包内，`..` / 盘符 / 绝对路径全拒绝
4. **Docker**（可选）限 1 核 512MB、`--network none`、只挂载工作目录、超时 `kill -9`

### 降级链（环境问题不算学生的错）

| 依赖挂了 | 表现 |
| --- | --- |
| 命令不存在 | 该条记 `skipped`，附"环境缺少 mvn"，不计入通过率分母 |
| Docker | `command` 类标记 `skipped`，其余检查照常 |
| AI | 返回内置规则建议，页面标注"规则模式"，HTTP 仍 200 |
| 数据库 | 启动失败，健康检查 503（不做缓存降级，宁可挂得明白） |

### 可扩展性

新增检查类型只需实现 `CheckExecutor` 接口并注册为 Spring Bean，调度器不改一行代码。

---

## 部署

### 端口

| 用途 | 端口 | 监听 |
| --- | --- | --- |
| 对外 | 1003 | `0.0.0.0`（nginx） |
| 后端 | 8083 | `127.0.0.1` |

### 步骤

```bash
# 服务器上
mkdir -p /opt/preflight
useradd -r -s /usr/sbin/nologin preflight || true
chown -R preflight:preflight /opt/preflight

cp deploy/nginx-preflight.conf /etc/nginx/sites-available/preflight
ln -s /etc/nginx/sites-available/preflight /etc/nginx/sites-enabled/
cp deploy/preflight.service /etc/systemd/system/
cp deploy/deploy.sh /opt/preflight/

# 改 deploy/preflight.service 里的 DB_PASSWORD / JWT_SECRET 再往下走
systemctl daemon-reload && systemctl enable preflight
nginx -t && systemctl reload nginx
```

### 运维清单

- 安全组只开 1003；MySQL `bind-address = 127.0.0.1`
- 密码走环境变量，不进仓库
- 日志 `journalctl -u preflight -f`
- `mysqldump` 每日 03:00 cron，保留 7 天
- 每日 04:00 清理 7 天前工作目录
- 健康检查 `GET /api/health` 返回 `{db, docker, queueSize}`
- 故障演练：`systemctl stop preflight` → 重启恢复，`deploy.sh` 自带健康检查失败回滚

### ⚠️ 部署前必做

服务器 `47.119.47.108` 有"入方向小包能通、大包回不来"的历史问题。**先在服务器本机验证**：

```bash
curl -I http://127.0.0.1:8083/api/health
```

本机通再测公网。Preflight 是短连接轮询，比 SSE 更能容忍这种网络，但**上传 20MB zip 会直接暴露带宽问题**，务必提前测。

---

## CI/CD

push main → `mvn package` + `npm run build` → scp 到服务器 → `deploy.sh`（备份 → 重启 → 健康检查 → 失败回滚）→ `nginx -s reload`。

需要的 Secrets：`SERVER_HOST`、`SERVER_USER`、`SERVER_SSH_KEY`、`SERVER_PORT`（可选）。

**答辩演示**：改一行前端文案 → push → 刷新线上已变。

---

## 开发过程中真实踩到的坑

这些已写进 [05-本地开发与常见问题](docs/05-本地开发与常见问题.md)，答辩时讲得出细节：

1. **`@Transactional` + 线程池 = 查不到数据**。上传接口开事务后立即投递任务，执行线程按 id 查不到未提交的记录 → 报"提交不存在"。去掉事务解决。
2. **`MAVEN_OPTS` 只收 JVM 参数**。放 `-B` 进去报 `Unrecognized option: -B`，必须走 `MAVEN_ARGS`。
3. **Windows 上 `mvn` 是 `mvn.cmd`**。`ProcessBuilder` 直接执行报 `error=193`，得先解析出 `.cmd` 再用 `cmd /c` 包裹。
4. **中文路径打垮两个组件**。mysqld 把含中文的路径截断，Vite 直接加载不了模块。都是靠英文 junction / `subst` 绕过的。
5. **`mvn` 写 `~/.m2` 被拒**。受限账户下要显式 `-Dmaven.repo.local`，否则编译检查全部失败。

---

## 排期

| 天 | 任务 | 状态 |
| --- | --- | --- |
| D1 | SRS、接口清单、清单规范、ER 图、DDL | ✅ |
| D2 | 建表、骨架、JWT 鉴权、统一返回与全局异常 | ✅ |
| D3 | 课程 / 作业 / 成员 CRUD | ✅ |
| D4 | 检查执行器（静态检查 + 队列 + 进度）+ 上传解压安全 | ✅ |
| D5 | command 检查 + 结果页 + 教师分布 | ✅ |
| D6 | 前端全部页面 + 部署配置 + CI/CD | ✅ |
| D7 | 拿自己历史作业当测试集实跑，出课后报告 | 待做 |

D7 是"落地"唯一的硬证明：跑出来的红灯是真红灯，分布图是真数据。
