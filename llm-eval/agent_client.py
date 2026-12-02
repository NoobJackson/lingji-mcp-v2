"""畿智 Web 智能体会话客户端。

通过 portal-tiangong Agent API 发起真实会话，
收集 SSE 事件流 + messages，输出标准化 JSONL trace。
"""

from __future__ import annotations

import json
import re
import time
from pathlib import Path
from typing import Any

import httpx


class AgentClient:
    """封装畿智 web 智能体的会话 API。"""

    def __init__(
        self,
        base_url: str,
        token: str,
        model: str = "moma-deepseek-v4.1-flash",
        timeout: float = 300.0,
    ) -> None:
        self.base_url = base_url.rstrip("/")
        self.token = token
        self.model = model
        self.timeout = timeout

    def _headers(self) -> dict[str, str]:
        return {"token": self.token, "Content-Type": "application/json"}

    # ── session ──

    def create_session(self, title: str = "eval-test") -> str:
        r = httpx.post(
            f"{self.base_url}/assistant/v2/sessions",
            headers=self._headers(),
            json={"title": title},
            timeout=30,
        )
        r.raise_for_status()
        data = r.json()
        sid = data.get("data", data).get("sessionId", "")
        if not sid:
            raise RuntimeError(f"创建会话失败: {r.text[:300]}")
        return sid

    # ── send message + collect ──

    def send_message(
        self,
        prompt: str,
        session_id: str | None = None,
    ) -> AgentTrace:
        """发送一条消息，收集完整对话跟踪。"""
        if session_id is None:
            session_id = self.create_session(title=f"eval-{prompt[:20]}")

        # 1. SSE 流式调用
        raw_events = self._stream_run(session_id, prompt)

        # 2. 拉 message 列表（工具调用细节）
        messages = self._get_messages(session_id)

        # 3. 事后查 token 用量
        token_usage = self._get_token_usage(session_id)

        # 4. 解析为标准 trace 事件
        events = _parse_messages_to_events(messages, raw_events)

        # 5. 追加 token 用量事件
        if token_usage:
            max_seq = max((e.get("seq", 0) for e in events), default=0)
            events.append({
                "seq": max_seq + 1,
                "type": "token_usage",
                "input_tokens": token_usage.get("input_tokens", 0),
                "output_tokens": token_usage.get("output_tokens", 0),
                "total_tokens": token_usage.get("total_tokens", 0),
                "cache_read": token_usage.get("input_token_details", {}).get("cache_read", 0),
                "reasoning": token_usage.get("output_token_details", {}).get("reasoning", 0),
            })

        # 6. 提取最终回答
        final_answer = ""
        for e in reversed(events):
            if e.get("type") in ("llm_response", "llm_reasoning") and e.get("content"):
                final_answer = e["content"]
                break

        return AgentTrace(
            session_id=session_id,
            events=events,
            final_answer=final_answer,
        )

    # ── internal ──

    def _stream_run(self, session_id: str, message: str) -> list[str]:
        """SSE 流式调用，收集原始 event data 行。"""
        raw_lines: list[str] = []
        url = f"{self.base_url}/assistant/v2/sessions/{session_id}/runs/stream"
        headers = {**self._headers(), "Accept": "text/event-stream"}
        body = {"message": message, "model": self.model, "mode": "default"}

        with httpx.stream("POST", url, headers=headers, json=body, timeout=self.timeout) as resp:
            resp.raise_for_status()
            for line in resp.iter_lines():
                raw_lines.append(line)

        return raw_lines

    def _get_messages(self, session_id: str) -> list[dict[str, Any]]:
        """拉取会话消息列表。"""
        r = httpx.get(
            f"{self.base_url}/assistant/v2/sessions/{session_id}/messages",
            headers=self._headers(),
            timeout=30,
        )
        r.raise_for_status()
        data = r.json()
        return data.get("data", data).get("messages", data.get("data", []))

    def _get_token_usage(self, session_id: str) -> dict[str, Any]:
        """从事后 state API 提取 token 用量汇总。"""
        try:
            r = httpx.get(
                f"{self.base_url}/threads/{session_id}/state",
                headers=self._headers(),
                timeout=30,
            )
            r.raise_for_status()
            state = r.json()
            # 递归查找所有 usage_metadata，去重后汇总
            total = {"input_tokens": 0, "output_tokens": 0, "total_tokens": 0,
                     "input_token_details": {"cache_read": 0}, "output_token_details": {"reasoning": 0}}
            seen = set()

            def walk(obj, path=""):
                if isinstance(obj, dict):
                    if "id" in obj and "usage_metadata" in obj:
                        msg_id = obj["id"]
                        if msg_id not in seen:
                            seen.add(msg_id)
                            um = obj["usage_metadata"]
                            total["input_tokens"] += um.get("input_tokens", 0)
                            total["output_tokens"] += um.get("output_tokens", 0)
                            total["total_tokens"] += um.get("total_tokens", 0)
                            d1 = um.get("input_token_details", {})
                            total["input_token_details"]["cache_read"] += d1.get("cache_read", 0)
                            d2 = um.get("output_token_details", {})
                            total["output_token_details"]["reasoning"] += d2.get("reasoning", 0)
                    for v in obj.values():
                        walk(v, path)
                elif isinstance(obj, list):
                    for item in obj:
                        walk(item, path)

            walk(state, "")
            return total if seen else {}
        except Exception:
            return {}


