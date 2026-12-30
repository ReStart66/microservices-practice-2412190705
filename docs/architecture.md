# 汽车维修保养微服务系统架构说明

## 1. 项目概述

本项目是一个汽车维修保养管理系统，采用 Spring Boot、Spring Cloud、Nacos、OpenFeign、RabbitMQ、MySQL 和 Docker Compose 实现微服务化部署。

系统围绕车辆、配件、维修工单、用户和通知等业务进行拆分。客户端只访问网关，业务服务通过服务发现和服务间调用协同完成业务流程。

## 2. 整体架构

```mermaid
flowchart TD
    Client[客户端或 Apifox] --> Gateway[gateway-service :8080]
    Gateway --> User[user-service :8084]
    Gateway --> Vehicle[vehicle-service :8081]
    Gateway --> Part[part-service :8083]
    Gateway --> Order[work-order-service :8082]
    Gateway --> Notice[notification-service :8085]
    Order --> Vehicle
    Order --> Part
    Order --> MQ[RabbitMQ]
    MQ --> Notice
    Nacos[Nacos :8848] -.服务注册与发现.-> Gateway
    Nacos -.服务注册与发现.-> User
    Nacos -.服务注册与发现.-> Vehicle
    Nacos -.服务注册与发现.-> Part
    Nacos -.服务注册与发现.-> Order
    Nacos -.服务注册与发现.-> Notice
```

网关通过 `lb://服务名` 路由到业务服务。Nacos 保存服务实例信息，OpenFeign 根据服务名发起服务间调用，RabbitMQ 负责异步事件传递。

## 3. 服务职责

| 服务 | 主要职责 | 内部端口 | 数据库 |
|---|---|---:|---|
| `gateway-service` | 统一入口、JWT 校验、路由转发、负载均衡 | 8080 | 无独立业务库 |
| `user-service` | 登录、JWT 签发、用户查询和禁用 | 8084 | `user_db` |
| `vehicle-service` | 车辆新增、查询和删除 | 8081 | `vehicle_db` |
| `part-service` | 配件管理、库存预留、库存释放和删除 | 8083 | `part_db` |
| `work-order-service` | 创建、查询、完成和取消维修工单 | 8082 | `work_order_db` |
| `notification-service` | 消费工单事件并保存通知 | 8085 | `notification_db` |

项目还包含一个 `monolith` 目录，用于课程前期单体应用实践。微服务部署主要使用 `services` 目录下的六个服务。

## 4. 基础设施组件

### 4.1 Nacos

Nacos 同时承担服务注册中心和配置中心的作用：

- 业务服务启动后向 Nacos 注册服务名、IP 地址和端口。
- 网关按照服务名发现实例，不需要写死业务服务 IP。
- OpenFeign 使用服务名调用远程服务。
- 部分配置从 `nacos-config` 目录对应的配置文件加载。

Nacos 端口如下：

| 用途 | 地址 |
|---|---|
| 控制台 | `http://localhost:18080` |
| HTTP API | `localhost:8848` |
| gRPC | `localhost:9848` |

### 4.2 RabbitMQ

RabbitMQ 用于传递工单创建事件：

- `work-order-service` 负责发布事件。
- 工单交换机根据路由规则将消息发送到通知队列。
- `notification-service` 监听通知队列并消费消息。
- 通知服务将消费结果保存到 `notification_db`。

RabbitMQ 管理页面默认地址为：

```text
http://localhost:15672
```

AMQP 通信端口为 `5672`。

### 4.3 MySQL

系统为核心业务服务分别配置数据库：

- `user_db`
- `vehicle_db`
- `part_db`
- `work_order_db`
- `notification_db`

每个服务只负责自己的数据，服务之间通过 API 或消息交换业务信息。这样可以降低数据库耦合，也便于后续单独扩展服务。

## 5. 网关路由关系

网关配置位于：

```text
services/gateway-service/src/main/resources/application.yml
```

路由关系如下：

| 请求路径 | 目标服务 |
|---|---|
| `/api/auth/**`、`/api/users/**` | `lb://user-service` |
| `/api/vehicles/**` | `lb://vehicle-service` |
| `/api/parts/**` | `lb://part-service` |
| `/api/work-orders/**` | `lb://work-order-service` |
| `/api/notifications/**` | `lb://notification-service` |

请求首先到达 `gateway-service`，`AuthenticationFilter` 校验 JWT。验证成功后，Spring Cloud Gateway 根据路径匹配路由，再通过 Nacos 找到目标服务实例。

## 6. 创建工单的调用流程

以创建一个更换机油滤芯的维修工单为例：

