# 第 08 周服务间通信设计

## 跨服务业务流程

本项目选择的流程是“创建维修工单”。

创建工单必须同时确认车辆存在并预留配件库存，任何一步失败都不能继续保存本地工单。

```mermaid
sequenceDiagram
    participant Client
    participant WorkOrder as work-order-service :8082
    participant Vehicle as vehicle-service :8081
    participant Part as part-service :8083
    participant DB as work_order_db

    Client->>WorkOrder: POST /api/work-orders
    WorkOrder->>WorkOrder: 检查同一车辆是否有活跃工单
    WorkOrder->>Vehicle: GET /api/vehicles/{id}
    Vehicle-->>WorkOrder: 200 车辆信息 / 404 不存在
    WorkOrder->>Part: POST /api/parts/{id}/reservations
    Part-->>WorkOrder: 204 预留成功 / 409 库存不足
    WorkOrder->>DB: 保存工单
    WorkOrder-->>Client: 201 CREATED
```

## 调用方与被调用方

| 调用方 | 被调用方 | 接口 | 用途 |
|---|---|---|---|
| `work-order-service` | `vehicle-service` | `GET /api/vehicles/{id}` | 校验车辆 |
| `work-order-service` | `part-service` | `POST /api/parts/{id}/reservations` | 预留配件库存 |

## OpenFeign 客户端

- `VehicleClient`：声明 `@FeignClient(name = "vehicle-service")`
- `PartClient`：声明 `@FeignClient(name = "part-service")`
- 使用 Nacos 服务名，不写容器 IP。
- 由 Spring Cloud LoadBalancer 选择服务实例。
- 默认连接超时 3 秒，读取超时 5 秒。

## 失败处理

| 场景 | 返回 |
|---|---|
| 车辆或配件不存在 | 404 |
| 已有活跃工单或库存不足 | 409 |
| 依赖服务没有实例、连接失败、超时或 5xx | 503 |
| 参数校验失败 | 400 |

调用失败时不会跳过校验继续保存工单。写请求超时后，远端是否已经执行无法确定，因此当前实现不自动重试写操作。