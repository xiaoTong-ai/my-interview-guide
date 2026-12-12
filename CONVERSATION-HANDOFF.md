# AI 面试平台开发对话交接摘要

整理日期：2026-12-10。

更新日期：2026-12-11。S6 已提交为 `e9c6c1c`，S7 与 OpenTalking 接入已提交为 `80cb204`。本摘要下文的早期 Git/测试记录属于历史快照，当前交付说明以 `S6-ACCEPTANCE.md`、`S7-ACCEPTANCE.md` 及实际代码为准。S7 连接稳定性补强已提交为 `753c27e`。S8 算法题练习已开发并通过本轮自动验证，待用户手动验收，说明见 `S8-ACCEPTANCE.md`。

用途：在新对话中提供项目背景、开发进度、验证结果与协作约定。开始新任务时，请先检查当前 Git 状态和实际代码，再继续开发。早期章节的测试记录属于历史快照；S8 本轮重新运行的自动验证结果见 `S8-ACCEPTANCE.md`。

## 1. 项目位置与技术栈

项目目录：

```text
D:\计算机学习\Github项目\AI面试平台\interview-guide
```

开发环境为 Windows、PowerShell、IntelliJ IDEA。

- 后端：Spring Boot 4.1.0、Java 25、Gradle、Spring AI 2.0.0。
- 前端：React 18、TypeScript、Vite、TailwindCSS 4。
- 数据库：PostgreSQL、pgvector，向量维度 1024，COSINE 距离。
- 缓存与异步：Redis、Redisson、Redis Stream。
- 文件存储与解析：RustFS/S3、Apache Tika。
- 项目规则：根目录 `AGENTS.md`，以及 `.claude/rules/` 中的相关规则。

关键开发约束：

- 后端遵循 Controller → Service → Repository，响应统一使用 `Result<T>`，业务异常使用 `BusinessException`。
- 事务范围保持最小，不在事务内调用 LLM、S3 或外部 HTTP，不在同类内部调用带 `@Transactional` 的方法。
- 聊天模型通过 `LlmProviderRegistry` 获取，结构化输出使用 `StructuredOutputInvoker`，Prompt 放入 `.st` 模板。
- 前端 API、共享类型、路由常量分别放入现有集中目录。
- 敏感配置不得提交到 Git。

## 2. 原有功能与扩展目标

原有功能：

- 简历上传、分析和改进建议。
- 多岗位、多难度的文字与语音模拟面试。
- 面试结束后的分析与建议。
- 个人知识库批量上传、知识问答、基于知识库的面试。

此前已整理扩展 PRD，并制作成 HTML 页面：

```text
docs/prd/index.html
```

该目录可能被 Git 忽略，需要直接检查本地文件。

扩展目标包括账号与数据隔离、面试记录、动态追问、逐题复盘、学习资料推荐、薄弱题本、单题重练，以及视频面试、数字人和算法题练习。此前用户也要求参考以下开源项目的功能及 UI：

- https://github.com/xgwangdl/AI-Interview
- https://gitee.com/zayro/ai-interview

本摘要不代替原 PRD，也不代表重新核验了上述开源项目的当前情况。

## 3. 阶段进度

| 阶段 | 主要内容 | 当前进度 |
| --- | --- | --- |
| S1 | 账号体系与个人数据隔离 | 已开发，用户已手动测试核心功能 |
| S2 | 面试过程记录、语音与文字留存 | 已开发，后续修复过相关问题 |
| S3 | 动态追问与面试过程控制 | 已开发 |
| S4 | 逐题复盘与知识库学习资料推荐 | 已开发 |
| S5 | 薄弱题本与单题重练 | 已开发，并已提交到本地 Git |
| S6 | 视频模拟面试 | 已开发并提交；独立视频单题重练仍待补齐 |
| S7 | 数字人面试官 | 已开发并提交；OpenTalking 已在 D 盘部署，连接生命周期补强已提交为 753c27e |
| S8 | 算法题练习 | 已实现 Java 题库、隔离判题、历史、辅导与题本联动；自动验证结果见 S8-ACCEPTANCE.md，待用户手动验收 |