# ── trace model ──

class AgentTrace:
    def __init__(self, session_id: str, events: list[dict[str, Any]], final_answer: str = ""):
        self.session_id = session_id
        self.events = events
        self.final_answer = final_answer

    def write_jsonl(self, path: Path) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("w", encoding="utf-8") as f:
            for i, ev in enumerate(self.events):
                ev["seq"] = i + 1
                f.write(json.dumps(ev, ensure_ascii=False, default=str) + "\n")


# ── message parsing → trace events ──

def _parse_messages_to_events(
    messages: list[dict[str, Any]],
    raw_events: list[str] | None = None,
) -> list[dict[str, Any]]:
    """将 agent API 返回的 messages 列表转为标准化 trace 事件。

    messages 格式:
      - role=assistant, rawToolCalls=[...] → 工具调用
      - role=tool, rawName=xxx → 工具返回
      - role=assistant, rawToolCalls=null, content 非空 → 最终回答
      - role=user → 用户消息
    """
    events: list[dict[str, Any]] = []
    seq = 0

    for msg in messages:
        role = msg.get("role", "")
        content = msg.get("content", "") or ""

        if role == "user":
            events.append({"seq": 0, "type": "user_prompt", "content": content})

        elif role == "assistant":
            raw_tool_calls = msg.get("rawToolCalls")
            if raw_tool_calls and isinstance(raw_tool_calls, list) and len(raw_tool_calls) > 0:
                # ── 工具调用 ──
                # Analysis content from rawContent (deerflow gives reasoning there)
                raw_content = msg.get("rawContent", "")
                reasoning = content or ""
                if not reasoning and len(raw_content) < 500:
                    reasoning = raw_content

                for tc in raw_tool_calls:
                    if not isinstance(tc, dict):
                        continue
                    name = tc.get("name", "")
                    args = tc.get("args", tc.get("arguments", {}))
                    if isinstance(args, str):
                        try:
                            args = json.loads(args)
                        except json.JSONDecodeError:
                            args = {"_raw": args}
                    seq += 1
                    events.append({
                        "seq": seq,
                        "type": "mcp_request",
                        "tool": name,
                        "arguments": args,
                        "agent_phase": _infer_phase(name),
                    })

                if reasoning.strip():
                    seq += 1
                    events.append({
                        "seq": seq,
                        "type": "llm_reasoning",
                        "content": reasoning.strip(),
                    })

            elif content and content.strip():
                # ── 最终回答 ──
                seq += 1
                events.append({
                    "seq": seq,
                    "type": "llm_response",
                    "content": content.strip(),
                    "tool_calls": [],
                })

        elif role == "tool":
            # ── 工具返回 ──
            seq += 1
            tool_name = msg.get("rawName", "")
            try:
                parsed = json.loads(content) if content else {}
            except json.JSONDecodeError:
                parsed = {"text": content}
            is_error = _is_error_content(parsed)
            # 判断是否是 skill 加载等 agent 内部操作
            tool_type = "agent_internal" if tool_name in ("read_file",) else "mcp_tool"
            events.append({
                "seq": seq,
                "type": "mcp_response",
                "tool": tool_name,
                "result": parsed,
                "is_error": is_error,
                "tool_type": tool_type,
            })

    # ── 后处理：如果最后一条 assistant 消息没有 rawToolCalls，
    #     把 content 当作最终回答（可能之前被标记为 reasoning）──
    _finalize_last_assistant(events, messages)

    # Capture SSE raw events summary
    if raw_events:
        seq += 1
        # Extract meaningful SSE events
        sse_summary = _summarize_sse(raw_events)
        events.append({
            "seq": seq,
            "type": "agent_sse_summary",
            "total_lines": len(raw_events),
            "summary": sse_summary,
        })

    return events


