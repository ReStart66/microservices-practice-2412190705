# Nacos 配置中心设计

## 目标

汽车维修保养管理系统使用 Nacos Config 集中维护非敏感配置，避免把连接池、Feign 超时和业务阈值同时写死在多个服务包中。数据库密码、JWT 签名密钥和 Nacos 管理密码仍然只从环境变量读取，不写入 Nacos 配置或 Git。

## 命名空间与分组

| 项目 | 值 |
|---|---|
| Nacos 命名空间 | `public`（默认） |
| 配置 Group | `PERSONAL_GROUP` |
| 环境变量 | `CONFIG_ENV=dev` 或 `CONFIG_ENV=test` |
| 配置格式 | YAML |

服务通过环境变量选择环境配置：

```yaml
spring:
  config:
    import:
      - "optional:nacos:common-mysql.yaml?group=PERSONAL_GROUP"
      - "optional:nacos:part-service-${CONFIG_ENV:dev}.yaml?group=PERSONAL_GROUP&refreshEnabled=true"
```

## Data ID 清单

| Data ID | 环境 | 使用服务 | 用途 |
|---|---|---|---|
| `common-mysql.yaml` | 共享 | user / vehicle / part / work-order | Hikari 连接池参数 |
| `common-feign.yaml` | 共享 | work-order | Feign 连接和读取超时 |
| `part-service-dev.yaml` | dev | part-service | 开发环境低库存预警阈值 |
| `part-service-test.yaml` | test | part-service | 测试环境低库存预警阈值 |
| `work-order-service-dev.yaml` | dev | work-order-service | 开发环境补偿开关 |
| `work-order-service-test.yaml` | test | work-order-service | 测试环境补偿开关 |
| `gateway-service-dev.yaml` | dev | gateway-service | 网关连接与响应超时 |
| `gateway-service-test.yaml` | test | gateway-service | 测试环境网关超时 |

本地源文件位于根目录 `nacos-config/`，Data ID 与文件名保持一致。

## 开发与测试环境

`dev` 配置用于本地 Compose 演示：

```yaml
maintenance:
  environment: dev
  part:
    low-stock-threshold: 5
```

`test` 配置用于自动测试或课堂演示：

```yaml
maintenance:
  environment: test
  part:
    low-stock-threshold: 8
```

切换环境时修改本地 `.env`：

```text
CONFIG_ENV=test
```

然后重新启动业务服务。开发环境与测试环境使用不同 Data ID，不需要重新打包镜像。

## 动态配置实现

`part-service` 的 `PartSettings` 使用 `@RefreshScope` 和 `@Value`：

```java
@RefreshScope
@Component
public class PartSettings {
    @Value("${maintenance.environment:dev}")
    private String environment;

    @Value("${maintenance.part.low-stock-threshold:5}")
    private int lowStockThreshold;
}
```

配置读取接口：

```http
GET /api/parts/config
Authorization: Bearer <JWT>
```

返回示例：

```json
{
  "environment": "dev",
  "lowStockThreshold": 5
}
```

修改 `part-service-dev.yaml` 中的 `low-stock-threshold` 后，无需重启服务，接口返回值会随 Nacos 刷新而变化。

`work-order-service` 还通过 `maintenance.work-order.compensation-enabled` 控制本地保存失败后的补偿调用，可通过以下接口观察：

```http
GET /api/work-orders/config
```

## 发布配置

在仓库根目录执行：

```bash
bash scripts/publish-config.sh
```

Windows PowerShell：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\publish-config.ps1
```

该脚本将共享配置、dev 配置和 test 配置发布到 `PERSONAL_GROUP`。真实密码与 Token 只从 `.env` 读取，不输出。

## 动态验证

启动完整 Compose 后执行：

```bash
bash scripts/config-test.sh
```

脚本执行以下检查：

1. 登录 Nacos 和业务系统。
2. 读取 `/api/parts/config`，确认环境和阈值来自 Nacos。
3. 修改 Nacos 阈值。
4. 轮询接口，确认无需重启即可读取新值。
5. 对比 `part-service` 容器 ID 和 `StartedAt`，确认容器未重建。
6. 退出时自动恢复原始 dev 配置。

成功输出示例：

```json
{
  "status": "PASS",
  "environment": "dev",
  "dataId": "part-service-dev.yaml",
  "group": "PERSONAL_GROUP",
  "beforeThreshold": 5,
  "afterThreshold": 7,
  "sameContainer": true,
  "sameStartedAt": true
}
```

Windows PowerShell 可直接执行不依赖 `jq` 的版本：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\config-test.ps1
```

## 安全边界

- `.env` 已加入 `.gitignore`，不提交真实密码或签名密钥。
- Nacos 只保存非敏感连接池、业务开关和超时参数。
- `JWT_SECRET`、数据库密码和 Nacos 管理密码继续通过环境变量注入。
- `config-test.sh` 不打印 Token 或密码。
- Nacos 控制台仅绑定 `127.0.0.1`，不暴露到公网。