以上为开发进度概况。后续仍需结合代码、真实服务联调与用户验收判断完成情况，不能把已有代码直接视为所有场景均已验收。

## 4. S1—S4 已实现的重点

### S1：账号与数据隔离

- 注册、登录、退出。
- 个人资料维护与修改密码。
- Redis 会话、CSRF 校验及相关权限控制。
- 简历、知识库、面试、聊天等资源的数据归属校验。
- 语音 WebSocket 身份验证。
- 登录注册页的提示文案优化，以及确认密码图标补充。

用户已明确反馈：注册、登录以及账号与数据隔离的核心功能测试没有问题。

### S2：面试记录

- 保存面试问题与用户回答。
- 文字面试保存文字，语音面试保存录音与转写。
- 支持面试历史与相关详情查看。
- 曾修复文字面试达到题数上限后仍继续出题、语音面试评分相关问题。

### S3：动态追问

- 根据用户回答动态追问。
- 面试官风格调整。
- 主问题数、追问轮数、有效面试时间及重复追问控制。
- 保存追问依据，方便复盘。
- 暂停、继续及相关面试控制。
- 修复选择“AI Agent 开发”后，语音面试页面仍显示“Java 后端开发”的问题。

### S4：复盘与学习资料

- 逐题展示问题、回答、评价、证据和改进建议。
- 推荐个人知识库中的相关学习资料。
- 校验资料归属、版本和可用性。
- 异步评估、失败状态与重试处理。
- 审查并修复过语音问答对应、事务边界、重复评分、删除后的异步写入等问题。

限制：精细的有效发声语速、停顿、口头禅统计仍受原始音频证据能力限制，不能虚构分析结果。

相关验收说明见根目录 `S3-ACCEPTANCE.md`、`S4-ACCEPTANCE.md`。

## 5. S5 已实现的功能

### 5.1 薄弱题本

- 从逐题复盘中手动收藏问题。
- 可选择开启自动收录，默认关闭，默认低分阈值为 60，可配置。
- 自动收录只处理开启后生成、评价可靠、分数低于阈值且具有薄弱原因的复盘结果。
- 支持搜索、分页及题型、原因、主题、来源、掌握状态等筛选。
- 支持“待练习、练习中、已掌握”等状态管理。
- 高分不会自动将题目标记为“已掌握”，由用户确认。
- 移出题本后抑制重复自动收录；再次手动收藏不会恢复旧练习。
- 删除原面试后，已收藏的题目快照与独立练习仍可保留。

初始题型包括基础知识、项目经历、系统设计、行为问题、场景分析、算法编程，可手动修正。

薄弱原因包括概念错误、关键点遗漏、缺少项目证据、表达不完整、逻辑不清、答非所问，可多选。

### 5.2 单题重练

- 支持独立文字练习和语音练习，不覆盖原模拟面试回答。
- 保存多次练习记录与评估结果。
- 对比原始回答、首次可靠练习和最新练习。
- 支持个人知识库资料推荐及引用校验。
- 语音支持录音上传、归档、转写，用户确认或修改转写后正式提交。
- 分别保留原始转写与最终提交内容。
- 支持异步评估、失败重试、防重复提交和删除后的文件清理。
- 使用持久化任务状态、租约和任务令牌，控制迟到结果及并发写入。
- 接口进行账号与资源归属校验。

### 5.3 明确限制

- 未正式提交的文字输入没有自动保存，刷新可能丢失。
- 尚未上传的录音只存在于浏览器本地。
- 默认单次录音最长 300 秒，使用页面录制的 16kHz、16bit、单声道 PCM WAV。
- 默认每个账号最多 20 个未完成练习。
- 云端 ASR、LLM、S3 的真实联调仍需手动验收。
- 分数不能跨模型或评分规则直接宣称可比。
- S5 中“算法编程”只是题型分类，不包含代码执行或在线判题。
- S5 不包含视频面试和数字人。

## 6. 当前 Git 状态与重要文件

本次整理文档前实际检查结果：

