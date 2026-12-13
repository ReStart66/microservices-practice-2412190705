# 第 11 周作业记录

## 设计领域事件

选择“创建维修工单后异步生成通知”作为业务场景。工单创建仍然完成车辆校验和配件库存预留，但这些同步步骤完成后，只发布 `WorkOrderCreatedEvent`，不等待通知逻辑。

- 生产者：`work-order-service`
- 消费者：`notification-service`
- Exchange：`maintenance.work-order.exchange`
- Routing Key：`work-order.created`
- Queue：`maintenance.work-order.notification.queue`
- 死信队列：`maintenance.work-order.notification.dlq`

完整消息示例和可靠性说明见 `docs/messaging.md`。

## 集成 RabbitMQ

Compose 新增 `rabbitmq:4.3.6-management`、`notification-db` 和 `notification-service`。本机管理端口为 `http://localhost:15672`，业务服务只通过内部网络访问 RabbitMQ 的 `5672` 端口。

启动：

```bash
docker compose up -d --build
docker compose ps
```

生产者在工单事务提交后通过 `@TransactionalEventListener(AFTER_COMMIT)` 发送事件；消费者使用 `@RabbitListener` 接收，并按 `eventId` 幂等写入 `notification_db.maintenance_notifications`。

失败时消费者记录 `WORK_ORDER_EVENT_CONSUME_FAILED`，拒绝的消息进入死信队列，不会被无限重新入队。

## 可观察证据

创建工单后查询：

```text
GET /api/notifications/work-order/{workOrderId}
```

需要携带管理员或服务顾问 JWT。可观察结果包括：

- `work-order-service` 日志：`WORK_ORDER_EVENT_SENT`
- `notification-service` 日志：`WORK_ORDER_EVENT_CONSUMED`
- 通知查询接口返回 `200` 和对应 `workOrderId`
- RabbitMQ 管理界面中的 `maintenance.work-order.notification.queue`

## 测试

消息测试：

```bash
bash scripts/message-test.sh
```

脚本会登录、创建车辆和配件、创建工单、轮询通知接口、输出队列与发送/消费日志，最后取消工单并验证退出码。

服务自动测试：

```bash
cd services/work-order-service
mvn test

cd ../notification-service
mvn test
```

`notification-service` 测试使用 H2，关闭 RabbitMQ 监听和 Nacos，验证同一 `eventId` 输入两次只生成一条通知。

### 实际运行结果

2026-12-02 本地 Compose 验证：

- 工单创建：HTTP `201`
- 工单 ID：`71e91370-1d84-45d4-8f0c-4bbe779ef1fc`
- 事件 ID：`e974aa11-879f-4c0d-b70a-b6734168b18e`
- 通知查询：HTTP `200`，返回 `workOrderId=71e91370-1d84-45d4-8f0c-4bbe779ef1fc`
- `maintenance.work-order.notification.queue`：`messages_ready=0`、`unacknowledged=0`、`consumers=1`
- 日志同时出现 `WORK_ORDER_EVENT_SENT` 和 `WORK_ORDER_EVENT_CONSUMED`，事件 ID 一致
- 验证后取消工单，配件预留已释放

截图：

![生产者代码](screenshots/01-producer-code.png)
![消费者代码](screenshots/02-consumer-code.png)
![RabbitMQ 队列状态](screenshots/03-rabbitmq-queue.png)
![发送与消费日志](screenshots/04-event-logs.png)
![异步通知接口结果](screenshots/05-notification-api.png)
![消息测试结果](screenshots/06-message-test.png)

### 自动测试结果

- `work-order-service`：12 项测试通过
- `notification-service`：1 项重复事件测试通过
- `scripts/message-test.sh`：退出码 `0`，最终输出 `MESSAGE TEST PASSED`
- `scripts/smoke-test.sh`：退出码 `0`，最终输出 `SMOKE TEST PASSED`

### 消费者恢复验证

额外停止 `notification-service` 后创建工单：

- 工单创建仍返回 `201`
- 队列状态：`messages_ready=1`、`consumers=0`
- 恢复通知服务后队列变为 `messages_ready=0`、`consumers=1`
- 通知查询返回 HTTP `200`，工单 ID `72c4f0e7-1608-4d2d-bcf0-2e1313bd7722`
- 对应事件 ID：`a72067f6-05c8-4a67-9263-5abd0387babe`
- 验证后取消工单，返回 HTTP `200`
