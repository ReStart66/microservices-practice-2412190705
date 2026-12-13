# 汽车维修系统异步消息设计

## 业务场景

维修工单创建成功后，异步生成门店通知。工单接口不需要等待通知数据库写入完成，因此通知服务短暂不可用不会阻塞工单创建。

```mermaid
sequenceDiagram
    participant Client
    participant WorkOrder as work-order-service
    participant DB as work_order_db
    participant MQ as RabbitMQ
    participant Notification as notification-service
    participant NDB as notification_db

    Client->>WorkOrder: POST /api/work-orders
    WorkOrder->>WorkOrder: 校验车辆、预留配件
    WorkOrder->>DB: 保存工单并提交事务
    WorkOrder-->>Client: 201 CREATED
    WorkOrder->>MQ: WorkOrderCreatedEvent
    MQ->>Notification: work-order.created
    Notification->>NDB: 按 eventId 幂等保存通知
    Notification-->>MQ: ACK
```

## 事件定义

事件名称：`WorkOrderCreatedEvent`

| 项目 | 值 |
|---|---|
| 生产者 | `work-order-service` |
| 消费者 | `notification-service` |
| Exchange | `maintenance.work-order.exchange` |
| Routing Key | `work-order.created` |
| Queue | `maintenance.work-order.notification.queue` |
| Dead Letter Exchange | `maintenance.dlx.exchange` |
| Dead Letter Queue | `maintenance.work-order.notification.dlq` |

生产者在本地工单事务提交后发送事件。消费者以 `eventId` 作为唯一键，同一事件重复投递时只保存一条通知。

## 消息 JSON 示例

```json
{
  "eventId": "8a7a6b1d-41a6-4cc2-9a81-dafc18aa9ba2",
  "type": "WorkOrderCreated",
  "workOrderId": "35fc8779-42f7-4f26-936f-4a76aa588fe1",
  "vehicleId": "d9c814ec-37ac-4ca6-8046-fd259039e87f",
  "partId": "47102fe7-fdc4-41cc-b760-b0bd80b68564",
  "partQuantity": 2,
  "serviceAdvisorName": "Advisor",
  "technicianName": "Technician",
  "status": "CREATED",
  "occurredAt": "2026-12-02T02:00:00Z"
}
```

## 可靠性处理

- Exchange、Queue 和 DLQ 均为 durable。
- 消费异常时记录 `WORK_ORDER_EVENT_CONSUME_FAILED` 并重新抛出。
- `default-requeue-rejected: false`，失败消息不会无限回队，而是进入死信队列。
- 通知表对 `event_id` 建立唯一约束，消费逻辑先检查后插入，测试覆盖重复事件。
- 消息发送与本地数据库提交不是分布式事务。工单提交成功后若 RabbitMQ 不可用，当前实现会记录发送异常，但不会回滚已提交工单；生产级方案可增加本地消息表或 Outbox。

## 接口

```text
GET /api/notifications/work-order/{workOrderId}
```

接口通过网关访问，需要 JWT。返回该工单对应的通知列表。