- 当前分支：`codex/s5-question-practice`。
- S5 最新提交：`fb5581e feat(practice): 实现薄弱题本与文字语音单题重练`。
- 创建本摘要前，工作区没有未提交修改。
- 本次仅新增交接文档，不修改业务代码；未执行 Commit 或 Push。
- 未核验是否已将 S5 推送到远程仓库。

此前聊天摘要中的“S5 尚未提交”已过时，应以上述实查结果为准。新对话开始时仍需重新运行 `git status` 和 `git log`。

近期提交：

```text
fb5581e feat(practice): 实现薄弱题本与文字语音单题重练
dbe76cb feat(review): 实现 S4 逐题复盘与知识库资料推荐
3605c7a fix(voice): 修复面试岗位显示不一致的问题
c5172a5 feat(interview): 实现 S3 文字与语音动态追问面试
```

S5 主要文件：

```text
S5-ACCEPTANCE.md
app/src/main/java/interview/guide/modules/practice/
app/src/main/resources/db/migration/V20261212__question_book_and_practice.sql
app/src/main/resources/prompts/practice-comparison.st
app/src/test/java/interview/guide/modules/practice/
frontend/src/pages/QuestionBookPage.tsx
frontend/src/pages/QuestionPracticePage.tsx
frontend/src/api/practice.ts
frontend/src/types/practice.ts
frontend/e2e/practice.spec.ts
```

同时修改了路由、侧边栏、复盘收藏入口、部分复盘模型和配置。S5 API 前缀为 `/api/question-book`，页面路由为 `/question-book` 和 `/question-book/:id`。

注意：`S5-ACCEPTANCE.md` 中的“当前代码未 Commit/Push”是交付时的历史记录，当前本地提交状态以 Git 为准。

## 7. 已有验证结果

以下结果来自此前 S5 开发过程：

- 后端完整测试一次：1084 项，0 失败，35 跳过。
- 最后补充修改后的 S5 专项测试：19 项全部通过。
- 前端生产构建通过。
- 浏览器完整测试首次：68 项中 67 项通过，1 项原有简历上传测试超时。
- 随后重新运行简历上传与最新 S5 测试：15 项全部通过。

不能表述为“全部 68 项在同一次运行中通过”，也不能把早先的完整后端测试说成最后修改后的重新全量测试。

后端专项测试包括收藏去重、自动收录条件、归属校验、移出与重新收藏、筛选、提交幂等、录音与转写、异步任务失败、迟到结果、迁移及空题目保护等。

自动化测试模拟云端服务，不代表真实设备权限、网络延迟、ASR、LLM 与 S3 均完成联调。

## 8. 本地运行与排错经验

### 8.1 常用命令

在项目根目录执行：

```powershell
.\gradlew.bat :app:compileJava
.\gradlew.bat :app:test --no-daemon
.\gradlew.bat :app:bootRun
docker compose -f docker-compose.dev.yml up -d
```

在 `frontend` 目录执行：

```powershell
npm.cmd run dev
npm.cmd run build
npm.cmd run test:e2e
```

本机此前没有全局 `pnpm`，可使用上述 npm 命令。Playwright 启动配置已调整为直接使用本地 Vite，避免依赖全局 pnpm。

### 8.2 Java 与中文路径

Gradle 必须使用 Java 25，不能误用默认 Java 17。此前使用的 JDK：

```text
C:/Users/72646/.gradle/jdks/eclipse_adoptium-25-amd64-windows.2
```

中文目录曾导致 Gradle 测试工作进程异常，此前使用以下外部初始化脚本，将构建输出重定向到英文路径：

```text
C:/Users/72646/.codex/visualizations/2026/12/08/01a2538a-ad40-7640-9608-4e52117dd0b3/ascii-build.gradle
```

必要时检查脚本是否仍存在，再使用：

```powershell
$env:JAVA_HOME = 'C:/Users/72646/.gradle/jdks/eclipse_adoptium-25-amd64-windows.2'
$env:JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8'
.\gradlew.bat -I 'C:/Users/72646/.codex/visualizations/2026/12/08/01a2538a-ad40-7640-9608-4e52117dd0b3/ascii-build.gradle' :app:test --offline --no-daemon
```

该方式仅是此前本机可用的验证办法；离线模式需要依赖已缓存，其他环境应使用自己的有效路径。

