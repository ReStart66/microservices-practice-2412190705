# 第 09 周：API 网关与认证授权

## 1. API Gateway

### 实现

新增独立 Maven / Spring Boot 工程：

```text
services/gateway-service
```

统一入口端口为 `8080`，路由配置位于：

```text
services/gateway-service/src/main/resources/application.yml
```

共配置 4 条业务路由：

| 路径 | 目标服务 |
|---|---|
| `/api/auth/**`、`/api/users/**` | `lb://user-service` |
| `/api/vehicles/**` | `lb://vehicle-service` |
| `/api/parts/**` | `lb://part-service` |
| `/api/work-orders/**` | `lb://work-order-service` |

网关还提供公开健康检查：

```bash
curl -i http://localhost:8080/api/health
```

实际结果：`HTTP 200`，响应为：

```json
{"status":"UP","service":"gateway-service"}
```

启动与检查命令：

```bash
docker compose up -d
docker compose ps
```

实际状态中只有 `gateway-service` 映射宿主机 `127.0.0.1:8080`；四个业务服务仅显示容器内端口。

## 2. 认证服务

### 实现

新增：

```text
services/user-service
```

主要代码：

- `Account`：账号实体，保存用户名、BCrypt 哈希、角色和显示名。
- `AccountRepository`：使用 Spring Data JPA 查询账号。
- `AuthController`：登录、BCrypt 校验、JWT 签发。
- `DemoAccounts`：从环境变量读取初始密码，以 BCrypt 哈希写入数据库。
- `PasswordConfig`：统一的 BCrypt 编码器。
- `UserController`：验证网关注入的可信身份头。

账号和角色：

| 用户名 | 角色 | 密码来源 |
|---|---|---|
| `admin` | `ADMIN` | 本地 `.env` 的 `DEMO_ADMIN_PASSWORD` |
| `advisor` | `SERVICE_ADVISOR` | 本地 `.env` 的 `DEMO_ADVISOR_PASSWORD` |

登录命令：

```bash
curl -i -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"<从本地 .env 读取的密码>"}'
```

实际结果：`200 OK`，返回 `tokenType=Bearer`、`expiresIn=3600` 和角色 `ADMIN`。数据库不保存明文密码，JWT 使用 HS512 和 `JWT_SECRET` 签名。

数据库实际检查结果显示，`admin` 的角色为 `ADMIN`、`advisor` 的角色为 `SERVICE_ADVISOR`，两个账号的 `password_hash` 均以 BCrypt 前缀 `$2a$` 开头，并且与本地环境变量中的明文密码直接比较结果为 false。

## 3. 网关鉴权

### 规则

- 未携带 Token 访问 `/api/vehicles`：返回 `401`。
- 使用有效 Token 访问受保护接口：返回 `200`。
- `advisor` 创建车辆或配件：返回 `403`。
- `admin` 创建车辆或配件：返回 `201`。
- 网关在验签前删除客户端伪造的 `X-User-*` 身份头，验签后写入可信身份头。

实际验证：

| 请求 | 结果 |
|---|---|
| `GET /api/vehicles`，无 Token | 401 |
| `GET /api/vehicles`，无 Token，但伪造 `X-User-Role: ADMIN` | 401 |
| `POST /api/auth/login`，`admin` | 200 |
| `GET /api/vehicles`，`ADMIN` Token | 200 |
| `GET /api/work-orders`，`SERVICE_ADVISOR` Token | 200 |
| `GET /api/users/me`，`SERVICE_ADVISOR` Token | 200，返回 `username=advisor`、`role=SERVICE_ADVISOR` |
| `POST /api/vehicles`，`SERVICE_ADVISOR` Token + 伪造 ADMIN 头 | 403 |
| `POST /api/vehicles`，`ADMIN` Token | 201 |
| 宿主机访问 `http://localhost:8081/api/vehicles` | 连接失败，端口未发布 |

