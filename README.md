# 汽车维修保养微服务系统

面向汽车维修保养门店的用户认证、车辆管理、配件库存、维修工单和异步通知系统。

## 项目简介

本系统采用微服务架构实现汽车维修保养场景中的核心业务。当前主要完成用户登录与 JWT 认证、车辆信息管理、配件库存管理、维修工单管理、RabbitMQ 异步通知、Nacos 服务发现、OpenFeign 服务间调用以及 Docker Compose 部署。

系统通过 API Gateway 统一接收客户端请求。网关完成 JWT 校验和路由转发，车辆服务、配件服务和工单服务分别负责自己的业务数据，通知服务通过 RabbitMQ 异步处理工单事件。

## 项目背景

中小型汽车维修保养门店通常依赖纸质工单、微信和 Excel 管理车辆与维修业务，存在维修工单难追踪、配件库存不准确以及服务之间耦合较高等问题。

本项目以汽车维修工单为核心业务，使用微服务拆分车辆、配件、工单和通知等模块，重点练习服务注册与发现、服务间调用、库存预留、事务补偿、异步消息、权限认证和容器化部署。

## 文档索引

- [API 文档](docs/api.md) — 说明用户登录、车辆、配件、工单和配置接口。
- [架构说明](docs/architecture.md) — 说明六个服务、数据库、服务调用和事务补偿。
- [数据库设计](docs/database.md) — 说明业务表、数据库分布和数据关联。
- [RabbitMQ 消息说明](docs/messaging.md) — 说明交换机、队列、消费者和死信队列。
- [服务扩容说明](docs/homework/week-12/index.md) — 说明 `vehicle-service` 多实例部署、Nacos 服务发现和负载均衡。
- [配置说明](docs/configuration.md) — 说明 Nacos 配置文件、环境变量和动态刷新。

## 目标用户

系统管理员：管理用户账号和系统基础信息。

服务顾问：登录系统、维护车辆和配件信息、创建和查询维修工单。

演示用户：通过 API 或 Apifox 调用系统接口，验证系统功能和服务调用流程。

### 选择原因

1. 汽车维修工单场景明确，适合展示微服务之间的调用关系。
2. 车辆、配件和工单分别由不同服务负责，能够体现服务拆分和独立数据库。
3. 创建工单时需要调用车辆服务和配件服务，并通过 RabbitMQ 发送异步通知。
4. 项目覆盖 JWT 认证、Nacos、OpenFeign、MySQL、RabbitMQ 和 Docker Compose 等课程内容。
5. 项目规模适中，便于进行接口测试、故障恢复和服务扩容验证。

### 项目边界

当前项目以单店汽车维修场景为范围，重点实现车辆、配件、维修工单和通知相关业务。系统暂未实现多门店管理、真实支付、保险理赔、车联网和 AI 诊断。

### 功能模块

- 用户登录与 JWT 权限认证
- 车辆信息新增、查询和删除
- 配件信息管理
- 配件库存预留与释放
- 维修工单创建、查询、完成和取消
- RabbitMQ 工单事件通知
- Nacos 服务注册、服务发现和配置管理
- OpenFeign 服务间调用
- Docker Compose 部署和 vehicle-service 服务扩容

### 核心流程

用户登录后通过网关访问业务接口。创建维修工单时，工单服务先校验车辆，再调用配件服务预留库存，随后保存工单并发布 RabbitMQ 事件。通知服务消费事件并保存通知记录。工单完成或取消时，系统更新工单状态，取消工单还会释放已预留的配件库存。

### 核心业务流程

**1. 用户认证**

用户调用登录接口，user-service 校验账号和密码并签发 JWT。后续业务请求统一经过 gateway-service，由网关验证 JWT 后再转发给目标服务。

**2. 车辆和配件准备**

服务顾问创建车辆记录和配件记录。配件服务保存库存数量，并维护已预留数量。

**3. 创建维修工单**

work-order-service 接收创建工单请求，先通过 OpenFeign 查询车辆，再调用 part-service 预留配件。如果库存不足，配件服务返回业务错误，工单创建失败，不会生成有效工单。

**4. 保存工单和发送通知**

配件预留成功后，工单服务保存工单记录，并发布工单创建事件。notification-service 从 RabbitMQ 消费事件并保存通知。

**5. 完成或取消工单**

工单可以从 CREATED 状态完成，也可以取消 CREATED 状态的工单。取消工单时，系统释放对应的配件预留，重复取消不会重复释放库存。

