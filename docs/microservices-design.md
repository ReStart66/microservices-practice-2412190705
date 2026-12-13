# 汽车维修系统微服务拆分设计

## 拆分目标

保留仓库中的 `monolith/` 作为单体版本，在 `services/` 下拆出三个独立 Spring Boot 服务。每个服务拥有独立 Maven 工程、端口、数据库、账号和数据表，只通过 HTTP API 获取其他服务的信息。

## 服务边界

| 微服务 | 端口 | 独立数据库 | 数据表 | 职责 |
|---|---:|---|---|---|
| `vehicle-service` | 8081 | `vehicle_db` | `vehicles` | 车辆建档、车辆查询、车牌号唯一性 |
| `part-service` | 8083 | `part_db` | `parts` | 配件档案、库存查询、库存预留 |
| `work-order-service` | 8082 | `work_order_db` | `work_orders` | 维修工单、状态流转、跨服务流程编排 |

## 数据所有权

- `vehicle-service` 只访问 `vehicles`。
- `part-service` 只访问 `parts`。
- `work-order-service` 只访问 `work_orders`。
- `work_orders.vehicle_id` 与 `work_orders.part_id` 是逻辑引用，不建立跨库外键。
- 任何服务都不能直接访问其他服务的 Repository 或数据库表。

## 核心业务流程

1. 创建车辆。
2. 创建配件并设置库存。
3. 创建维修工单，提交 `vehicleId`、`partId` 和 `partQuantity`。
4. 工单服务先检查该车辆是否已有活跃工单。
5. 工单服务通过 HTTP 查询车辆服务，车辆不存在返回 404。
6. 工单服务通过 HTTP 请求配件服务预留库存，配件不存在返回 404，库存不足返回 409。
7. 工单服务保存本地工单，只保存车辆 ID、配件 ID 和数量。

## 服务调用关系

```mermaid
flowchart LR
    Client[Client] --> V[vehicle-service :8081]
    Client --> P[part-service :8083]
    Client --> W[work-order-service :8082]

    W -->|GET /api/vehicles/{id}| V
    W -->|POST /api/parts/{id}/reservations| P

    V --> VDB[(vehicle_db)]
    P --> PDB[(part_db)]
    W --> WDB[(work_order_db)]
```

## Nacos 服务发现配置（第 07 周）

三个服务均注册到同一 Nacos 默认命名空间和 `PERSONAL_GROUP`：

| 服务名 | 实例端口 | 注册中心 |
|---|---:|---|
| `vehicle-service` | 8081 | Nacos `PERSONAL_GROUP` |
| `part-service` | 8083 | Nacos `PERSONAL_GROUP` |
| `work-order-service` | 8082 | Nacos `PERSONAL_GROUP` |

`work-order-service` 使用 `DiscoveryClient` 动态查找实际实例：

```java
instances = discoveryClient.getInstances("vehicle-service");
baseUrl = instances.getFirst().getUri().toString();
```

调用方向和原业务路径保持不变：

- `GET vehicle-service /api/vehicles/{id}`
- `POST part-service /api/parts/{id}/reservations`

每次业务调用都会重新获取当前已知实例，不在启动时永久保存地址。实例列表为空时抛出依赖不可用异常并返回 `503`。`RestTemplate` 保留 3 秒连接超时和 5 秒读取超时。

已删除 `VEHICLE_SERVICE_URL`、`PART_SERVICE_URL` 以及 `services.vehicle-url`、`services.part-url` 固定地址配置。Compose 只保留 Nacos 注册中心地址、凭据和数据库配置。

## 失败处理

| 场景 | HTTP 状态 |
|---|---|
| 本地资源不存在 | 404 |
| 车辆不存在 | 404 |
| 配件不存在 | 404 |
| 配件库存不足 | 409 |
| 车辆已有活跃工单 | 409 |
| 依赖服务超时或不可用 | 503 |

## 一致性边界

本周采用顺序 HTTP 调用，不是分布式事务：

- `@Transactional` 只回滚本地数据库。
- 配件服务成功预留库存后，如果工单服务保存本地工单失败，可能出现“远端已预留、本地无工单”的窗口。
- 本周不实现消息、补偿、幂等去重或分布式事务，只做明确的失败处理和一致性说明。

## 第 09 周统一入口与认证服务

新增两个服务和独立数据边界：

| 服务 | 容器端口 | 独立数据库 | 职责 |
|---|---:|---|---|
| `gateway-service` | 8080 | 无 | 统一入口、JWT 验签、角色授权、可信身份头 |
| `user-service` | 8084 | `user_db` | 账号、BCrypt 密码哈希、JWT 签发 |

第 09 周后的调用关系：

```mermaid
flowchart LR
    Client[Client] -->|8080| Gateway[gateway-service]
    Gateway -->|/api/auth, /api/users| User[user-service]
    Gateway -->|/api/vehicles| Vehicle[vehicle-service]
    Gateway -->|/api/parts| Part[part-service]
    Gateway -->|/api/work-orders| WorkOrder[work-order-service]
    WorkOrder -->|OpenFeign| Vehicle
    WorkOrder -->|OpenFeign| Part
    User --> UserDB[(user_db)]
    Vehicle --> VDB[(vehicle_db)]
    Part --> PDB[(part_db)]
    WorkOrder --> WDB[(work_order_db)]
```

所有服务继续注册到 Nacos 默认命名空间的 `PERSONAL_GROUP`。网关通过 `lb://<service-name>` 路由，不使用固定容器 IP。8081、8082、8083、8084 不再发布到宿主机，只有网关和 Nacos 管理端口可从本机访问。

## 第 11 周异步消息扩展

新增 `notification-service`，拥有独立数据库 `notification_db`，只负责消费维修工单事件并保存门店通知。

| 服务 | 容器端口 | 独立数据库 | 职责 |
|---|---:|---|---|
| `notification-service` | 8085 | `notification_db` | 消费 `WorkOrderCreatedEvent`、幂等保存通知、提供通知查询 |

```mermaid
flowchart LR
    Client[Client] --> Gateway[gateway-service]
    Gateway --> WorkOrder[work-order-service]
    WorkOrder -->|保存并提交| WDB[(work_order_db)]
    WorkOrder -->|WorkOrderCreatedEvent| MQ[(RabbitMQ)]
    MQ --> Notification[notification-service]
    Notification --> NDB[(notification_db)]
```

工单服务仍负责车辆校验和配件预留；通知服务不直接访问车辆、配件或工单数据库。消息拓扑、JSON 示例和一致性边界见 `docs/messaging.md`。
