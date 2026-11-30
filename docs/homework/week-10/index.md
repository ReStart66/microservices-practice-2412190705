# 第 10 周作业记录

## 配置中心

在 `user-service`、`vehicle-service`、`part-service`、`work-order-service` 和 `gateway-service` 中加入 `spring-cloud-starter-alibaba-nacos-config`，通过 `spring.config.import` 加载共享配置和服务配置。服务发现和配置中心都使用 `PERSONAL_GROUP`，配置通过 Data ID 区分服务与环境。

发布命令：

```bash
bash scripts/publish-config.sh
```

Windows PowerShell：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\publish-config.ps1
```

验证结果：启动日志显示共享配置和服务配置加载成功。

截图：

![配置导入](screenshots/01-config-import.png)
![动态刷新代码](screenshots/02-refresh-scope.png)

## 多环境配置

已建立 `dev` 和 `test` 两套配置。环境由 `.env` 中的 `CONFIG_ENV` 控制，Data ID 根据服务名和环境自动拼接。详细 Data ID、Group 和用途见 `docs/configuration.md`。

主要区别：

| 配置 | dev | test |
|---|---|---|
| `part-service-*.yaml` 低库存阈值 | 5 | 8 |
| `work-order-service-*.yaml` 补偿开关 | true | false |
| `gateway-service-*.yaml` 响应超时 | 8s | 5s |

多环境配置截图：

![Nacos 多环境配置](screenshots/03-nacos-multi-env.png)
![Nacos 配置详情](screenshots/04-nacos-config-detail.png)

## 动态配置验证

`PartSettings` 使用 `@RefreshScope` 读取 `maintenance.part.low-stock-threshold`。通过 `/api/parts/config` 可以看到当前环境和阈值。

执行：

```bash
bash scripts/config-test.sh
```

实际验证中阈值从 5 动态刷新为 7，接口无需重启即可返回新值；`part-service` 容器 ID 和 `StartedAt` 均未变化。脚本退出时会把配置恢复为 dev 默认值。

截图：

![动态配置刷新结果](screenshots/05-dynamic-refresh-pass.png)

Windows PowerShell 可直接执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\config-test.ps1
```

## 安全配置

- `.env` 未提交，真实密码、Nacos Token 和 JWT 密钥只保存在本地。
- `.env.example` 提供占位值，并新增 `CONFIG_ENV`、`NACOS_CONFIG_GROUP`。
- Nacos 只保存非敏感配置。
- 验证脚本不打印密码或 Token。
- 自动测试关闭 Nacos Config，不依赖真实 Nacos 或 MySQL。

## 可重复验证

```bash
docker compose up -d --build
docker compose ps
bash scripts/smoke-test.sh
bash scripts/config-test.sh
```

各服务测试：

```bash
cd services/part-service && mvn test
cd ../work-order-service && mvn test
cd ../user-service && mvn test
cd ../vehicle-service && mvn test
cd ../gateway-service && mvn test
```