## 项目范围

当前项目实际支持：

- 用户登录、JWT 认证和角色权限
- 车辆管理
- 配件管理和库存预留
- 维修工单创建、查询、完成和取消
- RabbitMQ 异步通知
- Nacos 服务注册与配置管理
- OpenFeign 服务间调用
- Docker Compose 启动、故障恢复和服务扩容验证

## 暂不包含的服务

当前暂不实现以下功能：

- 预约排班和接车登记
- 独立的客户档案服务
- 独立的维修技师和学徒协作服务
- 报价、账单、收款和退款
- 经营统计和报表
- 定时保养提醒、年检提醒和短信推送
- 多门店平台、保险理赔、车联网、手机客户端和 AI 诊断

# 微服务课程作业仓库

- 课程：微服务
- 姓名：陆兵尧
- 学号：2412190705
- 班级：计科2403
- GitHub：ReStart66
- 仓库用途：用于完成微服务课程的需求分析、项目实现、测试、部署和文档整理。

> 运行提示：从第 09 周起，业务服务统一通过 `http://localhost:8080` 访问并携带 JWT。下文第 03～08 周中直接访问 8081～8083 的命令保留为当周实现记录；当前环境请以“第 09 周”章节为准。
## 第 3 周：Spring Boot 工程运行说明

### Java 与 Maven 要求

- Java：25
- Spring Boot：4.0.8
- Maven Wrapper：项目内置
- Maven 工程目录：`monolith/`

### 启动命令

Windows PowerShell：

```powershell
cd monolith
.\mvnw.cmd spring-boot:run
```

Git Bash：

```bash
cd monolith
./mvnw spring-boot:run
```

默认端口：`8080`。

### 测试命令

Windows PowerShell：

```powershell
cd monolith
.\mvnw.cmd test
```

Git Bash：

```bash
cd monolith
./mvnw test
```

### 接口地址

问候接口：

```text
GET http://localhost:8080/api/hello
```

健康检查：

```text
GET http://localhost:8080/actuator/health
```

健康检查正常时返回 `UP`。

### 当前尚未实现的业务能力

本周只完成 Spring Boot 工程基础框架、运行接口、健康检查和启动测试，暂未实现：

- 数据库持久化
- 业务模型和表结构
- Service 和 Repository
- 完整 REST API
- 用户认证和权限
- 预约、维修工单、配件库存和结算等业务功能


## 第 4 周：汽车维修工单单体应用

本周围绕“车辆建档并创建维修工单”实现模型、Service、REST API、JPA Repository 和 MySQL 持久化。工程位置仍为 `monolith/`。

### 运行环境

- Java 25
- Spring Boot 4.0.8
- Maven Wrapper
- MySQL 8.x（本机验证版本 8.0.43）
- H2（自动化测试）

### MySQL 初始化

以 MySQL 管理员身份执行 `monolith/scripts/mysql-init.sql`，并先修改脚本中的示例密码：

```powershell
mysql -u root -p < .\monolith\scripts\mysql-init.sql
```

启动应用前设置数据库密码：

```powershell
cd monolith
$env:DB_PASSWORD = '你的数据库密码'
.\mvnw.cmd spring-boot:run
```

默认连接：

```text
DB_URL=jdbc:mysql://localhost:3306/maintenance
DB_USER=maintenance
DB_PASSWORD=你的数据库密码
```

表结构由 JPA `ddl-auto: update` 创建。应用启动后可选执行样例数据：

```powershell
mysql -u maintenance -p maintenance < .\scripts\sample-data.sql
```

### REST API

| 方法 | 路径 | 说明 | 成功状态 |
|---|---|---|---|
| POST | `/api/vehicles` | 创建车辆 | 201 |
| GET | `/api/vehicles` | 查询车辆列表 | 200 |
| GET | `/api/vehicles/{id}` | 查询车辆详情 | 200 |
| POST | `/api/work-orders` | 创建维修工单 | 201 |
| GET | `/api/work-orders` | 查询工单列表，可传 `vehicleId` | 200 |
| GET | `/api/work-orders/{id}` | 查询工单详情 | 200 |
| PATCH | `/api/work-orders/{id}/complete` | 完成维修工单 | 200 |

业务规则：同一车辆存在 `CREATED` 或 `IN_PROGRESS` 工单时，拒绝创建新的活跃工单并返回 `409`；工单完成后允许创建下一次维修工单。

