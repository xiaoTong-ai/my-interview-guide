# Flyway 数据库迁移

该目录存放 Flyway 自动执行的 PostgreSQL 数据库迁移脚本。应用启动时会按版本号执行 `V*.sql` 文件，并通过 `flyway_schema_history` 记录执行历史。

当前项目采用 Flyway 管理数据库 schema：

- `V1__init_schema.sql` 负责空库初始化。
- 后续 `V*.sql` 负责增量变更，必须保持幂等或可安全回放到对应版本状态。
- Hibernate `ddl-auto` 使用 `validate`，只校验 schema，不负责建表或改表。
- Spring AI pgvector 表结构也由 Flyway 创建，`initialize-schema` 应保持 `false`。
- 测试环境使用 H2 + `ddl-auto: create-drop`，默认关闭 Flyway。

不要用 `psql` 直接执行本目录迁移脚本，否则 Flyway 无法记录执行历史，后续启动可能出现版本状态不一致。

## 多人账号启用

`V20261208__user_accounts_and_resource_owners.sql` 新增账号及资源归属，调整简历和知识库为用户范围内去重。

- 注册入口创建普通账号；平台管理员可通过部署环境的 `APP_AUTH_ADMIN_USERNAME` 和 `APP_AUTH_ADMIN_PASSWORD` 首次初始化，密码需为 10 至 128 位。已有管理员不自动重置密码，也不将已有普通账号升级为管理员。初始化完成后可移除部署中的初始化密码。
- 登录会话保存在 Redis，浏览器只持有 HttpOnly Cookie；`APP_AUTH_SESSION_TTL` 默认 `12h`。HTTPS 部署设置 `APP_AUTH_SECURE_COOKIE=true`。
- 所有业务 API 及语音 WebSocket 现在要求登录。前端请求层自动发送会话 Cookie 和修改请求所需的 CSRF 令牌。
- 未归属历史记录的 `owner_id` 保持 NULL，登录用户不可见。上线前先备份，再由数据管理员明确选择目标账号并制定历史数据回填迁移；不要将历史记录公开或默认分配给第一个注册账号。
- 语音历史迁移需同时维护 `owner_id` 和旧的 `user_id` 字段，并确认简历、知识库、题目、面试及聊天关联属于同一用户。
- 本阶段不自动执行历史归属回填，也不修改现有 `.env` 或 Docker 配置。
