# 第 07 周：Nacos 服务注册与发现

## 1. Nacos 部署与服务注册

本项目使用 `nacos/nacos-server:v3.2.4`，在根目录 `docker-compose.yml` 中与三个业务服务及三个 MySQL 容器共同编排。

| 项目 | 值 |
|---|---|
| Nacos 控制台 | `http://localhost:18080` |
| Nacos HTTP API | `localhost:8848` |
| Nacos SDK gRPC | `localhost:9848` |
| 命名空间 | 默认命名空间（`public`） |
| 分组 | `PERSONAL_GROUP` |
| 车辆服务 | `vehicle-service`，8081 |
| 配件服务 | `part-service`，8083 |
| 工单服务 | `work-order-service`，8082 |

启动步骤：

```bash
cp .env.example .env
# 在 .env 中填写数据库密码、NACOS_AUTH_TOKEN、NACOS_AUTH_IDENTITY_VALUE 和 NACOS_PASSWORD
docker compose up -d nacos
```

等待 Nacos 控制台可用，首次打开 `http://localhost:18080` 初始化管理员 `nacos`，密码必须与 `.env` 中 `NACOS_PASSWORD` 一致。随后启动业务服务：

```bash
docker compose up -d --build vehicle-service part-service work-order-service
docker compose ps
```

三个服务使用统一 Spring Cloud/Spring Cloud Alibaba BOM，不单独覆盖 Nacos Client 版本，也未引入 Nacos Config Starter。真实密码与 Token 只保存在被 `.gitignore` 忽略的 `.env` 中。

## 2. 配置隔离与服务发现调用

三个服务配置相同命名空间和 `PERSONAL_GROUP`，通过环境变量读取：

```text
NACOS_SERVER_ADDR=nacos:8848
NACOS_USERNAME=nacos
NACOS_PASSWORD=<from .env>
NACOS_NAMESPACE=
```

核心跨服务流程仍为“创建维修工单”：

- `work-order-service` 通过 `DiscoveryClient.getInstances("vehicle-service")` 获取车辆实例；
- 使用实例 `host:port` 调用 `GET /api/vehicles/{id}`；
- 再次通过 `DiscoveryClient.getInstances("part-service")` 获取配件实例；
- 使用实例地址调用 `POST /api/parts/{id}/reservations`；
- 业务成功后保存本地工单，工单只保存 `vehicleId`、`partId`，不建立跨库外键。

固定地址环境变量 `VEHICLE_SERVICE_URL`、`PART_SERVICE_URL` 以及 `services.vehicle-url`、`services.part-url` 已删除。实例列表为空时返回 `503`，依赖资源不存在时保留 `404`，库存不足保留 `409`。

请求示例：

```bash
curl.exe -i -X POST http://localhost:8082/api/work-orders \
  -H "Content-Type: application/json" \
  -d '{"vehicleId":"VEHICLE_ID","partId":"PART_ID","partQuantity":2,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"Discovery test"}'
```

预期：依赖正常时返回 `201 Created`，响应状态为 `CREATED`。

## 3. 健康、下线与恢复验证

三个服务均保留：

```text
GET /actuator/health
```

验证流程：

```bash
docker compose stop vehicle-service
# 使用一个尚未创建活跃工单的有效车辆请求创建工单，预期 503
docker compose start vehicle-service
# 等待 Nacos 重新出现 vehicle-service 后重试，预期 201
```

停止依赖服务后必须确认工单库没有新增记录，配件库存也没有发生错误预留。恢复服务、等待重新注册后，使用新参数完成正常业务。

### SDK 连接、实例状态与 Actuator 健康

- Nacos SDK 连接存活表示客户端仍能与注册中心通信，不等于业务应用健康。
- Nacos 实例状态表示注册中心是否认为该实例存在且可被订阅。
- Actuator `UP` 表示应用自身健康检查通过。
- Actuator 返回 `DOWN` 不保证 Nacos 会立即摘除实例；可能需要额外健康检查集成或手动下线。
- 服务发现只解决地址查找，不解决“远端预留成功、本地保存失败”的跨服务事务窗口。

