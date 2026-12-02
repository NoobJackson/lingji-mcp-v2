# AGENTS.md — 开发环境与构建指南

面向 AI agent 的开发指引。本工程开发环境特殊：**代码在宿主机改，编译/测试/运行全部在 VM 里执行**，两者通过 VMware 共享目录看到同一份文件，无需同步。

## 环境

| 项 | 宿主机 | VM |
|---|---|---|
| 角色 | 写代码、改文件 | 编译、测试、运行服务 |
| 权限 | 无管理员 | 管理员 |
| Java/Maven | ❌ 没有，不要在宿主机跑 mvn | ✅ JDK 17 + Maven 3.9，位于 `C:\tools` |
| Python | ❌ | ✅ 3.12 嵌入版 `C:\tools\python312\python3\python.exe`（llm-eval 依赖 httpx/pyyaml 已装好） |
| 网络 | 可访问公网，**不可访问内网/门户** | 公网时断时续；**内网/门户/测试 DB（10.19.154.203）需开 SDP** |

- VM：`jack@192.168.115.128`（Windows 10），SSH 私钥 `C:\Users\CMIC\.ssh\opencode_vm`
- 共享映射：宿主机 `C:\Users\CMIC\workspace\vm` ≡ VM `\\vmware-host\Shared Folders\repo`（VM 内也映射为 `Y:` 盘）
- 本工程路径：
  - 宿主机：`C:\Users\CMIC\workspace\vm\aicoding\lingji-mcp-v2`
  - VM：`\\vmware-host\Shared Folders\repo\aicoding\lingji-mcp-v2`（= `Y:\repo\aicoding\lingji-mcp-v2`）

## 构建命令（宿主机 PowerShell 执行）

```powershell
$k="$env:USERPROFILE\.ssh\opencode_vm"
$remote='pushd "\\vmware-host\Shared Folders\repo\aicoding\lingji-mcp-v2" && set JAVA_HOME=C:\tools\jdk-17&& C:\tools\maven\bin\mvn.cmd -B -Dmaven.repo.local=C:\tools\m2 < Goals> > C:\tools\build.log 2>&1 & popd & findstr BUILD C:\tools\build.log'
ssh -i $k jack@192.168.115.128 $remote
```

常用 Goals：
- 编译：`compile -pl mcp-common,mcp-ipd -am`
- 测试：`test -pl mcp-common,mcp-ipd -am`
- 安装：`install -DskipTests -pl mcp-common,mcp-ipd -am`

要点：
- **必须用 `pushd`**：cmd 不能把 UNC 当工作目录。
- **必须 `set JAVA_HOME=C:\tools\jdk-17&&`**（`&&` 前不要有空格，否则 JAVA_HOME 带尾空格）。
- **必须 `-Dmaven.repo.local=C:\tools\m2`**：依赖仓库放 VM 本地盘，不放共享目录（共享盘 IO 慢且会污染宿主机）。
- 日志重定向到 VM 本地盘（`C:\tools\build.log` / `test.log` / `app.log`），再 `findstr` 过滤查看。

## 运行服务与验证

```powershell
# 1. 先 install（见上），否则 spring-boot:run -pl mcp-ipd 解析不到 mcp-common
# 2. 后台启动（local profile + DB 上下文补全，凭据用环境变量注入，不落盘）
ssh -i $k jack@192.168.115.128 'pushd "\\vmware-host\Shared Folders\repo\aicoding\lingji-mcp-v2" && set JAVA_HOME=C:\tools\jdk-17&& set "MCP_CONTEXT_DB_URL=jdbc:mysql://10.19.154.203:11016/tiangong_db?useSSL=false" && set MCP_CONTEXT_DB_USERNAME=<user>&& set MCP_CONTEXT_DB_PASSWORD=<pwd>&& C:\tools\maven\bin\mvn.cmd -B -Dmaven.repo.local=C:\tools\m2 spring-boot:run -pl mcp-ipd -Dspring-boot.run.profiles=local > C:\tools\app.log 2>&1'
# 3. 验证 /mcp（在 VM 内 curl）
```

**DB 上下文补全**（`IpdContextEnricher`）：连测试库 `tiangong_db` 查 `t_user`/`t_tenant`/`eff_tenant_info`，自动补全 `appStageTenantId`/`codeartsUserId`/`iamTokenUser`——这些值手工猜是错的（试过 `72c7062c...` 报 3001004），必须走 DB。启动成功标志：日志出现 `[MCP-CTX] 用户上下文补全已启用`；未配置 `MCP_CONTEXT_DB_URL` 时自动关闭，不影响单测。

