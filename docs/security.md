# API 网关与认证授权设计

## 目标

系统从第 09 周起只通过 `gateway-service` 的 `8080` 端口对外提供业务 API。`vehicle-service`、`part-service`、`work-order-service` 和 `user-service` 的端口只在 Compose 内部网络中可见，作为 Nacos 实例端口使用，不再发布到宿主机。

## 组件与端口

| 组件 | 容器端口 | 宿主机端口 | 职责 |
|---|---:|---:|---|
| `gateway-service` | 8080 | 8080 | 统一入口、JWT 验签、角色判断、身份头处理 |
| `user-service` | 8084 | 不发布 | 账号、BCrypt 密码校验、JWT 签发 |
| `vehicle-service` | 8081 | 不发布 | 车辆业务 |
| `part-service` | 8083 | 不发布 | 配件与库存业务 |
| `work-order-service` | 8082 | 不发布 | 工单与跨服务流程 |
| `nacos` | 8848 / 9848 / 8080 | 8848 / 9848 / 18080 | 服务注册与发现、管理控制台 |

## 网关路由

| 路径 | 目标服务 | 鉴权 |
|---|---|---|
| `/api/auth/**`、`/api/users/**` | `lb://user-service` | 登录接口公开，其他接口受保护 |
| `/api/vehicles/**` | `lb://vehicle-service` | 受保护；创建车辆仅 `ADMIN` |
| `/api/parts/**` | `lb://part-service` | 受保护；创建配件仅 `ADMIN` |
| `/api/work-orders/**` | `lb://work-order-service` | 受保护，`ADMIN` 和 `SERVICE_ADVISOR` 可用 |

路由目标使用 Nacos 服务名，不写容器 IP。网关本地还提供公开健康接口 `GET /api/health`。

## 认证流程

```mermaid
sequenceDiagram
    participant Client
    participant Gateway as gateway-service
    participant User as user-service
    participant Service as business-service

    Client->>Gateway: POST /api/auth/login
    Gateway->>User: 转发登录请求（先删除伪造身份头）
    User->>User: 查询账号并校验 BCrypt 哈希
    User-->>Gateway: JWT + username + role
    Gateway-->>Client: 200 登录响应

    Client->>Gateway: GET /api/vehicles + Bearer JWT
    Gateway->>Gateway: 验证签名、有效期和必要声明
    Gateway->>Gateway: 删除客户端身份头并写入可信身份头
    Gateway->>Service: 转发业务请求
    Service-->>Client: 业务响应
```

JWT 使用 HS512 签名，至少保存以下声明：

- `sub`：账号 ID
- `username`
- `displayName`
- `role`
- `iat`
- `exp`，有效期为 1 小时

签名密钥只从环境变量 `JWT_SECRET` 读取，必须是 Base64 编码且解码后至少 64 字节。仓库只提交 `.env.example` 占位符，不提交真实密钥或令牌。

## 角色与权限

| 账号 | 角色 | 权限 |
|---|---|---|
| `admin` | `ADMIN` | 读取全部业务数据；创建、取消工单；停用账号；归档车辆和配件 |
| `advisor` | `SERVICE_ADVISOR` | 读取全部业务数据；创建、完成和取消工单；不能管理账号或删除车辆、配件 |

测试密码不写入代码或文档，由本地 `.env` 中的 `DEMO_ADMIN_PASSWORD` 和 `DEMO_ADVISOR_PASSWORD` 提供。首次启动时由 `DemoAccounts` 使用 BCrypt 哈希后写入 `user_accounts` 表。

## 身份头防伪

客户端可能自行发送以下请求头：

```text
X-User-Id
X-Username
X-User-Role
X-Display-Name
```

网关在读取 JWT 之前先删除全部同名请求头。只有 JWT 验签成功后，才根据可信声明重新写入：

```text
X-User-Id: <sub>
X-Username: <username>
X-User-Role: <ADMIN|SERVICE_ADVISOR>
X-Display-Name: <displayName>
```

因此客户端伪造 `X-User-Role: ADMIN` 不会改变授权结果。自动化测试覆盖了“顾问携带伪造 ADMIN 头创建车辆仍返回 403”的场景。

## 状态码

| 场景 | 状态码 |
|---|---|
| 登录成功 | 200 |
| 用户名或密码错误 | 401 |
| 缺少、过期或签名错误的 JWT | 401 |
| JWT 有效但角色不足 | 403 |
| 请求资源不存在 | 404 |
| 业务冲突或库存不足 | 409 |
| 依赖服务不可用 | 503 |

## 下游绕过防护

Compose 只发布网关、Nacos 控制台和 Nacos SDK 所需端口，不发布 8081、8082、8083、8084。宿主机访问 `http://localhost:8081/api/vehicles` 会连接失败，业务请求必须从 `http://localhost:8080` 进入。

网关会清理不可信身份头。生产环境还应进一步使用 Kubernetes NetworkPolicy、安全组或 mTLS，使下游服务只接受网关和明确允许的服务间调用；不能把“服务位于内网”作为唯一的长期安全边界。
## 删除与归档权限

- `GET /api/users`、`PATCH /api/users/{id}/disable`：仅 `ADMIN`。
- `DELETE /api/vehicles/{id}`、`DELETE /api/parts/{id}`：仅 `ADMIN`。
- `POST /api/work-orders/{id}/cancel`：`ADMIN` 和 `SERVICE_ADVISOR`。
- `GET /api/users/me`：两种角色均可访问。

服务顾问即使伪造管理员身份头，网关仍会按 JWT 中的真实角色返回 `403`。
