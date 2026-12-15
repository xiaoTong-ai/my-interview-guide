# 算法练习与 Hot100

本地判题使用 Java 25 和独立 Python 服务，由 Docker 执行用户代码。后端本身不执行用户代码。

## 启动

先启动 Docker Desktop，在仓库根目录运行：

```powershell
./scripts/judge/manage.ps1 -Action setup
./scripts/judge/manage.ps1 -Action start
./scripts/judge/manage.ps1 -Action status
./gradlew :app:bootRun
```

`setup` 拉取固定摘要的镜像，并将随机令牌写入被 Git 忽略的本地文件与 `.env`。后端需重启才能加载配置。更换令牌后判题服务也需 stop/start。

前端通过 `pnpm run dev` 启动。页面每 30 秒检测判题状态，也可以手动重新检测；检测包含令牌认证、Docker 和镜像可用性。未就绪时仍可浏览题目及保存草稿。

## 题库与输入约定

- 保留三道原创标准输入输出题，主类为 `Main`。
- Hot100 清单来自力扣官方学习计划，快照日期为 2026-12-14。元数据存于 `app/src/main/resources/algorithms/hot100-manifest.json`。
- `hot100-v1.json` 为本项目编写的题意说明、模板、参考解、调用驱动和测试集；文件后缀表示数据格式版本，`AlgorithmCatalog.DATA_VERSION` 表示内容发布版本。
- 后端启动时批量同步新增题目及较旧版本的公共目录题；相同内容版本不重复写入。个人题、草稿、收藏、掌握状态、提交历史不被覆盖。内容升级会提高题目版本，旧提交保留其提交时的版本。
- 100 道题共配置 301 个本地用例，包含公开样例和隐藏用例。它们是本地教学测试集，并非力扣官方完整判题数据；题目来源链接可查阅原始完整约束。
- Hot100 采用 `Solution` 方法或设计类模式。平台提供 `ListNode`、`TreeNode`、`Node`，不要重复定义这些节点类。参数以 JSON 数组传入，顺序见模板签名。
- 数组、矩阵直接用 JSON 数组；链表使用数值数组；二叉树使用层序数组，`null` 表示缺失子节点。
- 环形链表输入 `[节点数组,pos]`；相交链表输入 `[独有前缀A,独有前缀B,共享后缀]`；随机链表输入 `[[[值,random下标或null],...]]`。入口/交点输出为原始链表下标。
- 最近公共祖先输入 `[层序树,p值,q值]`，返回祖先值。节点值唯一。
- 设计题输入 `[操作名数组,参数数组]`，首项为构造器，构造和 void 操作输出 `null`。
- 原地修改题输出修改后的首个参数；展开二叉树仍输出树的层序表示。平台提供的样例展示每题具体协议。

无序结果按题意比较，保留重复次数；排列与回文分割的内部顺序仍然有意义。最长回文、最短覆盖子串和平衡搜索树接受合法替代答案。随机链表复制检查节点独立性。

## 执行与隔离

每次提交只编译一次，保留有限大小的编译产物。每个用例使用全新的非特权、断网、只读根文件系统的容器，产物通过管道载入，不挂载平台目录、Docker socket 或凭据。编译容器不会执行用户代码；执行容器在用例结束后销毁。

限制包括：1 CPU、384 MiB 容器内存、192 MiB Java 堆、64 个进程、64 MiB 临时目录、3 秒运行超时和 32 KiB 输出上限。后台任务刷新执行租约，取消或清空后迟到结果不会覆盖终态。系统错误不计为答案错误。

## 验证与更新

```powershell
./gradlew :app:test --no-daemon
cd frontend
pnpm run build
pnpm exec playwright test e2e/algorithm.spec.ts
```

真实 Docker 验证在仓库根目录运行：

```powershell
$env:RUN_JUDGE_INTEGRATION='1'
python -m unittest discover -s scripts/judge -p test_sandbox.py -v
python scripts/judge/verify_hot100.py
python scripts/judge/smoke_api.py
```

最后一项要求后端、Redis、PostgreSQL 和判题服务已启动；使用临时账号调用真实接口并清理自己的测试数据。报告保存在本地忽略目录 `data/algorithm-judge/`。资源受限时分批执行验证，避免同时运行完整后端测试、浏览器和大量容器。

`fetch_hot100.py` 只刷新官方题号等元数据；`build_hot100.py` 从三个本地 Python 源文件重新生成数据。新增或改题需要同步参考实现、驱动、校验规则和独立预期用例，运行全部真实验证后提升内容版本。普通运行不需要访问力扣网络。