def _infer_phase(tool_name: str) -> str:
    """推断工具调用属于哪个阶段。"""
    if tool_name in ("read_file", "search_tools"):
        return "planning"
    if tool_name.startswith("lingji-") or tool_name.startswith("mcp__"):
        return "execution"
    if tool_name in ("present_next_actions",):
        return "response"
    return "unknown"


def _finalize_last_assistant(events: list[dict[str, Any]], messages: list[dict[str, Any]]) -> None:
    """如果最后一条 assistant 有 content 但没有被标记为 llm_response，补一个。"""
    # 从后往前找最后一条 assistant 消息
    last_content = None
    for msg in reversed(messages):
        if msg.get("role") == "assistant":
            c = (msg.get("content") or "").strip()
            tc = msg.get("rawToolCalls")
            if c and (not tc or len(tc) == 0):
                last_content = c
                break

    if not last_content:
        return

    # 检查 events 里是否已经有这条 llm_response
    for ev in events:
        if ev.get("type") == "llm_response" and ev.get("content", "").strip() == last_content:
            return

    # 检查 reasoning 是否就是最终回答并转换
    for ev in events:
        if ev.get("type") == "llm_reasoning" and ev.get("content", "").strip() == last_content:
            ev["type"] = "llm_response"
            ev["tool_calls"] = []
            return

    # 都不存在，追加
    events.append({
        "seq": events[-1]["seq"] + 1 if events else 1,
        "type": "llm_response",
        "content": last_content,
        "tool_calls": [],
    })


def _summarize_sse(raw_lines: list[str]) -> dict[str, Any]:
    """从 SSE 原始事件中提取关键信息。"""
    summary = {"events": 0, "tool_calls": 0, "tool_results": 0, "errors": []}
    current_event_type = ""
    for line in raw_lines:
        line = line.strip()
        if line.startswith("event: "):
            current_event_type = line[7:].strip()
            summary["events"] += 1
        elif line.startswith("data: ") and current_event_type == "messages":
            data_str = line[6:]
            try:
                data = json.loads(data_str)
                if isinstance(data, list):
                    for item in data:
                        if isinstance(item, dict):
                            tc = item.get("tool_calls", [])
                            if tc:
                                summary["tool_calls"] += len(tc)
                            if item.get("role") == "tool":
                                summary["tool_results"] += 1
            except json.JSONDecodeError:
                pass
        elif line.startswith("data: ") and current_event_type == "metadata":
            # run metadata - skip
            pass
    return summary


def _extract_tool_calls(msg: dict[str, Any]) -> list[dict[str, Any]]:
    """从消息中提取工具调用列表。"""
    raw_tool_calls = msg.get("rawToolCalls", msg.get("tool_calls", []))
    if isinstance(raw_tool_calls, str):
        try:
            raw_tool_calls = json.loads(raw_tool_calls)
        except json.JSONDecodeError:
            return []
    if not isinstance(raw_tool_calls, list):
        return []

    result = []
    for tc in raw_tool_calls:
        if isinstance(tc, dict):
            name = tc.get("name", tc.get("function", {}).get("name", ""))
            args = tc.get("arguments", tc.get("function", {}).get("arguments", {}))
            if isinstance(args, str):
                try:
                    args = json.loads(args)
                except json.JSONDecodeError:
                    args = {"_raw": args}
            result.append({"name": name, "arguments": args})
    return result


def _is_error_content(parsed: Any) -> bool:
    """判断工具返回是否为错误。"""
    if isinstance(parsed, dict):
        if parsed.get("isError", False):
            return True
        if parsed.get("error"):
            return True
        # 检查嵌套的错误码
        header = parsed.get("header", {})
        if isinstance(header, dict):
            status = str(header.get("status", "200"))
            if status != "200":
                return True
        # 检查 data.header
        data = parsed.get("data", {})
        if isinstance(data, dict):
            inner_header = data.get("header", {})
            if isinstance(inner_header, dict):
                inner_status = str(inner_header.get("status", "200"))
                if inner_status != "200":
                    return True
    return False