### 8.3 服务与数据库

- Docker 提示找不到 `dockerDesktopLinuxEngine` 时，检查 Docker Desktop 是否启动并运行 Linux 容器。
- 后端默认端口 8080，被占用时先确认占用进程，避免重复启动服务。
- 本地此前开发数据库连接为 `localhost:5433/interview_guide`，Redis 映射端口为 6380；实际配置以当前 Compose 与环境变量为准。
- 不在本摘要中记录密码、API Key 等敏感信息。
- IDEA 的 `Cannot resolve table` 可能来自数据库迁移未执行、数据源未刷新或关联配置问题，不能仅凭静态提示认定运行失败。
- Git Commit 不会执行数据库迁移，启动后端才会由 Flyway 按配置执行待执行迁移。
- S4 对应迁移 `V20261211`，S5 对应迁移 `V20261212`。
- 此前未为 S5 手动修改用户的实际数据库。本次没有查询实际数据库的迁移状态，需要后续重新确认。

S4 数据库检查示例，可在 IDEA 已连接数据源的查询控制台执行：

```sql
SELECT to_regclass('public.review_evaluations');

SELECT version, description, success
FROM flyway_schema_history
WHERE version = '20261211';
```

数据库查询控制台可从右侧 Database 工具窗口，在目标数据源上右键，选择 New → Query Console。迁移完成后刷新数据源，再判断表解析问题。

## 9. 后续协作约定

- 开发前检查 Git 状态，保护用户已有修改。
- 新分支默认使用 `codex/` 前缀。
- 每次修改代码后，都要提供合适的 Commit Message。
- 用户自己在 IDEA 中提交，不要未经要求自动 Commit 或 Push。
- 修改后说明功能变化、验证结果、已知限制及手动测试步骤。
- 用户希望先了解阶段任务，再开始对应阶段开发。
- 不要把 IDEA 静态检查提示全部当作运行错误，也不要未检查具体内容就全部忽略。
- 用户可能继续询问 Commit、分支、提交记录、数据库控制台及前后端重启方法，解释时使用清晰的操作步骤。

本次文档可用的提交信息：

```text
docs: 补充项目开发对话交接摘要
```

## 10. 新对话的建议起点

先读取 `AGENTS.md`、当前 PRD 和相关阶段验收文档，再检查 Git 分支、提交及工作区。根据用户下一条明确要求继续工作。

当前 S6、S7 代码均已存在。继续任务时先核对当前用户要求与对应验收说明，避免根据早期快照重复开发。S7 尚需真实 ASR/LLM/TTS/S3 与实际设备的一整场业务验收；已有独立 QuickTalk 渲染与 Windows WebRTC 验证不能替代完整业务验收。该段为 S7 交付时的快照；用户随后要求继续下一功能，S8 已在本轮实现并完成自动验证，见下节及 `S8-ACCEPTANCE.md`。


## 2026-12-11：S8 算法题练习交付

- 本轮基于 `753c27e`，新增 `modules/algorithm`、前端 `/algorithms` 与独立 `scripts/judge`；不自动 Commit/Push。
- Flyway 新增 `V20261216__algorithm_practice.sql`：题库、个人进度、幂等提交记录及三道项目原创题。已有数据库需重启后端后由 Flyway 迁移；本轮未操作用户 IDEA 中正在运行的旧后端。
- 当前首版只支持 Java 25，程序入口 Main、标准输入输出。题目不可变，每条录入生成独立的版本 1；其他语言、在线编辑已发布题和 AI 自动生成题未纳入本轮实现。
- 公共/私有题、搜索筛选、草稿与修订冲突、样例/自定义运行、正式提交、取消、历史恢复和个人记录清理均已实现。
- 新增 Docker 本地隔离判题服务，固定 JDK 镜像摘要、非 root、禁网、只读根目录、资源与并发限制；容器不挂载宿主机文件和 Docker socket。Java 主应用只通过带专用令牌的 loopback HTTP 调用。
- 正式提交不返回隐藏测试 stdout/运行时异常详情；参考解在一次正式提交结束后解锁。服务异常单独记录 SYSTEM_ERROR，不归因为用户答错；掌握状态不自动改写。
- 分级 AI 提示复用模型注册和结构化输出；已有算法薄弱题可跳转相关题库搜索，算法题可收录统一题本并回到编码页；个人知识库引用打开前重新校验。
- 本机已完成判题服务 setup，令牌及运行文件仅保存在忽略的 `.env` / `data/algorithm-judge/`；不得提交或在对话输出。服务默认 127.0.0.1:8091，通过 manage.ps1 管理。
- 完整验收步骤、测试结果与当前限制见 `S8-ACCEPTANCE.md`。真实云端 LLM 辅导和真实知识库检索链路仍需用户在自己的服务配置下验收，不能把浏览器 API 模拟测试视为云端验收。

