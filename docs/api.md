# 汽车维修保养微服务系统 API 文档

## 1. 文档说明

本文档描述项目通过 API Gateway 对外提供的 REST API。客户端统一访问网关地址，网关根据路径将请求转发到对应的微服务。

默认网关地址如下：

```text
http://localhost:8080
```

服务之间的内部端口不建议直接从浏览器访问。对外调用优先使用网关地址。

## 2. 认证方式

除健康检查接口和登录接口外，业务接口通常需要携带 JWT：

```http
Authorization: Bearer <token>
```

### 2.1 登录

```http
POST /api/auth/login
Content-Type: application/json
```

请求体：

```json
{
  "username": "admin",
  "password": "你的演示密码"
}
```

成功返回 `200`，响应中包含令牌、令牌类型、有效时间、用户名和角色信息。后续请求使用返回的 token。

## 3. 网关健康检查

```http
GET /api/health
```

成功返回 `200`，用于检查网关是否能够正常响应。

## 4. 用户服务 API

网关路由前缀为 `/api/auth/**` 和 `/api/users/**`。

| 方法 | 路径 | 作用 |
|---|---|---|
| `POST` | `/api/auth/login` | 用户登录并获取 JWT |
| `GET` | `/api/users` | 查询用户列表 |
| `GET` | `/api/users/me` | 查询当前登录用户 |
| `PATCH` | `/api/users/{id}/disable` | 禁用指定用户 |

## 5. 车辆服务 API

网关路由前缀为 `/api/vehicles/**`。

### 5.1 创建车辆

```http
POST /api/vehicles
Authorization: Bearer <token>
Content-Type: application/json
```

```json
{
  "ownerName": "演示用户",
  "plateNumber": "浙A12345",
  "brand": "Volkswagen",
  "model": "Magotan",
  "mileage": 52000
}
```

字段说明：

| 字段 | 类型 | 说明 |
|---|---|---|
| `ownerName` | string | 车主姓名，不能为空，最多 100 个字符 |
| `plateNumber` | string | 车牌号，不能为空，最多 32 个字符 |
| `brand` | string | 品牌，不能为空，最多 64 个字符 |
| `model` | string | 车型，不能为空，最多 64 个字符 |
| `mileage` | integer | 里程数，不能小于 0 |

成功返回 `201`，响应中包含车辆 ID。

### 5.2 查询车辆列表

```http
GET /api/vehicles
Authorization: Bearer <token>
```

### 5.3 查询单辆车

```http
GET /api/vehicles/{id}
Authorization: Bearer <token>
```

### 5.4 删除车辆

```http
DELETE /api/vehicles/{id}
Authorization: Bearer <token>
```

## 6. 配件服务 API

网关路由前缀为 `/api/parts/**`。

### 6.1 创建配件

```http
POST /api/parts
Authorization: Bearer <token>
Content-Type: application/json
```

```json
{
  "code": "OIL-FILTER-DEMO",
  "name": "机油滤芯",
  "stockQuantity": 20
}
```

`stockQuantity` 不能小于 0。

### 6.2 查询配件配置

```http
GET /api/parts/config
Authorization: Bearer <token>
```

### 6.3 查询配件列表和详情

```http
GET /api/parts
GET /api/parts/{id}
Authorization: Bearer <token>
```

配件详情中可以查看库存数量和已预留数量。

### 6.4 预留配件

该接口主要由 `work-order-service` 通过 OpenFeign 调用，也可以用于内部联调。

```http
POST /api/parts/{id}/reservations
Authorization: Bearer <token>
Content-Type: application/json
```

```json
{
  "workOrderId": "工单ID",
  "quantity": 2
}
```

只有可用库存满足本次预留数量时，预留才会成功。

### 6.5 释放预留

```http
POST /api/parts/reservations/{workOrderId}/release
Authorization: Bearer <token>
Content-Type: application/json
```

```json
{
  "partId": "配件ID",
  "quantity": 2
}
```

工单取消或创建失败时，工单服务使用该接口释放之前的库存预留。

### 6.6 删除配件

```http
DELETE /api/parts/{id}
Authorization: Bearer <token>
```

配件仍存在有效库存预留时，接口返回 `409`。预留全部释放后才允许删除，成功返回 `204`。

## 7. 工单服务 API

网关路由前缀为 `/api/work-orders/**`。

### 7.1 创建维修工单

```http
POST /api/work-orders
Authorization: Bearer <token>
Content-Type: application/json
```

```json
{
  "vehicleId": "车辆ID",
  "partId": "配件ID",
  "partQuantity": 2,
  "serviceAdvisorName": "服务顾问",
  "technicianName": "维修技师",
  "faultDescription": "更换机油滤芯"
}
```

处理过程如下：

1. 校验车辆是否存在。
2. 通过 OpenFeign 调用配件服务预留库存。
3. 保存工单记录。
4. 发布工单创建事件到 RabbitMQ。
5. 返回创建成功的工单信息。

成功返回 `201`。车辆不存在、配件库存不足或业务规则不满足时，返回相应的错误状态码。

### 7.2 查询工单配置

```http
GET /api/work-orders/config
Authorization: Bearer <token>
```

### 7.3 查询工单列表

```http
GET /api/work-orders
GET /api/work-orders?vehicleId={vehicleId}
Authorization: Bearer <token>
```

### 7.4 查询工单详情

```http
GET /api/work-orders/{id}
Authorization: Bearer <token>
```

### 7.5 检查车辆是否存在有效工单

该接口主要供服务内部调用：

```http
GET /api/work-orders/internal/active-exists?vehicleId={vehicleId}
```

### 7.6 完成工单

```http
PATCH /api/work-orders/{id}/complete
Authorization: Bearer <token>
```

### 7.7 取消工单

```http
POST /api/work-orders/{id}/cancel
Authorization: Bearer <token>
```

取消成功后，工单状态变为 `CANCELLED`，之前预留的配件库存会被释放。重复取消采用幂等处理，不重复扣减或释放库存。

## 8. 通知服务 API

网关路由前缀为 `/api/notifications/**`。

### 8.1 查询工单通知

```http
GET /api/notifications/work-order/{workOrderId}
Authorization: Bearer <token>
```

该接口用于验证工单创建事件是否已经被通知服务消费并保存。

## 9. 常见响应状态码

| 状态码 | 含义 |
|---|---|
| `200` | 查询、登录或更新成功 |
| `201` | 创建资源成功 |
| `204` | 删除成功且无响应体 |
| `400` | 请求参数校验失败 |
| `401` | 未登录或 JWT 无效 |
| `403` | 当前角色没有权限 |
| `404` | 资源不存在 |
| `409` | 业务冲突，例如库存预留冲突或重复有效工单 |
| `503` | 依赖服务不可用 |

## 10. 创建工单的完整调用示例

```text
客户端
  ↓ POST /api/work-orders
 gateway-service
  ↓ JWT 校验和路由
 work-order-service
  ↓ OpenFeign 查询车辆
 vehicle-service
  ↓ OpenFeign 预留配件
 part-service
  ↓ 保存工单
 work-order-service
  ↓ 发布事件
 RabbitMQ
  ↓ 消费事件
 notification-service
```