### 可直接运行的 curl 示例

创建车辆：

```powershell
curl.exe -i -X POST http://localhost:8080/api/vehicles -H "Content-Type: application/json" -d '{"ownerName":"陆兵尧","plateNumber":"浙A12345","brand":"大众","model":"迈腾","mileage":52000}'
```

查询车辆列表：

```powershell
curl.exe -i http://localhost:8080/api/vehicles
```

创建工单前，将 `VEHICLE_ID` 替换为创建车辆响应中的 `id`：

```powershell
curl.exe -i -X POST http://localhost:8080/api/work-orders -H "Content-Type: application/json" -d '{"vehicleId":"VEHICLE_ID","serviceAdvisorName":"王顾问","technicianName":"李技师","faultDescription":"发动机异响"}'
```

完成工单：

```powershell
curl.exe -i -X PATCH http://localhost:8080/api/work-orders/WORK_ORDER_ID/complete
```

### 测试

```powershell
cd monolith
.\mvnw.cmd test
```

测试覆盖 Repository 读写和唯一约束、Service 活跃工单规则、API 的 201/400/404/409 响应，使用 H2 并自动准备数据。

### 第 04 周文档

- 项目提案：`docs/project-proposal.md`
- 数据库设计：`docs/database.md`
- 每周记录：`docs/homework/week-04/index.md`

### 无本机 MySQL 时的本地演示

测试依赖中包含 H2，可使用仅用于本地演示的 `test` 配置启动：

```powershell
cd monolith
.\mvnw.cmd "-Dspring-boot.run.useTestClasspath=true" "-Dspring-boot.run.profiles=test" spring-boot:run
```

该方式只用于接口演示和截图；正式数据库持久化仍使用 MySQL 配置。


## 第 5 周：Docker 容器化与 MySQL 持久化

### 准备环境变量

```powershell
Copy-Item .env.example .env
notepad .env
```

将 `.env` 中的模板密码替换为本地练习密码。实际 `.env` 已被 `.gitignore` 忽略。

### 构建镜像

```powershell
docker build -t maintenance-monolith:week05 ./monolith
```

镜像采用两阶段构建：Maven 阶段编译、测试和打包，JRE 阶段只运行 JAR。

### 启动和查看状态

```powershell
docker compose up -d --build
docker compose ps
docker compose logs --tail=100 gateway-service
```

第 05 周记录对应单体应用阶段，使用 `mysql` 和 `maintenance` 数据库。当前微服务环境使用 `user-db`、`vehicle-db`、`part-db`、`work-order-db` 和 `notification-db` 五个独立数据库，具体配置以 `docker-compose.yml` 为准。

### 健康检查

```powershell
curl.exe -i http://localhost:8080/actuator/health
```

### 业务 API 示例

创建车辆：

```powershell
curl.exe -i -X POST http://localhost:8080/api/vehicles `
  -H "Content-Type: application/json" `
  -d '{"ownerName":"陆兵尧","plateNumber":"浙A80001","brand":"大众","model":"迈腾","mileage":56000}'
```

查询车辆列表：

```powershell
curl.exe -i http://localhost:8080/api/vehicles
```

创建工单前，将 `VEHICLE_ID` 替换为车辆响应中的 `id`：

```powershell
curl.exe -i -X POST http://localhost:8080/api/work-orders `
  -H "Content-Type: application/json" `
  -d '{"vehicleId":"VEHICLE_ID","serviceAdvisorName":"王顾问","technicianName":"李技师","faultDescription":"容器化维修验证"}'
```

查询车辆工单：

```powershell
curl.exe -i "http://localhost:8080/api/work-orders?vehicleId=VEHICLE_ID"
```

### 验证数据持久化

```powershell
docker compose down
docker compose up -d
```

`docker compose down` 只删除容器和网络，保留命名卷。不要在本步骤执行 `docker compose down -v`。

重新启动后，用相同车辆 ID 和工单 ID 查询，确认数据仍然存在。

### 停止服务

```powershell
docker compose down
```

### 自动化测试

```powershell
cd monolith
.\mvnw.cmd test
```

### 第 05 周文档

- 容器化记录：`docs/homework/week-05/index.md`
- 截图目录：`docs/homework/week-05/screenshots/`

## 第 6 周：微服务拆分

### 服务与端口