- S8 最终自动验证：完整后端 1136 项（0 失败、0 错误、35 跳过），其中 S8 新增 15 项全部通过；真实 Docker 沙箱 8 项、Chromium 浏览器 73 项均全通过；前端生产构建及 git diff --check 通过。判题服务已启动且健康，测试结束无遗留判题容器。


## 2026-12-11：后端启动错误排障

- 用户日志根因：Redis localhost:6380 连接被拒绝，导致登录会话 Bean 与 Tomcat 初始化失败。端口配置正确，项目三个依赖容器已停止。
- 已恢复原有 interview-postgres、interview-redis、interview-rustfs，全部 healthy；未重建容器或删除数据。
- 已实际通过根目录 gradlew :app:bootRun 启动后端，Tomcat 监听 8080，日志 Started App；V20261216 算法题迁移执行成功。本机 8091 判题服务也正常。
- 本次为运行环境恢复，无需修改 Java 业务代码。后续启动前先启动开发依赖，避免与已有 8080 后端或 Docker interview-app 重复启动。


### 8080 端口冲突后续处理

上轮为验证恢复而启动的后端进程 PID 68728 留在 8080，导致用户再次 bootRun 发生端口冲突。已核对进程身份并停止该验证实例，确认 8080 无监听；PostgreSQL、Redis、RustFS 保持 healthy。现在由用户自己的终端/IDE 启动后端，不再额外启动验证实例占用 8080。


## 2026-12-12：根据桌面实测清单修复

- 判题失败根因是独立判题进程未运行；已恢复 8091 服务，并以真实 HTTP + Docker 执行“不同元素个数”参考解，全部 3 个用例通过。默认 Main 模板仍需用户完成解法，不应承诺模板通过样例。
- 判题后台异常保留已知用例总数/进度，系统失败给出服务/Docker 检查提示。页面不再把未执行伪装成 0/0 用例结果，展示提交 ID 排查编号、重新判题入口；缩短编辑器，操作栏保持可见。
- 语音/视频记录新增批量查询的有效回答数、作答录音秒数；没有有效回答时屏蔽历史占位分数，有效作答得到的真实零分仍保留。重复结束不改写原结束时间或重新排队评估。
- actualDuration 字段为兼容保留会话存续时间，包含离线/等待；列表不再把它当作实际作答时间。实际录音有记录才展示，未记录时明确说明，不回填或臆造历史时长。原始历史数据没有被删除或重写。
- 列表区分已结束、未作答、已评分；平均分与已评分数量仅统计有效分数。新增统计回归覆盖无作答零分排除及有效零分保留。
- 简历 Prompt 禁止编造量化成果，模板中的 QPS/RT 示例数字改为真实指标占位；新分析的 recommendation 另以原始文本数字集合做保守过滤，未知数字替换为【待补充真实指标】。此过滤不证明数字与某项业务的关联，仍需用户核实。历史报告保留原文并显示核实提示，不宣称未读原文件的旧数字一定是编造。
- 题本及算法页复用无知识库空状态，提供上传资料、前往知识库入口；加载失败与真正为空分别处理。
- 全局路由更新页面标题；跳转主内容链接绑定当前 pathname/search，并通过键盘聚焦当前 main，不导航回旧模块。
- 日程示例在点击时生成当前日期后 7 天的日期。
- 本轮未启动额外 8080 后端实例，未停止用户服务，未提交或推送 Git。代码变更需要用户重启后端、重新加载前端；使用 Docker 前端时需重新构建对应镜像。

