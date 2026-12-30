# 第 12 周作业记录

## 扩容方案

本次扩容对象为 `vehicle-service`。

| 项目 | 内容 |
|---|---|
| 服务职责 | 车辆档案创建、车辆查询和车辆软删除 |
| 独立数据库 | `vehicle_db` |
| 写接口 | `POST /api/vehicles` |
| 读接口 | `GET /api/vehicles/{id}` |
| 网关入口 | `http://localhost:8080/api/vehicles/**` |
| Nacos 服务名 | `vehicle-service` |
| Nacos 分组 | `PERSONAL_GROUP` |

```mermaid
flowchart LR
    Client[Client] --> Gateway[gateway-service :8080]
    Gateway -->|lb://vehicle-service| V1[vehicle-service-1 :8081]
    Gateway -->|lb://vehicle-service| V2[vehicle-service-2 :8081]
    V1 --> DB[(vehicle_db)]
    V2 --> DB
    V1 -.注册.-> N[Nacos]
    V2 -.注册.-> N
    Gateway -.发现实例.-> N
```

| 阶段 | vehicle-service 实例数 | 数据库 |
|---|---:|---|
| 单实例基线 | 1 | 同一个 vehicle-db |
| 双实例验证 | 2 | 同一个 vehicle-db |
| 恢复并缩容 | 1 | 同一个 vehicle-db |

两个实例必须访问同一个 `vehicle_db`，否则新增实例无法读取扩容前创建的记录。两个应用实例还会分别建立数据库连接池；若每个实例池最大连接数为 10，扩容后数据库潜在连接数可能从约 10 增加到约 20，因此数据库连接容量也需要同步评估。

## 多实例配置

主要配置文件：

- `compose.scale.yml`
- `docker-compose.yml`
- `services/vehicle-service/src/main/java/com/zjgsu/lby/vehicle/web/InstanceIdentityFilter.java`

`compose.scale.yml` 中明确配置：

```yaml
services:
  vehicle-service:
    scale: 2
    ports: !reset []
```

`vehicle-service` 没有固定 `container_name`，也没有重复的宿主机端口，仅暴露容器内部端口 8081。两个实例均使用：

```yaml
DB_URL: jdbc:mysql://vehicle-db:3306/vehicle_db
NACOS_SERVER_ADDR: nacos:8848
```

扩容命令：

```bash
docker compose up -d --scale vehicle-service=2 --no-recreate vehicle-service
```

缩容命令：

```bash
docker compose up -d --scale vehicle-service=1 --no-recreate vehicle-service
```

为证明网关请求实际由哪个实例处理，`vehicle-service` 增加了实例标识过滤器：

- 响应头：`X-Service-Instance: <实例标识>`
- 应用日志：`VEHICLE_REQUEST_HANDLED instance=... method=... path=... status=...`

## 扩容验证

验证脚本：

```bash
bash scripts/scaling-test.sh
```

脚本执行流程：

1. 调整到单实例，记录原容器 ID。
2. 通过网关创建基线车辆并读取。
3. 扩容到两个实例，等待 Nacos 和网关实例列表刷新。
4. 多次查询同一记录，通过 `X-Service-Instance` 证明两个实例都处理了请求。
5. 停止原实例，确认剩余实例能读取原记录并创建、读取第二条记录。
6. 恢复原实例，再缩容到一个实例。
7. 查询两条记录，核对 ID 和车牌号。

实际结果：

| 项目 | 实际值 |
|---|---|
| 原容器 ID | `9b0426ff5dcb61fa1c4125547d8424dc81c01b07e16a4613f6dc012937ea4160` |
| 单实例基线记录 ID | `0c5ece61-d9f1-4450-a8a1-1e1d7fcf990f` |
| 基线车牌号 | `SCALE-MANUAL-A` |
| 双实例中观察到的处理实例 | `9b0426ff5dcb`、`43b460c995db` |
| 停止原实例后剩余实例 | `43b460c995db` |
| 停止原实例后新建记录 ID | `9704c3b7-e982-415a-9ed9-bfeca81a1cac` |
| 新记录车牌号 | `SCALE-MANUAL-B` |
| 缩容后运行实例数 | 1 |
| 缩容后两条记录 | 均为 HTTP 200，ID 与车牌一致 |

脚本最终输出：

```text
SCALING TEST PASSED
```

建议截图：

- `screenshots/01-scale-config.png`：`compose.scale.yml`、`docker-compose.yml` 中车辆服务配置和共享数据库连接，以及 `application.yml` 中 Nacos 配置。
- `screenshots/02-dual-instances.png`：两个容器运行状态和 Nacos 中两个注册实例。
- `screenshots/03-instance-routing.png`：同一车辆查询分别命中两个不同实例，响应头展示两个不同的 `X-Service-Instance`。
- `screenshots/04-stop-original-rw.png`：停止原实例后，剩余实例读取旧记录并创建、读取新记录。
- `screenshots/05-scale-down.png`：缩容到一个实例后，两条记录仍能查询。

## 复盘说明

1. 新增实例能读取扩容前的数据，是因为两个应用实例连接同一个 `vehicle-db`。基线记录在停止原实例后仍可由剩余实例读取，证明数据没有保存在单个应用实例内。
2. 停止一个应用实例后仍可服务，需要至少还有一个健康实例、Nacos 能摘除停止实例、网关能刷新实例列表，并且共享数据库可用。
3. 如果数据库成为瓶颈或不可用，仅增加应用实例不能解决。应用实例扩容还会增加数据库连接数，数据库层仍需要索引、连接池调优、高可用或读写扩展方案。
4. 实际验证发现新增实例刚启动时，网关可能短暂只访问旧实例。脚本因此通过等待和多次请求确认两个实例都被访问，而不是只看两个容器是否运行。
5. 本次未实现数据库复制、分片、Saga 或 Outbox；扩容验证范围仅为共享数据库条件下的应用实例伸缩。