| 服务 | 端口 | 数据库 |
|---|---:|---|
| `vehicle-service` | 8081 | `vehicle_db` |
| `part-service` | 8083 | `part_db` |
| `work-order-service` | 8082 | `work_order_db` |

第 06～07 周曾记录过基于 HTTP、DiscoveryClient 和 RestTemplate 的阶段性实现。当前代码已经统一改为 OpenFeign，并通过 Nacos 服务名调用车辆服务和配件服务，超时配置由 `common-feign.yaml` 管理。

### 启动

```powershell
Copy-Item .env.example .env
notepad .env
docker compose up -d --build --remove-orphans
docker compose ps
```

### 单独运行测试

```powershell
cd services/vehicle-service
mvn test

cd ../part-service
mvn test

cd ../work-order-service
mvn test
```

### Smoke Test

从仓库根目录运行：

```bash
bash scripts/smoke-test.sh
```

### API 示例

创建车辆：

```powershell
curl.exe -i -X POST http://localhost:8081/api/vehicles `
  -H "Content-Type: application/json" `
  -d '{"ownerName":"Lu Bingyao","plateNumber":"W06-001","brand":"Volkswagen","model":"Magotan","mileage":60000}'
```

创建配件：

```powershell
curl.exe -i -X POST http://localhost:8083/api/parts `
  -H "Content-Type: application/json" `
  -d '{"code":"PART-001","name":"Oil Filter","stockQuantity":5}'
```

创建工单时替换 `VEHICLE_ID`、`PART_ID`：

```powershell
curl.exe -i -X POST http://localhost:8082/api/work-orders `
  -H "Content-Type: application/json" `
  -d '{"vehicleId":"VEHICLE_ID","partId":"PART_ID","partQuantity":2,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"Engine noise"}'
```

### 停止

```powershell
docker compose down
```

`docker compose down` 保留三个命名数据卷，`down -v` 会删除数据。

### 文档

- 微服务设计：`docs/microservices-design.md`
- 第 06 周记录：`docs/homework/week-06/index.md`

## 第 07 周：Nacos 服务注册与发现

第 07 周阶段主要验证了车辆、配件和工单三个业务服务接入 Nacos。当前版本还包括用户服务、通知服务和网关服务，完整服务列表以当前 Compose 和 Nacos 控制台为准。

### 启动 Nacos

```bash
cp .env.example .env
# 编辑 .env：
# NACOS_AUTH_TOKEN、NACOS_AUTH_IDENTITY_VALUE、NACOS_PASSWORD
# 以及三个数据库密码和 MYSQL_ROOT_PASSWORD
docker compose up -d nacos
```

等待控制台启动后访问：

```text
http://localhost:18080
```

首次打开控制台时初始化管理员 `nacos`，密码必须与 `.env` 中的 `NACOS_PASSWORD` 一致。Nacos HTTP API 为 `8848`，SDK gRPC 为 `9848`；不要使用旧的 `8848/nacos` 控制台地址。

### 启动业务服务

```bash
docker compose up -d --build vehicle-service part-service work-order-service
docker compose ps
```

查看服务：

```text
Nacos 控制台 -> 服务管理 -> 服务列表
命名空间：public
分组：PERSONAL_GROUP
服务：vehicle-service、part-service、work-order-service
```

### 业务验证

创建车辆：

```bash
curl.exe -i -X POST http://localhost:8081/api/vehicles `
  -H "Content-Type: application/json" `
  -d '{"ownerName":"Lu Bingyao","plateNumber":"W07-001","brand":"Volkswagen","model":"Magotan","mileage":60000}'
```

创建配件：

```bash
curl.exe -i -X POST http://localhost:8083/api/parts `
  -H "Content-Type: application/json" `
  -d '{"code":"W07-PART-001","name":"Oil Filter","stockQuantity":5}'
```

创建工单时替换返回的 `VEHICLE_ID`、`PART_ID`：

```bash
curl.exe -i -X POST http://localhost:8082/api/work-orders `
  -H "Content-Type: application/json" `
  -d '{"vehicleId":"VEHICLE_ID","partId":"PART_ID","partQuantity":2,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"Nacos discovery test"}'
```

预期创建成功返回 `201`。当前 `work-order-service` 通过 OpenFeign 使用 `vehicle-service` 和 `part-service` 服务名调用下游服务，由 Nacos 和 Spring Cloud LoadBalancer 完成实例发现与负载均衡。

### 下线与恢复