## 4. 验证脚本与测试

从仓库根目录执行：

```bash
bash scripts/smoke-test.sh
```

脚本依次检查：

1. `http://localhost:18080/` Nacos 控制台可访问；
2. `vehicle-service` 健康接口；
3. `part-service` 健康接口；
4. `work-order-service` 健康接口；
5. 车辆、配件、工单的跨服务创建流程；
6. 重复活跃工单 `409`、不存在车辆 `404`、配件预留和工单查询结果。

任一检查失败都会返回非零退出码。

三个服务的测试命令：

```bash
cd services/vehicle-service && mvn test
cd ../part-service && mvn test
cd ../work-order-service && mvn test
```

测试使用 H2、模拟 `DiscoveryClient` 和模拟 HTTP，不连接真实 Nacos 或 MySQL。`work-order-service` 的 `ServiceLocatorTest` 覆盖实例列表为空的情况。

## 实际验证结果

### 注册结果

Nacos 控制台 `http://localhost:18080` 可访问，默认命名空间 `public` 下观察到：

| 服务名 | 分组 | 实例地址 | 健康 |
|---|---|---|---|
| `vehicle-service` | `PERSONAL_GROUP` | `172.18.0.2:8081` | true |
| `part-service` | `PERSONAL_GROUP` | `172.18.0.4:8083` | true |
| `work-order-service` | `PERSONAL_GROUP` | `172.18.0.3:8082` | true |

### 正常业务调用

通过 `work-order-service` 的 `POST /api/work-orders` 创建工单：

- 返回 `HTTP 201`
- 返回状态 `CREATED`
- 响应包含实际 `vehicleId`、`partId`
- 车辆和配件均通过 `DiscoveryClient` 获取当前实例后调用

### 依赖下线

执行：

```bash
docker compose stop vehicle-service
```

再次创建工单返回：

```json
{
  "detail": "服务暂无可用实例: vehicle-service",
  "status": 503,
  "title": "Dependency unavailable"
}
```

检查结果：

- 该车辆工单列表为空 `[]`
- 配件 `reservedQuantity=0`
- 未跳过依赖校验写入数据

恢复服务：

```bash
docker compose start vehicle-service
```

Actuator 返回 `UP`，Nacos 重新出现 `vehicle-service` 实例；使用同一组业务参数重试返回 `HTTP 201`，工单状态为 `CREATED`，配件 `reservedQuantity=1`。

### 脚本和测试

从仓库根目录运行：

```bash
bash scripts/smoke-test.sh
```

实际退出码为 `0`，输出包含：

- Nacos 控制台可访问
- 三个服务健康接口均为 `UP`
- 车辆、配件、工单创建成功
- 重复活跃工单 `409`
- 不存在车辆 `404`
- 配件预留数量正确
- `SMOKE TEST PASSED`

三个服务的测试结果：

```text
vehicle-service:    tests=3  failures=0 errors=0
part-service:       tests=3  failures=0 errors=0
work-order-service: tests=12 failures=0 errors=0
TOTAL_TESTS=18
```

测试使用 H2、模拟 `DiscoveryClient` 和模拟远程 HTTP，不连接真实 Nacos 或 MySQL。

### 截图

- `screenshots/01-nacos-registration.png`：Nacos 控制台注册列表及三个实例 IP/端口
- `screenshots/02-discovery-business-success.png`：Apifox 正常工单请求与 `201` 响应，左侧为 Nacos 服务列表
- `screenshots/03-code-discovery.png`：`ServiceLocator` 和 `RemoteServiceClient` 代码
- `screenshots/04-vehicle-down-503.png`：Apifox 在 vehicle-service 下线时返回 `503`，左侧 Nacos 仅剩两个服务
- `screenshots/05-vehicle-recovered-201.png`：vehicle-service 恢复注册后，Apifox 重试返回 `201`
- `screenshots/06-smoke-test.png`：根目录 smoke-test 实际通过
- `screenshots/07-tests.png`：三个服务测试实际汇总