- 最终验证：完整后端 1140 项，0 失败、0 错误、36 跳过（包含外部服务测试默认跳过）；新增简历数字约束 2 项与会话展示/重复结束 2 项均通过。统计单元测试 6 项全通过，生产构建通过，Chromium 28 项全通过（算法、题本、结束/评分、跨模块标题/键盘跳转、跨月日程示例），git diff --check 通过。
- 浏览器使用真实 Chromium 和生产构建、受控 API fixtures；测试环境阻断不参与本次验证的外部 VAD CDN 脚本以保持可复现。真实判题单独通过本机 HTTP/Docker 联调，不能把上述浏览器结果当作语音/视频完整作答、云端模型辅导、真实文件上传/PDF 导出等未覆盖链路的验收。
- 建议 commit message：`fix: 修复判题故障反馈、面试统计及简历指标真实性约束`。


## 2026-12-12：未作答视频面试删除失败修复

- 用户日志显示会话 10 的 deleteSession 在事务提交阶段发生 ObjectOptimisticLockingFailureException，事务回滚；服务方法内先打印 Deleted 不代表事务已提交。
- 只读查询确认该会话没有视频片段，但有 4 条数字人播放事件。没有对用户会话执行实际删除。
- 新增 VoiceSessionDeletionTest，使用真实 VoiceInterviewService、RecordingStore、AvatarService 及 VideoWorker 的事务/监听链；H2 显式补充真实迁移 V20261214 中的 avatar_playback_events.session_id ON DELETE CASCADE 外键。修复前稳定复现 expected row count 1 but was 0，失败 SQL 为逐条删除 avatar_playback_events。
- 根因：父会话删除触发数据库级联清理播放事件，而 BEFORE_COMMIT 监听使用 Spring Data 派生 deleteBySessionId，生成逐条 EntityDeleteAction；提交时再次删除已被级联移除的事件，触发行数检查并回滚。
- 修复 AvatarPlaybackRepository.deleteBySessionId：使用 @Modifying + 显式 JPQL 批量删除，允许已级联清理的零行结果，避免逐条实体删除与数据库级联冲突。数据库外键与媒体异步清理策略保持不变。
- 修复后原复现测试通过，第一轮 AvatarServiceTest 8 项、VideoStoreTest 10 项及删除复现 1 项全部通过；另补充无播放事件的空视频会话删除与其他会话保留场景，完整回归结果见后续记录。
- 修改只涉及后端；没有启动额外 8080 实例。用户需要重启当前后端再重试删除原记录，无需手工清理数据库。

- 删除修复最终完整后端回归：1142 项，0 失败、0 错误、36 跳过；VoiceSessionDeletionTest 新增两项均通过（有播放事件且真实级联外键、没有播放事件的空视频删除）。git diff --check 通过。修复前的失败证据保存在本机验证目录 voice-deletion-before-fix.xml。本轮未 Commit/Push。


## 2026-12-12：文字面试报告改为在线查看

- 文字面试列表原 PDF 下载图标改为 FileText 在线查看报告入口，复用已有报告路由与详情 API；普通和知识库面试都沿用所属记录列表的返回路径。
- 在线报告展示原有评分、反馈、优点/改进建议、逐题回答与参考解；保留完整问答时间线。PDF 下载移到报告页内，由用户主动点击，打开/刷新报告不会调用导出 API。
- 报告加载增加失败重试与迟到响应保护，PDF 下载有 loading/错误反馈。
- 本轮仅修改前端；生产构建通过，真实 Chromium 浏览器 18 项回归全通过（新增 4 项覆盖在线查看/刷新、不自动导出、主动下载、错误重试、权限拒绝、知识库返回路径；另回归结束流程及问答时间线）。业务 API 为受控 fixtures，不代表本轮重新验证真实 PDF 后端排版。
- 新增 frontend/e2e/text-report.spec.ts；旧文字时间线回归按现有折叠布局先展开完整证据区域后操作。未 Commit/Push。
- 前端开发服务刷新后生效；Docker 前端需重新构建对应镜像。本轮无需重启后端。