停止被调用服务：

```bash
docker compose stop vehicle-service
```

使用新的有效车辆创建工单，预期返回 `503`，且工单库不新增记录。恢复：

```bash
docker compose start vehicle-service
```

等待 Nacos 重新注册后重试，预期恢复 `201`。

### Smoke Test

从仓库根目录运行：

```bash
bash scripts/smoke-test.sh
```

脚本检查 Nacos 控制台、三个服务健康接口以及跨服务工单流程；失败时退出非零。

### 服务测试

```bash
cd services/vehicle-service
mvn test

cd ../part-service
mvn test

cd ../work-order-service
mvn test
```

测试使用 H2 和模拟依赖，不依赖真实 Nacos/MySQL。第 08 周已将工单服务的远程调用改为 OpenFeign，新增测试覆盖正常 Feign 调用、重复工单、车辆不存在和依赖不可用。

### 第 07 周文档

- 设计说明：`docs/microservices-design.md`
- 周记录与截图：`docs/homework/week-07/`

## 第 08 周：OpenFeign 服务间通信

`work-order-service` 已使用 OpenFeign 调用：

- `vehicle-service`：`GET /api/vehicles/{id}`
- `part-service`：`POST /api/parts/{id}/reservations`

两个客户端使用 Nacos 服务名，不写固定 IP：

- `services/work-order-service/src/main/java/com/zjgsu/lby/workorder/client/VehicleClient.java`
- `services/work-order-service/src/main/java/com/zjgsu/lby/workorder/client/PartClient.java`

OpenFeign 默认连接超时 3 秒、读取超时 5 秒。下游 404/409 保留业务含义，连接失败、超时或下游 5xx 返回 503。

### 启动和端到端测试

```bash
docker compose up -d --build
docker compose ps
bash scripts/e2e-test.sh
```

`e2e-test.sh` 覆盖正常创建、重复工单 409、配件预留、车辆服务下线 503、失败时不写入工单以及恢复后的 201。

### 负载均衡验证（第 08 周历史记录）

```bash
docker compose -f docker-compose.yml -f compose.scale.yml up -d --scale part-service=2
docker compose -f docker-compose.yml -f compose.scale.yml logs --tail=300 part-service
docker compose up -d --scale part-service=1
```

真实验证中两个 `part-service` 实例各收到 5 次预留请求。

> 第 08 周的扩容示例属于阶段性实验记录。当前服务扩容以第 12 周的 `vehicle-service` 扩容方案为准，详见 `docs/homework/week-12/index.md`。
### 第 08 周文档

- 服务通信设计：`docs/service-communication.md`
- 周记录与截图：`docs/homework/week-08/`
## 第 09 周：API 网关与 JWT 认证授权

第 09 周新增：

- `services/gateway-service`：统一入口、JWT 验签、角色授权和身份头防伪。
- `services/user-service`：独立账号库、BCrypt 密码哈希和 JWT 签发。
- `scripts/auth-test.sh`：未登录、登录、正常访问、越权、伪造身份头和端口隔离验证。

当前业务服务 `8081`～`8085` 只在 Compose 内部网络可见。宿主机发布的端口包括网关 `8080`、Nacos 控制台 `18080`、Nacos HTTP API `8848`、Nacos gRPC `9848`、RabbitMQ AMQP `5672` 和管理页面 `15672`。

### 环境变量

首次运行先创建本地环境变量文件：

```bash
cp .env.example .env
```

必须填写以下非公开值：

```text
USER_DB_PASSWORD
JWT_SECRET
DEMO_ADMIN_PASSWORD
DEMO_ADVISOR_PASSWORD
NACOS_PASSWORD
NACOS_AUTH_TOKEN
NACOS_AUTH_IDENTITY_VALUE
NOTIFICATION_DB_PASSWORD
RABBITMQ_USER
RABBITMQ_PASSWORD
```

`JWT_SECRET` 必须是 Base64 编码且解码后至少 64 字节。不要提交真实 `.env`、密码或 Token。

### 启动

```bash
docker compose up -d --build
docker compose ps
```

网关健康接口：

```bash
curl.exe -i http://localhost:8080/api/health
```

预期响应：

```json
{"status":"UP","service":"gateway-service"}
```

### 测试账号与角色

