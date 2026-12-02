# llm-eval

面向 `mcp-ipd` 的 LLM 级测试工具：不测 HTTP 细节，直接测 **LLM 拿到 `tools/list` 后能否选对工具、填对参数、完成多轮任务**。

## 设计

```text
LLM (OpenAI 兼容)  <->  agent.py  <->  mcp_client.py  <->  MCP Server
                         |
                      trace.py  -> traces/<case>.jsonl
```

- `mcp_client.py`：JSON-RPC `tools/list` / `tools/call`
- `llm_client.py`：OpenAI 兼容 Chat Completions，负责 tool calling
- `agent.py`：ReAct 循环，记录 LLM/MCP 事件
- `trace.py`：JSONL 录制与回放
- `cases.yaml`：测试用例
- `run.py`：执行 + 断言 + 汇总

## 安装

建议 Python 3.11 / 3.12。

```bash
cd llm-eval
python -m venv .venv
# Windows
.venv\Scripts\activate
# Linux/macOS
source .venv/bin/activate

pip install -r requirements.txt
```

## 配置

复制 `.env.example` 为 `.env`，或直接设置环境变量：

```bash
MCP_URL=http://127.0.0.1:8082/mcp
MCP_TOKEN=<平台 JWT>
LLM_BASE_URL=<OpenAI 兼容地址>
LLM_API_KEY=<key>
LLM_MODEL=<model>
```

> MCP 服务需要在 VM 上运行，宿主机通过 SSH 隧道访问 `127.0.0.1:8082`。

## 运行

```bash
# 跑全部只读用例，录制 trace
python run.py --all

# 只跑某个用例
python run.py --case query-projects

# 跑写操作用例（默认跳过）
python run.py --all --include-write

# 回放已有 trace，不调 LLM / MCP
python run.py --all --replay
```

结果输出：

```text
PASS  query-projects         turns=1 tools=ipd_query
FAIL  query-workitems        turns=2 tools=ipd_describe,ipd_query
      - args_contains: expected {'filters': {'workItemType': 'Bug'}}
...
2 passed / 1 failed
```

## Trace 格式

每个用例一个 `traces/<case>.jsonl`：

```json
{"seq":1,"type":"tools_list","tools":[...]}
{"seq":2,"type":"llm_request","messages":[...],"tools":[...]}
{"seq":3,"type":"llm_response","content":null,"tool_calls":[...],"usage":{...}}
{"seq":4,"type":"mcp_request","tool":"ipd_query","arguments":{...}}
{"seq":5,"type":"mcp_response","tool":"ipd_query","arguments":{...},"result":{...},"is_error":false}
```

回放：

- `ReplayLLM` 按顺序返回录制的 `llm_response`；
- `ReplayMcp` 按 `(tool, arguments)` 返回录制的 `mcp_response`；
- 不访问真实 LLM，也不访问真实 MCP/下游。

> LLM 回放只能验证“当时的决策”能否稳定执行；如果改了 schema/描述，需要重新 live 跑，不能只靠旧 trace。

## 用例写法

```yaml
- id: query-workitems
  prompt: "在 0112 项目下查 Bug 工作项，最多 5 条。"
  max_turns: 4
  expect:
    required_tools: ["ipd_query"]
    args_contains:
      scope: workitem
      filters:
        workItemType: Bug
    args_has_keys: ["projectId"]
    no_error: true
```

断言能力：

- `required_tools`：所有列出的工具都必须出现过；
- `forbidden_tools`：不允许出现；
- `args_contains`：任意一次工具调用的参数递归包含该结构；
- `args_has_keys`：任意一次工具调用参数里必须出现这些 key；
- `max_turns`：LLM 回合上限；
- `final_contains`：最终回答包含关键词；
- `no_error`：所有 MCP 返回 `isError=false`。

## 当前限制

- 写操作用例默认跳过，避免污染测试数据；
- 当前 MCP schema 是 `payload` 包装，用例断言用递归包含，不强制层级；
- 需要真实平台 JWT，过期后重新设置 `MCP_TOKEN`；
- `no_error` 会检查 MCP 层 `isError` + 业务体 `code` + `data.header.status`（`business_error()`），下游业务错误会被判 FAIL。
