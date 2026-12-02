"""LLM gateway client（灵畿模型网关，OpenAI Chat Completions 兼容）."""

from __future__ import annotations

import json
import uuid
from dataclasses import dataclass, field
from typing import Any

import httpx


@dataclass
class ToolCall:
    id: str
    name: str
    arguments: dict[str, Any]


@dataclass
class LLMResponse:
    content: str | None
    tool_calls: list[ToolCall] = field(default_factory=list)
    usage: dict[str, Any] | None = None

    def to_assistant_message(self) -> dict[str, Any]:
        message: dict[str, Any] = {"role": "assistant", "content": self.content}
        if self.tool_calls:
            message["tool_calls"] = [
                {
                    "id": call.id,
                    "type": "function",
                    "function": {
                        "name": call.name,
                        "arguments": json.dumps(call.arguments, ensure_ascii=False),
                    },
                }
                for call in self.tool_calls
            ]
        return message


class LLMGatewayError(RuntimeError):
    pass


class LLMClient:
    """灵畿模型网关客户端。

    网关鉴权用 ``token`` / ``channel-code`` / ``client-source`` 自定义头，
    不需要 OpenAI API Key。
    """

    def __init__(
        self,
        base_url: str,
        token: str,
        channel_code: str,
        client_source: str,
        model: str,
        temperature: float = 0.0,
        reasoning_effort: str = "",
    ) -> None:
        self.base_url = base_url.rstrip("/")
        self.token = token
        self.channel_code = channel_code
        self.client_source = client_source
        self.model = model
        self.temperature = temperature
        self.reasoning_effort = reasoning_effort
        self._request_id = 0

    def _headers(self) -> dict[str, str]:
        return {
            "token": self.token,
            "channel-code": self.channel_code,
            "client-source": self.client_source,
            "Content-Type": "application/json",
        }

    def _check_platform_error(self, data: dict[str, Any]) -> None:
        header = data.get("header")
        if isinstance(header, dict):
            status = header.get("status", "")
            if status and status != "200":
                raise LLMGatewayError(
                    f"网关鉴权失败: {header.get('errMsg', status)}"
                )

    def complete(
        self,
        messages: list[dict[str, Any]],
        tools: list[dict[str, Any]],
    ) -> LLMResponse:
        self._request_id += 1
        body: dict[str, Any] = {
            "model": self.model,
            "messages": messages,
            "temperature": self.temperature,
            "stream": False,
        }
        if tools:
            body["tools"] = tools
        if self.reasoning_effort:
            body["reasoning_effort"] = self.reasoning_effort

        with httpx.Client(timeout=120.0) as client:
            response = client.post(
                f"{self.base_url}/chat/completions",
                headers=self._headers(),
                json=body,
            )

        data = response.json() if response.text else {}

        if response.status_code != 200:
            self._check_platform_error(data)
            raise LLMGatewayError(
                f"LLM 网关 HTTP {response.status_code}: "
                + response.text[:500]
            )

        self._check_platform_error(data)

        choice = (data.get("choices") or [{}])[0]
        message = choice.get("message") or {}
        content = message.get("content")

        tool_calls: list[ToolCall] = []
        for call in message.get("tool_calls") or []:
            fn = call.get("function") or {}
            raw_args = fn.get("arguments") or "{}"
            try:
                arguments = json.loads(raw_args) if isinstance(raw_args, str) else raw_args
            except json.JSONDecodeError:
                arguments = {"_raw": str(raw_args)}
            tool_calls.append(
                ToolCall(
                    id=call.get("id", str(uuid.uuid4())),
                    name=fn.get("name", ""),
                    arguments=arguments,
                )
            )

        usage = data.get("usage")
        return LLMResponse(content=content, tool_calls=tool_calls, usage=usage)