| 用户名 | 角色 | 密码 |
|---|---|---|
| `admin` | `ADMIN` | 本地 `.env` 中的 `DEMO_ADMIN_PASSWORD` |
| `advisor` | `SERVICE_ADVISOR` | 本地 `.env` 中的 `DEMO_ADVISOR_PASSWORD` |

密码只以 BCrypt 哈希形式保存在 `user_db.user_accounts`，代码和仓库不包含明文密码。

### 可复制执行的业务 API

以下命令适用于 Bash/Git Bash，从仓库根目录运行并读取本地 `.env`：

```bash
set -a; source .env; set +a

TOKEN=$(curl -sS -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"admin\",\"password\":\"$DEMO_ADMIN_PASSWORD\"}" \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')

curl.exe -i http://localhost:8080/api/vehicles \
  -H "Authorization: Bearer $TOKEN"

curl.exe -i -X POST http://localhost:8080/api/vehicles \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"ownerName":"Gateway User","plateNumber":"W09-GATEWAY-001","brand":"Volkswagen","model":"Magotan","mileage":45000}'
```

创建工单使用同一 Token；其中 `VEHICLE_ID`、`PART_ID` 来自车辆和配件创建响应：

```bash
curl.exe -i -X POST http://localhost:8080/api/work-orders \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"vehicleId":"VEHICLE_ID","partId":"PART_ID","partQuantity":1,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"Gateway demo"}'
```

`ADMIN` 可以创建车辆和配件；`SERVICE_ADVISOR` 可以读取业务数据并创建工单，但创建车辆或配件返回 `403`。

### 自动化鉴权测试

```bash
bash scripts/auth-test.sh
```

脚本覆盖：

- 无 Token 访问受保护接口返回 `401`
- 伪造 `X-User-Role: ADMIN` 但没有 JWT 仍返回 `401`
- 管理员和服务顾问登录返回 `200`
- 有效 Token 访问受保护接口返回 `200`
- 顾问伪造 ADMIN 头创建车辆仍返回 `403`
- 管理员创建车辆返回 `201`
- 下游 `8081` 未发布到宿主机
- 成功时脚本退出码为 `0`

### 服务测试

```bash
cd services/gateway-service
mvn test

cd ../user-service
mvn test
```

原有服务回归测试：

```bash
cd ../vehicle-service && mvn test
cd ../part-service && mvn test
cd ../work-order-service && mvn test
```

### 第 09 周文档

- 安全设计：`docs/security.md`
- 周记录与截图：`docs/homework/week-09/`

## 删除与归档

补充了账号停用、车辆/配件软删除和工单取消流程，详细说明见 `docs/deletion-archive.md`。

主要接口：

```text
GET    /api/users
PATCH  /api/users/{id}/disable
DELETE /api/vehicles/{id}
DELETE /api/parts/{id}
POST   /api/work-orders/{id}/cancel
```

规则：

- 登录账号采用停用，不物理删除。
- 管理员不能停用自己或最后一个启用的管理员。
- 车辆存在活跃工单时不能删除。
- 配件存在库存预留时不能删除。
- 工单只允许从 `CREATED` 取消，取消后释放配件预留。
- 配件释放以工单 ID 作为幂等键，重复取消不会重复释放库存。
- 账号管理、车辆删除和配件删除仅允许 `ADMIN`；工单取消允许 `ADMIN` 和 `SERVICE_ADVISOR`。

Windows PowerShell 可直接执行不依赖 `jq` 的版本：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\config-test.ps1
```

## 第 10 周：Nacos 配置中心

第 10 周将共享连接池参数、Feign 超时和业务开关迁移到 Nacos Config：

- Group：`PERSONAL_GROUP`
- 环境：`CONFIG_ENV=dev` 或 `CONFIG_ENV=test`
- 共享配置：`common-mysql.yaml`、`common-feign.yaml`
- 动态配置接口：`GET /api/parts/config`

首次启动前发布配置：

```bash
bash scripts/publish-config.sh
```

启动并验证：

```bash
docker compose up -d --build
docker compose ps
bash scripts/smoke-test.sh
bash scripts/config-test.sh
```

完整 Data ID、Group、环境边界和安全说明见 `docs/configuration.md`，本周记录见 `docs/homework/week-10/index.md`。

## 第 11 周：RabbitMQ 异步消息

工单创建成功后发布 `WorkOrderCreatedEvent`，由独立的 `notification-service` 异步消费并保存门店通知。

消息拓扑：

- Exchange：`maintenance.work-order.exchange`
- Routing Key：`work-order.created`
- Queue：`maintenance.work-order.notification.queue`
- 死信队列：`maintenance.work-order.notification.dlq`

启动：

```bash
docker compose up -d --build
docker compose ps
```

测试：

```bash
bash scripts/message-test.sh
```

服务测试：

```bash
cd services/work-order-service
mvn test

