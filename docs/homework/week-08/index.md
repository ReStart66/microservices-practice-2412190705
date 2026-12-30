# 第 08 周：服务间同步调用与 OpenFeign

## 1. 跨服务业务流程

选择“创建维修工单”作为必须跨服务完成的流程：

1. 客户端调用 `work-order-service` 创建工单。
2. 工单服务先检查同一车辆是否已有活跃工单。
3. 工单服务通过 `VehicleClient` 调用 `vehicle-service` 校验车辆。
4. 工单服务通过 `PartClient` 调用 `part-service` 预留库存。
5. 全部成功后保存本地工单并返回 201 CREATED。

调用链路图见 `docs/service-communication.md`。

## 2. 使用 OpenFeign

### 依赖

`services/work-order-service/pom.xml` 增加：

- `spring-cloud-starter-openfeign`
- `spring-cloud-starter-loadbalancer`

启动类增加 `@EnableFeignClients`。

### 客户端

- `services/work-order-service/src/main/java/com/zjgsu/lby/workorder/client/VehicleClient.java`
- `services/work-order-service/src/main/java/com/zjgsu/lby/workorder/client/PartClient.java`

两个客户端均使用服务名，不包含固定 IP。

### 超时与错误

`application.yml` 配置：

```yaml
spring:
  cloud:
    openfeign:
      client:
        config:
          default:
            connectTimeout: 3000
            readTimeout: 5000
```

`ApiExceptionHandler` 将 Feign 下游状态转换为：

- 404：资源不存在
- 409：业务冲突
- 其他 Feign 调用失败：503

### 运行

```bash
docker compose up -d --build
docker compose ps
bash scripts/e2e-test.sh
```

### 结果

真实调用已验证：

- 正常创建工单返回 201 CREATED
- 重复创建返回 409
- 车辆服务下线后返回 503
- 依赖失败时没有写入工单
- 车辆服务恢复后重新返回 201

## 3. 负载均衡验证

使用根目录 `compose.scale.yml` 移除 part-service 的固定宿主机端口，并启动两个实例：

```bash
docker compose -f docker-compose.yml -f compose.scale.yml up -d --scale part-service=2
```

等待 Nacos 中出现两个健康 part-service 实例，通过 work-order-service 连续创建多张工单，然后查看：

```bash
docker compose -f docker-compose.yml -f compose.scale.yml logs --tail=300 part-service
```

验证结束后恢复单实例：

```bash
docker compose up -d --scale part-service=1
```

### 结果

请求日志中同时出现：

- `part-service-1` 的库存预留请求
- `part-service-2` 的库存预留请求

实际验证结果：

```text
part-service-1 reservation requests = 5
part-service-2 reservation requests = 5
```

说明 OpenFeign 结合 Spring Cloud LoadBalancer 实际访问了两个实例，且请求数量基本均衡。

## 4. 测试

执行：

```bash
bash scripts/e2e-test.sh
```

脚本从仓库根目录运行，覆盖：

- 三个服务健康检查
- 创建车辆和配件
- OpenFeign 跨服务创建工单
- 重复活跃工单 409
- 配件库存预留校验
- 车辆服务下线后的 503
- 依赖失败时不写入工单
- 车辆服务恢复后的 201

单元测试：

```bash
cd services/work-order-service
mvn test
```

测试覆盖 Feign 调用前的活跃工单规则、正常跨服务创建、车辆不存在和依赖服务不可用。写请求超时后的远端执行结果可能未知，当前实现不自动重试。

## 截图

- `screenshots/01-feign-clients.png`：OpenFeign 客户端和调用代码
- `screenshots/02-feign-runtime-lb-503.png`：真实 201、409、503、恢复和双实例请求日志