**项目列表走 codearts `query-with-plans`**（`IpdQueryService`），不走 codebuild `getProjectList`——后者需要额外 IAM 凭证（华为云 APIGW 的 `x-auth-token`/`X-Subject-Token`），本地经门户代理的链路拿不到，会报 `APIGW.0301`。旧工程能直连是因为部署在集群内。

`tools/list` 请求要求：
- Header 必须带 `Authorization: Bearer <token>`（否则 401）
- `Accept: application/json, text/event-stream`（只带 application/json 会 400）
- 返回 6 个工具：`ipd_query / ipd_create / ipd_update / ipd_manageMembers / ipd_delete / ipd_describe`

下游内网接口（`portal-tiangong.tools.cmic.online` 等）**只有 VM 开 SDP 才可达**；SDP 关闭时工具调用返回 502 属预期，不影响服务启动和 tools/list。

## llm-eval 评测

```powershell
# 单用例（直连 LLM → 新 MCP）
ssh -i $k jack@192.168.115.128 'pushd "\\vmware-host\Shared Folders\repo\aicoding\lingji-mcp-v2\llm-eval" && C:\tools\python312\python3\python.exe -X utf8 run.py --cases cases_quick.yaml --case project_list > C:\tools\eval.log 2>&1 & popd & type C:\tools\eval.log'
# 对比模式：旧链路=畿智 Web 智能体真实会话（portal /api/agent），新链路=llm-eval，LLM 客观评判
# 加 --compare 即可；报告输出到 runs/<时间戳>_compare/compare.html
```

- token 在 `llm-eval\.env` 的 `MCP_TOKEN`（同时用于 LLM 网关与畿智智能体），**平台 JWT 有效期约 6 小时**，过期报「网关鉴权失败: token无效」，从门户重新取后更新 `.env`（该文件已 gitignore，不入库）
- ⚠️ **已知断言盲区**：`no_error` 只检查 MCP 层 `isError`，下游业务错误（401 等）会被包成 `code=0` 的成功响应藏在 `data.header.status` 里，eval 仍显示 PASS——判断成功要看 `header.status=200`，不能只看 eval 结果
- 旧智能体与新服务查项目数可能不同（171 vs 248），因调用接口不同（旧 getProjectList vs 新 query-with-plans），统计口径未对齐

## profile 说明

- `application.yml`（默认）= 集群内地址，对应 test/prod 部署
- `application-local.yml` = 本地 SDP 开发，**可长期保留**（不含密钥）；上线前要清理的是 NGINX 侧 `/mcp-ipd-test/` 临时路由段（运维配置，绕过门户正常鉴权，属安全边界），不是这个文件
- 后续 test/prod 集群地址需要区分时，再拆 `application-test.yml` / `application-prod.yml`

## SSH 转义陷阱（重要）

宿主机 → VM 的 SSH 命令经过两层 shell（本地 PowerShell → 远程 cmd），引号/管道极易损坏：

- ❌ `findstr /C:"Tests run"`、嵌套双引号、管道 `|` 复合命令经常报「参数格式不正确」
- ✅ 复杂验证脚本写成 `.py` 文件放工程里，VM 上 `pushd` 后直接 `python -X utf8 xxx.py` 执行（用完删）
- ✅ 或者把远程命令拆成多次简单 ssh 调用（先重定向到日志文件，再单独 findstr）
- ❌ VM 里 `net use` 看到的映射盘（如 `Z:`）在 SSH 会话中**不可用**（按用户会话映射），必须 `pushd` UNC 路径

## 测试环境注意事项

- `llm-eval/` 的 token 从 `.env` 读取（`MCP_TOKEN`/`LLM_TOKEN`），**任何 token/密钥不得硬编码进源码或提交入库**；DB 凭据同样只在 VM 启动进程时用环境变量注入
- NGINX `/mcp-ipd-test/` 是临时测试路由（运维配置），上线前删除该段并 reload
- VM 公网访问时断时续，Maven 下载依赖失败先重测连通性再重试

## 其他约定

- Java 17 / Spring Boot 3.5 / Spring AI MCP 1.1.3，模块：`mcp-common`（共享库）+ `mcp-ipd`（8082 端口）
- 只改任务相关内容，沿用现有分层与命名；不主动提交代码，不顺带重构
- 业务细节见 `README.md`、`docs/`、`llm-eval/README.md`