cd ../notification-service
mvn test
```

新增端口：

- RabbitMQ 管理界面：`http://localhost:15672`
- `notification-service`：容器内 `8085`，不直接发布到宿主机

详细消息 JSON、生产消费流程和失败处理见 `docs/messaging.md`，本周记录见 `docs/homework/week-11/index.md`。

## 第 12 周：vehicle-service 服务扩容

第 12 周验证 `vehicle-service` 的水平扩容能力。通过 Docker Compose 启动两个车辆服务实例，让两个实例使用同一个服务名注册到 Nacos，并共同访问 `vehicle_db`。

### 扩容目标

- 将 `vehicle-service` 从一个实例扩展为两个实例。
- 让两个实例都以 `vehicle-service` 服务名注册到 Nacos。
- 通过网关访问 `/api/vehicles/**`，由负载均衡选择实例。
- 使用响应头 `X-Service-Instance` 观察实际处理请求的实例。
- 停止其中一个实例后，验证剩余实例仍能读取和写入车辆数据。

### 相关文件

- `docker-compose.yml`
- `compose.scale.yml`
- `services/vehicle-service/src/main/java/com/zjgsu/lby/vehicle/web/InstanceIdentityFilter.java`
- `scripts/scaling-test.sh`
- `docs/homework/week-12/index.md`

### 两个实例的配置

两个 `vehicle-service` 实例使用相同的服务配置：

```yaml
DB_URL: jdbc:mysql://vehicle-db:3306/vehicle_db
NACOS_SERVER_ADDR: nacos:8848
```

实例使用相同的服务名和内部端口 `8081`，但容器 ID 和 IP 地址不同。两个实例共同连接 `vehicle-db`，因此扩容增加的是请求处理能力，车辆数据仍然保存在同一个数据库中。

### 启动两个实例

```bash
docker compose up -d --scale vehicle-service=2 --no-recreate vehicle-service
```

查看车辆服务实例：

```bash
docker compose ps vehicle-service
```

如果使用扩容配置文件，可以执行：

```bash
docker compose -f docker-compose.yml -f compose.scale.yml up -d vehicle-service
```

### 验证请求分配

连续访问同一辆车的查询接口：

```http
GET http://localhost:8080/api/vehicles/{vehicleId}
```

查看响应头中的实例标识：

```text
X-Service-Instance: <instance-id>
```

如果两次请求的 `X-Service-Instance` 值不同，说明网关已经把请求分配给了不同的车辆服务实例。请求仍然通过网关的 `8080` 端口进入，网关根据 Nacos 中的实例列表完成服务发现和负载均衡。

### 验证实例故障恢复

停止车辆服务实例后重新查询：

```bash
docker compose stop vehicle-service
```

恢复服务：

```bash
docker compose start vehicle-service
```

服务重新启动并注册到 Nacos 后，网关可以重新发现健康实例，车辆查询接口恢复正常。

### 自动化测试

仓库提供了完整的扩容测试脚本：

```bash
bash scripts/scaling-test.sh
```

脚本会依次完成以下验证：

1. 以单实例启动 `vehicle-service`。
2. 通过网关登录并创建一辆测试车辆。
3. 扩展到两个车辆服务实例。
4. 多次查询同一车辆，确认请求到达两个不同实例。
5. 停止原始实例，验证剩余实例仍可以读取原记录。
6. 通过剩余实例创建并读取新的车辆记录。
7. 恢复两个实例，再缩容回一个实例。
8. 最后确认扩容期间创建的记录仍然可以查询。

测试成功时会输出：

```text
SCALING TEST PASSED
```

### 扩容结论

本周验证了服务实例扩容、Nacos 服务发现、网关负载均衡以及单实例故障后的继续处理能力。多个 `vehicle-service` 实例共享 `vehicle_db`，所以扩容不会产生多份车辆数据。当前方案主要解决服务处理能力和实例可用性问题，数据库连接池、并发写入控制和更复杂的数据分片仍需要单独设计。

详细记录和截图位于：

- `docs/homework/week-12/index.md`
- `docs/homework/week-12/screenshots/`