网关返回的未登录响应示例：

```json
{"status":401,"error":"missing_token","message":"请先登录"}
```

越权响应示例：

```json
{"status":403,"error":"forbidden","message":"当前角色无权执行此操作"}
```

完整设计见 `docs/security.md`。

## 4. 测试脚本

从仓库根目录执行：

```bash
bash scripts/auth-test.sh
```

脚本依次验证：

1. 网关健康接口无需登录即可访问。
2. 未登录访问受保护接口返回 401。
3. 只有伪造身份头、没有 JWT 也返回 401。
4. 管理员和服务顾问均可登录并获得对应角色。
5. 有效 Token 可访问受保护接口。
6. 服务顾问伪造 ADMIN 头后创建车辆仍返回 403。
7. 管理员创建车辆返回 201。
8. 下游 8081 端口没有发布到宿主机。
9. 最后输出 `AUTH TEST PASSED` 并返回退出码 0。

实际执行结果：

```text
PASS: gateway health without token -> 200
PASS: protected business API without token -> 401
PASS: forged identity headers without JWT -> 401
PASS: admin login -> 200
PASS: advisor login -> 200
PASS: admin reads protected vehicle API -> 200
PASS: advisor reads protected work-order API -> 200
PASS: gateway-injected user identity -> 200
PASS: advisor cannot create vehicle (forged admin header ignored) -> 403
PASS: admin creates vehicle -> 201
PASS: downstream port 8081 is not published
AUTH TEST PASSED
```

单元测试：

```bash
cd services/gateway-service
mvn test

cd ../user-service
mvn test
```

测试结果均为 `BUILD SUCCESS`：`gateway-service` 4 个测试、`user-service` 2 个测试，覆盖 JWT 签发、错误密码、401、403、伪造身份头替换和公开路径。

原有服务回归脚本也已改为经网关鉴权访问：

```bash
bash scripts/smoke-test.sh
bash scripts/e2e-test.sh
```

两个脚本均实际执行通过。

## 截图

- `screenshots/01-gateway-routes-code.png`：网关端口和 4 条路由。
- `screenshots/02-jwt-filter-code.png`：身份头重写和 ADMIN 专属接口判断。
- `screenshots/02b-jwt-verification-code.png`：JWT 验签、角色读取、401/403 分支和可信身份头注入。
- `screenshots/03-auth-runtime.png`：401、登录、200、403、201、端口隔离和脚本退出码。
- `screenshots/04-nacos-registration.png`：Nacos `PERSONAL_GROUP` 服务注册结果。
## 5. 删除与归档

在认证授权基础上补充了业务删除保护：

- 登录账号只停用，不物理删除；管理员不能停用自己或最后一个管理员。
- 车辆存在活跃工单时不能删除，否则执行软删除。
- 配件存在库存预留时不能删除；释放后可以软删除。
- 工单只允许从 `CREATED` 状态取消，取消时释放配件预留。
- 配件预留以工单 ID 作为幂等键，重复释放和重复取消不会重复修改库存。
- 创建工单时如果本地保存失败，会尝试补偿释放已经完成的远端预留。

实际验证结果：

- 服务顾问查看账号列表返回 `403`。
- 管理员查看账号列表返回 `200`。
- 管理员停用自己返回 `409`。
- 服务顾问删除车辆返回 `403`。
- 管理员软删除无活跃工单车辆返回 `204`，随后查询返回 `404`。
- 有库存预留的配件删除返回 `409`。
- 工单取消返回 `200`，状态变为 `CANCELLED`。
- 重复取消仍返回 `200`，配件预留数量只释放一次。
- 取消后配件预留数量从 `2` 恢复为 `0`。
- 配件无预留后软删除返回 `204`，随后查询返回 `404`。
- `e2e-test.sh` 最终输出 `E2E TEST PASSED`。

详细设计见 `docs/deletion-archive.md`。