```mermaid
sequenceDiagram
    participant C as 客户端
    participant G as gateway-service
    participant W as work-order-service
    participant V as vehicle-service
    participant P as part-service
    participant R as RabbitMQ
    participant N as notification-service

    C->>G: POST /api/work-orders
    G->>G: 校验 JWT
    G->>W: 转发工单请求
    W->>V: 查询车辆是否存在
    V-->>W: 返回车辆信息
    W->>P: 预留配件库存
    P-->>W: 返回预留结果
    W->>W: 保存工单
    W->>R: 发布工单创建事件
    W-->>G: 返回 201 和工单信息
    R->>N: 投递工单事件
    N->>N: 保存通知记录
```

代码入口和关键位置如下：

1. 网关路由配置在 `gateway-service` 的 `application.yml`。
2. JWT 校验位于 `gateway-service` 的 `AuthenticationFilter`。
3. 工单 HTTP 入口位于 `work-order-service` 的 `WorkOrderController`。
4. 工单业务编排位于 `work-order-service` 的 `WorkOrderService`。
5. 车辆和配件远程调用通过 `client` 目录中的 OpenFeign 客户端完成。
6. RabbitMQ 拓扑配置位于 `notification-service` 的 `RabbitTopologyConfig`。
7. 消息消费逻辑位于 `notification-service` 的 `NotificationListener`。

## 7. 数据一致性设计

微服务使用独立数据库，因此创建工单涉及多个服务的数据操作，不能依赖一个跨数据库事务。项目采用业务补偿和状态控制保证最终一致性。

### 7.1 配件预留

创建工单前，工单服务先请求配件服务预留库存。配件服务检查可用库存是否满足本次数量，成功后增加预留数量。

### 7.2 工单保存失败时释放库存

如果配件预留成功，但工单保存失败，工单服务调用配件服务的释放接口，将预留数量恢复，避免库存长期被占用。

### 7.3 取消工单时释放库存

取消有效工单时，系统将工单状态修改为 `CANCELLED`，并释放原工单对应的配件预留。重复取消不会重复释放，保证操作幂等。

### 7.4 消息处理幂等

工单创建成功后才发布事件。通知服务消费事件时，根据工单事件编号检查是否已经处理，避免重复消息产生重复通知。

## 8. 异步消息流程

同步调用只负责完成工单创建本身，通知记录通过 RabbitMQ 异步生成。这样可以缩短创建工单接口的响应时间，也能降低工单服务和通知服务之间的直接依赖。

消息流程如下：

```text
work-order-service
        ↓ 发布工单创建事件
工单交换机
        ↓ 路由消息
通知队列
        ↓ 消费消息
notification-service
        ↓ 保存通知
notification_db
```

如果通知服务暂时不可用，工单创建主流程仍然可以完成，消息会保留在 RabbitMQ 中，待消费者恢复后继续处理。消息消费失败时，项目配置了拒绝重新入队的策略，实际生产环境还应配合死信队列、重试和告警机制。

## 9. 服务扩容与故障处理

### 9.1 服务扩容

可以通过 Docker Compose 增加 `vehicle-service` 实例：

```bash
docker compose up -d --scale vehicle-service=2 --no-recreate vehicle-service
```

两个实例使用相同服务名注册到 Nacos，网关通过负载均衡将请求分发给不同实例。两个实例共同访问 `vehicle_db`，所以实例扩容只增加处理能力，不会产生两套车辆数据。

### 9.2 服务故障

当 `vehicle-service` 不可用时，依赖车辆校验的创建工单请求会失败，通常返回 `503`。工单服务本身仍可能保持运行，但无法完成依赖车辆服务的业务。

服务恢复后重新注册到 Nacos，网关重新发现健康实例，相关请求即可恢复。

## 10. Docker Compose 部署结构

项目根目录的部署文件为：

```text
docker-compose.yml
compose.scale.yml
.env.example
nacos-config/
```

`docker-compose.yml` 定义基础服务、网络、数据卷、健康检查和环境变量。`compose.scale.yml` 用于服务扩容场景。数据库数据通过 Docker Volume 保存，容器重启后数据仍可保留。

常用命令如下：

```bash
# 启动全部服务
docker compose -f docker-compose.yml up -d --build

# 查看运行状态
docker compose -f docker-compose.yml ps

# 查看服务日志
docker compose -f docker-compose.yml logs -f work-order-service

# 扩展车辆服务
docker compose -f docker-compose.yml up -d --scale vehicle-service=2 --no-recreate vehicle-service

# 停止服务但保留容器
docker compose -f docker-compose.yml stop

# 停止并删除容器和网络
docker compose -f docker-compose.yml down
```

不建议在演示环境中随意执行 `docker compose down -v`，因为该命令会删除数据卷，可能导致数据库数据丢失。
