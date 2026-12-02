"""Minimal ReAct tool-calling loop for MCP servers，支持大量工具路由。

对大量工具（>100），发送时只带 name + description（schema 置空），
等 LLM 选定后按需调用，避免 token 爆炸。
"""

from __future__ import annotations

import json
import os
from dataclasses import dataclass, field
from typing import Any

from trace import TraceRecorder

DEFAULT_SYSTEM_PROMPT = """你只能通过 MCP 工具完成任务。
缺少必要信息时先查询；查不到再向用户确认。
不要猜项目 ID、用户 ID、状态或成员。"""


@dataclass
class AgentResult:
    answer: str | None
    turns: int
    tool_calls: list[dict[str, Any]] = field(default_factory=list)
    messages: list[dict[str, Any]] = field(default_factory=list)
    error: str | None = None


def _openai_tools(mcp_tools: list[dict[str, Any]], slim: bool = False) -> list[dict[str, Any]]:
    """转换 MCP 工具为 OpenAI function calling 格式。

    slim=True 时 parameters 为空 schema（仅用于工具发现，节省 token）。
    """
    result = []
    for tool in mcp_tools:
        desc = tool.get("description", "")
        if slim and len(desc) > 80:
            desc = desc[:77] + "..."
        schema = {"type": "object", "properties": {}} if slim else tool.get("inputSchema", {"type": "object", "properties": {}})
        result.append({
            "type": "function",
            "function": {"name": tool["name"], "description": desc, "parameters": schema},
        })
    return result


def run_agent(
    llm: Any,
    mcp: Any,
    prompt: str,
    recorder: TraceRecorder | None = None,
    max_turns: int = 6,
    system_prompt: str = DEFAULT_SYSTEM_PROMPT,
) -> AgentResult:
    mcp_tools = mcp.list_tools()

    # 超过 100 个工具时发瘦版本（name + short desc，空 schema）
    use_slim = len(mcp_tools) > 100
    tools = _openai_tools(mcp_tools, slim=use_slim)

    if recorder:
        recorder.record("tools_list", tools=mcp_tools, sent=len(tools), slim=use_slim)

    messages: list[dict[str, Any]] = [
        {"role": "system", "content": system_prompt},
        {"role": "user", "content": prompt},
    ]
    calls: list[dict[str, Any]] = []

    for turn in range(1, max_turns + 1):
        if recorder:
            recorder.record("llm_request", messages=messages, tools=tools)

        response = llm.complete(messages, tools)

        if recorder:
            recorder.record(
                "llm_response",
                content=response.content,
                tool_calls=[
                    {"id": c.id, "name": c.name, "arguments": c.arguments}
                    for c in response.tool_calls
                ],
                usage=response.usage,
            )

        messages.append(response.to_assistant_message())

        if not response.tool_calls:
            return AgentResult(
                answer=response.content,
                turns=turn,
                tool_calls=calls,
                messages=messages,
            )

        for call in response.tool_calls:
            if recorder:
                recorder.record("mcp_request", tool=call.name, arguments=call.arguments)
            try:
                result = mcp.call_tool(call.name, call.arguments)
                is_error = bool(result.get("isError"))
            except Exception as exc:  # noqa: BLE001
                result = {"error": str(exc)}
                is_error = True

            if recorder:
                recorder.record(
                    "mcp_response",
                    tool=call.name,
                    arguments=call.arguments,
                    result=result,
                    is_error=is_error,
                )

            calls.append({
                "tool": call.name, "arguments": call.arguments,
                "result": result, "is_error": is_error,
            })
            messages.append({
                "role": "tool",
                "tool_call_id": call.id,
                "content": json.dumps(result, ensure_ascii=False),
            })

    return AgentResult(
        answer=None, turns=max_turns, tool_calls=calls, messages=messages,
        error=f"超过最大回合数 {max_turns}",
    )