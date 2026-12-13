# 简历局部改写与控制台诊断

## 定位改写

后端对当前版本的正文划分不可变、带编号的片段。模型优先返回 `fragmentId` 和该片段完整的 `after`，后端根据编号取回实际原文。

旧输出仍可返回 `before`：优先精确定位，否则仅允许空白和 Unicode NFKC 兼容表示差异。补丁始终使用原稿实际字符和换行，不把归一化结果写回正文。不同数字、技术名、无法唯一匹配的片段不会自动替换。

相同片段通过编号选择后，会为补丁加上不变上下文，确保现有前端可以唯一采纳。不存在的编号、编号与原文冲突、超长输出均拒绝。

事实不足时不生成虚假业绩或数字；返回具体补充原因。预览与导出沿用原稿字体、配色和标题样式，允许自动换行分页；草稿保存独立于 PDF 渲染，不再受原文字对象宽度限制。

## 安全日志

- `NEEDS_INPUT`：缺少本人需要补充的事实。
- `INVALID_OUTPUT`：空改写或超过长度限制。
- `INVALID_FRAGMENT_ID` / `FRAGMENT_MISMATCH`：编号不存在或与模型所抄原文冲突。
- `FRAGMENT_NOT_FOUND` / `FRAGMENT_AMBIGUOUS`：片段不存在或无法唯一定位。
- `NO_CHANGE`：没有有效改写。
- `TIMEOUT` / `INTERRUPTED` / `MODEL_CALL_FAILED`：调用未正常完成。
- `BUSINESS_REJECTED`：其他已有业务校验拒绝。

日志只包含任务 ID、建议序号、固定原因码、文本长度和脱敏堆栈，不包含简历或模型解释正文。接口业务异常补充 HTTP 方法、路由模板和代码位置，不记录 URL 参数。

改写消费者捕获并保存业务失败后仍须 ACK 队列消息，因此外层日志使用 `message handled`，不再误称 `task completed`。

## 中文编码

应用和 Logback 保持 UTF-8。`bootRun` 的 stdout/stderr 字节先由 UTF-8 行解码器还原，再交给 Gradle 控制台日志系统，避免把 UTF-8 中文按 GBK 解读；多字节字符跨缓冲区仍完整保留。

构建器保留本地文件编码，不全局强制 UTF-8，以兼容 Windows 中文路径中的 JVM 参数文件（[Gradle 问题 #30304](https://github.com/gradle/gradle/issues/30304)）。Gradle 控制台保留本机原有编码，不改变系统代码页或用户 IDE 配置。编码校验同时断言转发前的中文字符正确，避免因终端展示方式不同而误判。

检查命令：

```powershell
./gradlew :app:test --no-daemon
./gradlew :app:verifyConsoleEncoding --no-daemon --console=plain
```

第二条命令不启动 Spring、不连接数据库或模型，检查应用 stdout、stderr、Logback 经 Gradle 转发后的中文。修改后需要重新启动 `bootRun`，已有控制台乱码不会被追溯修正。
