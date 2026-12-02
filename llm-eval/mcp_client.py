"""MCP JSON-RPC client (stateless streamable HTTP)."""

from __future__ import annotations

import json
from typing import Any

import httpx


class McpError(RuntimeError):
    pass


class McpClient:
    def __init__(self, url: str, token: str, timeout: float = 60.0) -> None:
        self.url = url
        self.token = token
        self.timeout = timeout
        self._request_id = 0

    def _headers(self) -> dict[str, str]:
        return {
            "Authorization": f"Bearer {self.token}",
            "Accept": "application/json, text/event-stream",
            "Content-Type": "application/json",
        }

    def _rpc(self, method: str, params: dict[str, Any]) -> dict[str, Any]:
        self._request_id += 1
        payload = {
            "jsonrpc": "2.0",
            "id": self._request_id,
            "method": method,
            "params": params,
        }
        with httpx.Client(timeout=self.timeout) as client:
            response = client.post(self.url, headers=self._headers(), json=payload)

        if response.status_code != 200:
            raise McpError(f"MCP HTTP {response.status_code}: {response.text[:500]}")

        content_type = response.headers.get("content-type", "")
        if "text/event-stream" in content_type:
            data = self._parse_sse(response.text)
        else:
            data = response.json()

        if "error" in data:
            raise McpError(f"MCP JSON-RPC error: {data['error']}")
        return data["result"]

    @staticmethod
    def _parse_sse(text: str) -> dict[str, Any]:
        # 取最后一个 data: 行，兼容服务端 SSE 包装
        data_lines = [
            line[5:].strip()
            for line in text.splitlines()
            if line.startswith("data:")
        ]
        if not data_lines:
            raise McpError(f"SSE response without data: {text[:300]}")
        return json.loads(data_lines[-1])

    def list_tools(self) -> list[dict[str, Any]]:
        return self._rpc("tools/list", {})["tools"]

    def call_tool(self, name: str, arguments: dict[str, Any]) -> dict[str, Any]:
        return self._rpc("tools/call", {"name": name, "arguments": arguments})
