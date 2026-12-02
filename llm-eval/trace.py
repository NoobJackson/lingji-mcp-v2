"""JSONL trace recorder and replay adapters."""

from __future__ import annotations

import json
from collections import defaultdict
from pathlib import Path
from typing import Any

from llm_client import LLMResponse, ToolCall


def _canonical(value: Any) -> str:
    return json.dumps(value, ensure_ascii=False, sort_keys=True, default=str)


class TraceRecorder:
    def __init__(self, path: Path) -> None:
        self.path = path
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self._file = self.path.open("w", encoding="utf-8")
        self._seq = 0

    def record(self, event_type: str, **data: Any) -> None:
        self._seq += 1
        event = {"seq": self._seq, "type": event_type, **data}
        self._file.write(json.dumps(event, ensure_ascii=False, default=str) + "\n")
        self._file.flush()

    def close(self) -> None:
        self._file.close()

    def __enter__(self) -> "TraceRecorder":
        return self

    def __exit__(self, exc_type, exc, tb) -> None:
        self.close()


class TracePlayer:
    def __init__(self, path: Path) -> None:
        self.path = path
        self.events = [
            json.loads(line)
            for line in path.read_text(encoding="utf-8").splitlines()
            if line.strip()
        ]

    def tools(self) -> list[dict[str, Any]]:
        for event in self.events:
            if event.get("type") == "tools_list":
                return event.get("tools", [])
        raise RuntimeError(f"trace {self.path} 缺少 tools_list 事件")

    def llm_responses(self) -> list[LLMResponse]:
        responses: list[LLMResponse] = []
        for event in self.events:
            if event.get("type") != "llm_response":
                continue
            tool_calls = [
                ToolCall(
                    id=call["id"],
                    name=call["name"],
                    arguments=call.get("arguments") or {},
                )
                for call in event.get("tool_calls", [])
            ]
            responses.append(
                LLMResponse(
                    content=event.get("content"),
                    tool_calls=tool_calls,
                    usage=event.get("usage"),
                )
            )
        return responses

    def mcp_responses(self) -> dict[tuple[str, str], list[dict[str, Any]]]:
        result: dict[tuple[str, str], list[dict[str, Any]]] = defaultdict(list)
        for event in self.events:
            if event.get("type") != "mcp_response":
                continue
            key = (event["tool"], _canonical(event.get("arguments") or {}))
            result[key].append(event.get("result") or {})
        return result


class ReplayLLM:
    def __init__(self, responses: list[LLMResponse]) -> None:
        self.responses = responses
        self.index = 0

    def complete(self, messages: list[dict[str, Any]], tools: list[dict[str, Any]]) -> LLMResponse:
        if self.index >= len(self.responses):
            raise RuntimeError("ReplayLLM: 录制中的 LLM 响应已耗尽")
        response = self.responses[self.index]
        self.index += 1
        return response


class ReplayMcp:
    def __init__(self, tools: list[dict[str, Any]], responses: dict[tuple[str, str], list[dict[str, Any]]]) -> None:
        self._tools = tools
        self._responses = responses

    def list_tools(self) -> list[dict[str, Any]]:
        return self._tools

    def call_tool(self, name: str, arguments: dict[str, Any]) -> dict[str, Any]:
        key = (name, _canonical(arguments))
        queue = self._responses.get(key)
        if not queue:
            raise RuntimeError(
                "ReplayMcp: 没有匹配的录制响应: "
                + json.dumps({"tool": name, "arguments": arguments}, ensure_ascii=False)
            )
        return queue.pop(0)
