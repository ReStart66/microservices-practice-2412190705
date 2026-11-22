# 数据库设计

## 数据库概览

- 数据库：MySQL 8.x（本机验证版本为 8.0.43）
- 数据库名：`maintenance`
- 字符集：`utf8mb4`
- ORM：Spring Data JPA / Hibernate

## 实体关系

```mermaid
erDiagram
    VEHICLES ||--o{ WORK_ORDERS : owns
    VEHICLES {
        varchar(36) id PK
        varchar(100) owner_name
        varchar(32) plate_number UK
        varchar(64) brand
        varchar(64) model
        int mileage
        timestamp created_at
    }
    WORK_ORDERS {
        varchar(36) id PK
        varchar(36) vehicle_id FK
        varchar(100) service_advisor_name
        varchar(100) technician_name
        varchar(1000) fault_description
        varchar(20) status
        timestamp created_at
        timestamp completed_at
    }
```

关系说明：一辆车可以有多张维修工单，一张维修工单只能属于一辆车。

## vehicles 表

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | `varchar(36)` | PK | UUID |
| `owner_name` | `varchar(100)` | NOT NULL | 车主姓名 |
| `plate_number` | `varchar(32)` | NOT NULL, UNIQUE | 车牌号 |
| `brand` | `varchar(64)` | NOT NULL | 品牌 |
| `model` | `varchar(64)` | NOT NULL | 车型 |
| `mileage` | `int` | NOT NULL | 当前里程，不小于 0 |
| `created_at` | `timestamp` | NOT NULL | 建档时间 |

约束名称：`uk_vehicles_plate_number`。

## work_orders 表

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | `varchar(36)` | PK | UUID |
| `vehicle_id` | `varchar(36)` | NOT NULL, FK | 所属车辆 |
| `service_advisor_name` | `varchar(100)` | NOT NULL | 服务顾问 |
| `technician_name` | `varchar(100)` | NOT NULL | 维修技师 |
| `fault_description` | `varchar(1000)` | NOT NULL | 故障描述 |
| `status` | `varchar(20)` | NOT NULL | 工单状态 |
| `created_at` | `timestamp` | NOT NULL | 创建时间 |
| `completed_at` | `timestamp` | NULL | 完成时间 |

外键：`vehicle_id` 引用 `vehicles(id)`。

## 业务约束

- 车牌号在车辆表中唯一。
- 工单必须关联已存在车辆。
- 同一车辆不能同时有多张 `CREATED` 或 `IN_PROGRESS` 工单；该规则在 Service 中检查，因为约束依赖当前状态集合。
- 工单完成后写入 `completed_at`，状态更新为 `COMPLETED`。

## 测试数据

测试使用 H2 内存数据库，`ddl-auto: create-drop`。Repository、Service 和 API 测试会在每个测试中自行创建数据并通过事务或测试框架回滚，不依赖本机 MySQL 历史数据。

MySQL 手工验证可使用 `monolith/scripts/sample-data.sql`。


## 第 09 周认证数据表

`user-service` 使用独立数据库 `user_db`，只拥有 `user_accounts` 表：

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | `bigint` | PK, AUTO_INCREMENT | 账号 ID |
| `username` | `varchar(50)` | NOT NULL, UNIQUE | 登录名 |
| `password_hash` | `varchar(100)` | NOT NULL | BCrypt 哈希，不保存明文 |
| `role` | `varchar(30)` | NOT NULL | `ADMIN` 或 `SERVICE_ADVISOR` |
| `display_name` | `varchar(80)` | NOT NULL | 显示名称 |
| `enabled` | `boolean` | NOT NULL | 是否允许登录 |
| `created_at` | `timestamp` | NOT NULL | 创建时间 |

`user_accounts.password_hash` 由初始化代码对本地环境变量中的初始密码执行 BCrypt 后生成。`user-service` 不访问其他服务的数据库，其他服务也不读取账号表。

## 删除与归档相关变更

| 表 | 新增字段/表 | 说明 |
|---|---|---|
| `user_accounts` | `disabled_at` | 账号停用时间，账号不物理删除 |
| `vehicles` | `active`、`deleted_at` | 车辆软删除标记 |
| `parts` | `active`、`deleted_at` | 配件软删除标记 |
| `work_orders` | `cancelled_at`、`CANCELLED` 状态 | 工单取消时间 |
| `part_reservations` | 新表 | 按工单 ID 保存配件预留，支持幂等释放 |

`part_reservations` 字段：

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `work_order_id` | `varchar(36)` | PK | 工单 ID，也是幂等键 |
| `part_id` | `varchar(36)` | NOT NULL | 配件 ID |
| `quantity` | `int` | NOT NULL | 预留数量 |
| `status` | `varchar(20)` | NOT NULL | `ACTIVE` 或 `RELEASED` |
| `created_at` | `timestamp` | NOT NULL | 预留时间 |
| `released_at` | `timestamp` | NULL | 释放时间 |
