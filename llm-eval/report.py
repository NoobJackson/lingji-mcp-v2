"""聊天式 HTML 报告生成。读 trace.jsonl，渲染为类聊天界面的对话回放 + 链路分析。"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


# ═══════════════════════════════════════════════
# 数据模型
# ═══════════════════════════════════════════════

@dataclass
class TraceEvent:
    seq: int
    event_type: str
    data: dict[str, Any]

    @classmethod
    def from_json(cls, obj: dict[str, Any], seq: int) -> "TraceEvent":
        return cls(seq=seq, event_type=obj.get("type", ""), data=obj)


@dataclass
class ChainStep:
    turn: int
    tool: str
    purpose: str
    arguments: dict[str, Any]
    success: bool
    result_excerpt: str
    is_detour: bool = False
    detour_reason: str = ""

@dataclass
class LinkAnalysis:
    steps: list[ChainStep]
    detour_count: int
    optimal_turns: int
    actual_turns: int
    efficiency_note: str
    root_cause: str


# ═══════════════════════════════════════════════
# CSS
# ═══════════════════════════════════════════════

CSS = r"""
*{margin:0;padding:0;box-sizing:border-box}
body{font:14px/1.6 -apple-system,system-ui,sans-serif;background:#f0f2f5;color:#1a1a2e;max-width:900px;margin:0 auto;padding:20px}
h1{font-size:22px;margin-bottom:4px;color:#1a1a2e}
h2{font-size:16px;margin:28px 0 14px;padding-bottom:8px;border-bottom:2px solid #e0e0e0;color:#333}
.subtitle{color:#888;font-size:13px;margin-bottom:20px}

/* 统计卡片 */
.stats{display:grid;grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:10px;margin-bottom:20px}
.stat{background:#fff;border-radius:10px;padding:14px;text-align:center;box-shadow:0 1px 3px rgba(0,0,0,.06)}
.stat-v{font-size:26px;font-weight:700;color:#1a1a2e}
.stat-l{font-size:12px;color:#999;margin-top:2px}
.stat-pass .stat-v{color:#16a34a}
.stat-fail .stat-v{color:#dc2626}

/* 聊天对话 */
.chat{margin:20px 0}
.msg{display:flex;gap:10px;margin-bottom:16px;animation:fadeIn .2s}
.msg-avatar{width:36px;height:36px;border-radius:50%;display:flex;align-items:center;justify-content:center;font-size:16px;flex-shrink:0}
.msg-body{flex:1;min-width:0}
.msg-header{font-size:11px;color:#999;margin-bottom:3px;font-weight:600;text-transform:uppercase}
.msg-bubble{background:#fff;border-radius:12px;padding:10px 14px;box-shadow:0 1px 2px rgba(0,0,0,.04);line-height:1.6}
.msg-system .msg-avatar{background:#e5e7eb}
.msg-system .msg-bubble{background:#f3f4f6;border:1px solid #e5e7eb}
.msg-user .msg-avatar{background:#dbeafe}
.msg-user .msg-bubble{background:#eff6ff}
.msg-assistant .msg-avatar{background:#d1fae5}
.msg-assistant .msg-bubble{background:#ecfdf5}
.msg-tool .msg-avatar{background:#ede9fe}
.msg-tool .msg-bubble{background:#f5f3ff;border:1px solid #ddd6fe}
.msg-error .msg-avatar{background:#fee2e2}
.msg-error .msg-bubble{background:#fef2f2;border:1px solid #fecaca}
.msg-detour .msg-bubble{border:1px dashed #f59e0b;background:#fffbf0}

/* 工具调用卡片 */
.tool-call{background:#f5f3ff;border-radius:8px;padding:8px 12px;margin:6px 0;font-size:13px}
.tool-call-name{font-weight:600;color:#7c3aed;font-family:monospace}
.tool-call-args{font-size:12px;color:#888;font-family:monospace;margin:4px 0;max-height:80px;overflow:auto;white-space:pre-wrap}
.tool-call-result{font-size:12px;color:#333;margin-top:4px}
.tool-call-error{color:#dc2626}

/* 思考内容 */
.thinking{font-size:12px;color:#888;font-style:italic;margin:4px 0}

/* 链路分析 */
.chain-step{display:flex;align-items:center;gap:8px;padding:5px 0;font-size:13px;border-bottom:1px solid #f0f0f0}
.chain-num{color:#999;min-width:24px;text-align:center}
.chain-purpose{color:#555;min-width:150px}
.chain-arrow{color:#ccc}
.chain-tool{font-family:monospace;color:#7c3aed}
.chain-result{color:#888;font-size:12px;flex:1}
.chain-detour{background:#fffbf0}
.detour-tag{color:#d97706;font-size:11px;margin-left:4px}

/* 效率 & 根因 */
.eff{font-size:13px;padding:8px 12px;border-radius:8px;margin:12px 0}
.eff-ok{background:#ecfdf5;color:#065f46}
.eff-warn{background:#fef3c7;color:#92400e}
.eff-bad{background:#fde8e8;color:#b91c1c}
.rc{font-size:13px;padding:10px 14px;border-left:4px solid #dc2626;background:#fef2f2;border-radius:4px;margin:8px 0}
.rc-title{font-weight:700;color:#b91c1c;margin-bottom:4px}

/* 对比 */
.compare-grid{display:grid;grid-template-columns:1fr 1fr;gap:16px}
.col-old{border-left:3px solid #3b82f6}
.col-new{border-left:3px solid #7c3aed}
.col-hdr{font-weight:700;font-size:14px;padding:6px 12px;border-radius:6px 6px 0 0;margin-bottom:8px}
.col-old .col-hdr{background:#dbeafe;color:#1e40af}
.col-new .col-hdr{background:#ede9fe;color:#6d28d9}
.tag{display:inline-block;padding:2px 7px;border-radius:4px;font-size:11px;font-weight:600}
.tag-pass{background:#dcfce7;color:#166534}
.tag-fail{background:#fecaca;color:#991b1b}
.tag-old{background:#dbeafe;color:#1e40af}
.tag-new{background:#ede9fe;color:#6d28d9}
table{width:100%;border-collapse:collapse;font-size:13px}
th,td{padding:8px 12px;text-align:left;border-bottom:1px solid #eee}
th{background:#fafafa;font-weight:600;font-size:12px}
.case-row{cursor:pointer;transition:background .15s}
.case-row:hover{background:#f3f4f6}
.case-detail{display:none;background:#fafbfc;border-top:1px solid #e5e7eb}
.case-detail.show{display:block;padding:14px 16px}

@keyframes fadeIn{from{opacity:0;transform:translateY(4px)}to{opacity:1;transform:translateY(0)}}
"""

JS = r"""
function toggleCase(id){var e=document.getElementById('case-'+id);e.classList.toggle('show')}
"""


# ═══════════════════════════════════════════════
# 工具函数
# ═══════════════════════════════════════════════

def _esc(text: str) -> str:
    return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace('"',"&quot;")

def _deep_get(obj: Any, key: str) -> Any:
    if isinstance(obj, dict):
        if key in obj: return obj[key]
        for v in obj.values():
            r = _deep_get(v, key)
            if r is not None: return r
    if isinstance(obj, list):
        for item in obj:
            r = _deep_get(item, key)
            if r is not None: return r
    return None

def _parse_trace(trace_path: Path) -> tuple[list[TraceEvent], dict[str, Any]]:
    lines = [json.loads(l) for l in trace_path.read_text(encoding="utf-8").splitlines() if l.strip()]
    events = [TraceEvent.from_json(obj, i+1) for i, obj in enumerate(lines)]
    stats = _calc_stats(events)
    return events, stats

def _calc_stats(events: list[TraceEvent]) -> dict[str, Any]:
    turns = len([e for e in events if e.event_type == "llm_request"])
    # 旧服务（畿智智能体）没有 llm_request，用 llm_response/llm_reasoning 代
    if turns == 0:
        turns = len([e for e in events if e.event_type in ("llm_response", "llm_reasoning")])
    # 都统计不到就用 mcp_request 数量
    if turns == 0:
        turns = len([e for e in events if e.event_type == "mcp_request"])
    tokens = sum((e.data.get("usage") or {}).get("total_tokens", 0) for e in events if e.event_type == "llm_response")
    tokens += sum(e.data.get("total_tokens", 0) for e in events if e.event_type == "token_usage")
    errors = sum(1 for e in events if e.event_type == "mcp_response" and e.data.get("is_error")
                 and e.data.get("tool_type") != "agent_internal")
    tools = sorted(set(e.data.get("tool","") for e in events if e.event_type == "mcp_request"))
    final_answer = ""
    for e in reversed(events):
        if e.event_type in ("llm_response", "llm_reasoning") and e.data.get("content"):
            final_answer = e.data["content"]; break
    return {"turns": turns, "tokens": tokens, "errors": errors,
            "tool_count": len(tools), "tools": tools, "final_answer": final_answer}


# ═══════════════════════════════════════════════
# 聊天 HTML 构建
# ═══════════════════════════════════════════════

def _build_chat(events: list[TraceEvent], link: LinkAnalysis | None = None) -> str:
    """把 trace events 渲染成聊天对话 HTML。"""
    parts = []
    detour_indices: set[int] = set()
    show_user = True  # 只在第一轮显示用户消息
    if link:
        for i, step in enumerate(link.steps):
            if step.is_detour:
                detour_indices.add(i)

    mcp_call_idx = 0  # track which tool call this is for detour marking

    for ev in events:
        t = ev.event_type
        d = ev.data

        if t == "tools_list":
            total = len(d.get("tools", []))
            sent = d.get("sent", total)
            slim = d.get("slim", False)
            note = f"（瘦身模式，仅发工具名+描述）" if slim else ""
            parts.append(f"""<div class="msg msg-system">
  <div class="msg-avatar">⚙️</div>
  <div class="msg-body">
    <div class="msg-header">系统 · 工具列表</div>
    <div class="msg-bubble">已加载 {total} 个工具，发送 {sent} 个给 LLM {note}</div>
  </div>
</div>""")

        elif t == "user_prompt":
            parts.append(f"""<div class="msg msg-user">
  <div class="msg-avatar">👤</div>
  <div class="msg-body">
    <div class="msg-header">用户提问</div>
    <div class="msg-bubble">{_esc(d.get('content', ''))}</div>
  </div>
</div>""")

        elif t == "llm_reasoning":
            parts.append(f"""<div class="msg msg-assistant">
  <div class="msg-avatar">💭</div>
  <div class="msg-body">
    <div class="msg-header">AI · 推理</div>
    <div class="msg-bubble" style="white-space:pre-wrap">{_esc(d.get('content', ''))}</div>
  </div>
</div>""")

        elif t == "agent_sse_summary":
            s = d.get("summary", {})
            parts.append(f"""<div class="msg msg-system">
  <div class="msg-avatar">📡</div>
  <div class="msg-body">
    <div class="msg-header">畿智智能体 · SSE 汇总</div>
    <div class="msg-bubble">原始行: {d.get('total_lines',0)} · events: {s.get('events',0)} · tool_calls: {s.get('tool_calls',0)}</div>
  </div>
</div>""")

        elif t == "llm_request":
            msgs = d.get("messages", [])
            # Only show user message on the FIRST turn (not repeated in every request)
            if show_user:
                last_user = None
                for m in reversed(msgs):
                    if m.get("role") == "user":
                        last_user = m; break
                if last_user:
                    parts.append(f"""<div class="msg msg-user">
  <div class="msg-avatar">👤</div>
  <div class="msg-body">
    <div class="msg-header">用户</div>
    <div class="msg-bubble">{_esc(last_user.get("content", ""))}</div>
  </div>
</div>""")
                    show_user = False

        elif t == "llm_response":
            content = d.get("content") or ""
            tool_calls = d.get("tool_calls", [])
            usage = d.get("usage") or {}
            reasoning_tokens = usage.get("completion_tokens_details", {}).get("reasoning_tokens", 0)

            if tool_calls:
                # LLM decided to call tools
                calls_html = ""
                for tc in tool_calls:
                    args_str = json.dumps(tc.get("arguments", {}), ensure_ascii=False, indent=2)
                    calls_html += f"""<div class="tool-call">
  <div class="tool-call-name">🔧 {_esc(tc['name'])}</div>
  <div class="tool-call-args">{_esc(args_str)}</div>
</div>"""

                reason_text = ""
                if reasoning_tokens > 0:
                    reason_text = f'<div class="thinking">💭 推理中...（{reasoning_tokens} reasoning tokens）</div>'
                if content:
                    reason_text = f'<div class="thinking">💭 {_esc(content)}</div>'

                parts.append(f"""<div class="msg msg-assistant">
  <div class="msg-avatar">🤖</div>
  <div class="msg-body">
    <div class="msg-header">AI · 调用工具</div>
    <div class="msg-bubble">
      {reason_text}
      {calls_html}
    </div>
  </div>
</div>""")
            else:
                # Final answer
                parts.append(f"""<div class="msg msg-assistant">
  <div class="msg-avatar">🤖</div>
  <div class="msg-body">
    <div class="msg-header">AI · 最终回答</div>
    <div class="msg-bubble" style="white-space:pre-wrap">{_esc(content)}</div>
  </div>
</div>""")

        elif t == "mcp_request":
            tool = d.get("tool", "")
            args = d.get("arguments", {})
            phase = d.get("agent_phase", "")
            is_detour = mcp_call_idx in detour_indices
            cls = "msg-detour" if is_detour else ""
            detour_badge = ' <span style="background:#fef3c7;color:#92400e;font-size:10px;padding:1px 5px;border-radius:3px">绕路</span>' if is_detour else ""
            phase_badge = ""
            if phase == "planning":
                phase_badge = ' <span style="background:#dbeafe;color:#1e40af;font-size:10px;padding:1px 5px;border-radius:3px">规划</span>'
            elif phase == "execution":
                phase_badge = ' <span style="background:#ede9fe;color:#6d28d9;font-size:10px;padding:1px 5px;border-radius:3px">执行</span>'
            elif phase == "response":
                phase_badge = ' <span style="background:#d1fae5;color:#065f46;font-size:10px;padding:1px 5px;border-radius:3px">响应</span>'

            parts.append(f"""<div class="msg msg-tool {cls}">
  <div class="msg-avatar">🔧</div>
  <div class="msg-body">
    <div class="msg-header">工具调用{detour_badge}{phase_badge}</div>
    <div class="msg-bubble">
      <strong style="color:#7c3aed;font-family:monospace">{_esc(tool)}</strong>
      <div style="font-size:12px;color:#888;margin-top:4px;max-height:100px;overflow:auto;font-family:monospace;white-space:pre-wrap">{_esc(json.dumps(args, ensure_ascii=False, indent=2))}</div>
    </div>
  </div>
</div>""")
            mcp_call_idx += 1

        elif t == "mcp_response":
            tool = d.get("tool", "")
            is_err = d.get("is_error", False)
            tool_type = d.get("tool_type", "")
            cls = "msg-error" if is_err else ""
            is_internal = tool_type == "agent_internal"
            result = d.get("result", {})

            # agent_internal 工具缩短展示
            if is_internal:
                txt_preview = ""
                if isinstance(result, dict):
                    txt = result.get("text", "")
                    if txt and len(txt) > 200:
                        txt_preview = txt[:200] + "..."
                    elif txt:
                        txt_preview = txt
                parts.append(f"""<div class="msg msg-system">
  <div class="msg-avatar">📋</div>
  <div class="msg-body">
    <div class="msg-header">Agent 内部 · {_esc(tool)} {'❌' if is_err else '✅'}</div>
    <div class="msg-bubble" style="font-size:12px;max-height:100px;overflow:auto">{_esc(txt_preview or '—')}</div>
  </div>
</div>""")
                continue

            # Try to extract readable content
            body = ""
            if isinstance(result, dict):
                content_list = result.get("content", [])
                if content_list and isinstance(content_list[0], dict):
                    txt = content_list[0].get("text", "")
                    if txt:
                        try:
                            parsed = json.loads(txt)
                            # Pretty print summary
                            if isinstance(parsed, dict):
                                inner = parsed.get("data", parsed)
                                if isinstance(inner, dict):
                                    inner2 = inner.get("data", inner)
                                    if isinstance(inner2, dict):
                                        if "priorities" in inner2:
                                            vals = [p.get("value","?") for p in inner2["priorities"]]
                                            body = f"返回优先级: {', '.join(vals)}"
                                        elif "total" in inner2:
                                            body = f"查询成功，共 {inner2['total']} 条记录"
                                        else:
                                            body = txt[:300]
                                    else:
                                        body = txt[:300]
                                else:
                                    body = txt[:300]
                            else:
                                body = txt[:300]
                        except Exception:
                            body = txt[:300]
                elif result.get("error"):
                    body = f"❌ {result['error']}"
            if not body:
                body = json.dumps(result, ensure_ascii=False, indent=2)[:300]

            icon = "❌" if is_err else "✅"
            parts.append(f"""<div class="msg {cls}">
  <div class="msg-avatar">{icon}</div>
  <div class="msg-body">
    <div class="msg-header">工具结果 · {_esc(tool)}</div>
    <div class="msg-bubble" style="font-size:12px;white-space:pre-wrap">{_esc(body)}</div>
  </div>
</div>""")

    return "\n".join(parts)


def _build_chain_html(steps: list[ChainStep]) -> str:
    if not steps:
        return '<p style="color:#999">无工具调用</p>'
    html = []
    for i, s in enumerate(steps):
        cls = "chain-detour" if s.is_detour else ""
        tag = ' <span class="detour-tag">绕路</span>' if s.is_detour else ""
        html.append(f"""<div class="chain-step {cls}">
  <span class="chain-num">#{i+1}</span>
  <span class="chain-purpose">{_esc(s.purpose)}{tag}</span>
  <span class="chain-arrow">→</span>
  <span class="chain-tool">{_esc(s.tool)}</span>
  <span class="chain-result">{_esc(s.result_excerpt)}</span>
</div>""")
    return "\n".join(html)


# ═══════════════════════════════════════════════
# 链路分析
# ═══════════════════════════════════════════════

def _result_excerpt(resp: dict[str, Any]) -> str:
    result = resp.get("result", {})
    tool = resp.get("tool", "")
    # agent internal tools return skill docs → truncate
    if tool in ("read_file", "tool_search"):
        if isinstance(result, dict):
            txt = result.get("text", "")
            if txt:
                # show just the skill name
                name_match = re.search(r"name:\s*(\S+)", txt)
                if name_match:
                    return f"Skill: {name_match.group(1)}"
                return f"文档 {len(txt)} 字符"
        if isinstance(result, list):
            names = [r.get("name", "?") for r in result[:3] if isinstance(r, dict)]
            return f"发现工具: {', '.join(names)}"
        return "Agent 内部"
    # MCP tool results
    if isinstance(result, dict):
        content = result.get("content", [])
        if content and isinstance(content[0], dict):
            txt = content[0].get("text", "")
            if txt:
                try:
                    parsed = json.loads(txt)
                    if isinstance(parsed, dict):
                        inner = parsed.get("data", parsed)
                        if isinstance(inner, dict):
                            inner2 = inner.get("data", inner)
                            if isinstance(inner2, dict):
                                if "total" in inner2: return f"共 {inner2['total']} 条"
                                if "priorities" in inner2: return f"优先级: {','.join(p['value'] for p in inner2['priorities'])}"
                    return txt[:80]
                except Exception:
                    return txt[:80]
        # check for old service error format
        header = result.get("header", {})
        if isinstance(header, dict) and header.get("status") not in (None, "200"):
            return f"❌ {header.get('errMsg', '服务错误')[:60]}"
    return "—"


def analyse_chain(events: list[TraceEvent], expect: dict[str, Any]) -> LinkAnalysis:
    requests = [ev.data for ev in events if ev.event_type == "mcp_request"]
    resp_map = {}
    ri = 0
    for ev in events:
        if ev.event_type == "mcp_response":
            resp_map[ri] = ev.data; ri += 1

    steps = []
    has_pid = False
    for idx, req in enumerate(requests):
        tool = req.get("tool", "")
        resp = resp_map.get(idx, {})
        is_err = resp.get("is_error", False)
        excerpt = _result_excerpt(resp)
        success = not is_err
        aspect = _deep_get(req.get("arguments", {}), "aspect")
        scope = _deep_get(req.get("arguments", {}), "scope")
        pid = _deep_get(req.get("arguments", {}), "projectId")
        has_pid = has_pid or (bool(pid) and isinstance(pid, str) and len(pid) > 10)

        purpose = ""
        is_detour = False
        detour_reason = ""

        if aspect == "mappings": purpose = "解析项目映射"
        elif aspect == "org" or "org" in tool.lower(): purpose = "查看组织架构"
        elif aspect == "priority": purpose = "查优先级"
        elif aspect == "status": purpose = "查状态枚举"
        elif aspect == "iterations": purpose = "查迭代列表"
        elif aspect == "assignableUsers": purpose = "查可分配成员"
        elif aspect == "workItemType": purpose = "查工作项类型"
        elif scope == "project": purpose = "查项目列表"
        elif scope == "workitem" or "workitem" in tool.lower(): purpose = "查工作项"
        elif scope == "member" or "member" in tool.lower(): purpose = "查成员"
        elif scope == "plan": purpose = "查计划"
        elif "pipeline" in tool.lower(): purpose = "查流水线"
        elif "project" in tool.lower(): purpose = "查找项目"
        elif "iter" in tool.lower(): purpose = "查迭代"
        elif "defect" in tool.lower(): purpose = "查缺陷"
        elif "test" in tool.lower(): purpose = "查测试"
        else: purpose = f"调用 {tool}"

        if not success:
            detour_reason = "服务端返回错误"
            is_detour = True

        steps.append(ChainStep(turn=idx+1, tool=tool, purpose=purpose,
            arguments=req.get("arguments",{}), success=success,
            result_excerpt=excerpt, is_detour=is_detour, detour_reason=detour_reason))

    actual = len(steps)
    optimal = 1 if not has_pid else 2
    detours = sum(1 for s in steps if s.is_detour)

    if actual <= optimal:
        eff = f"✅ 高效 — 实际 {actual} 步 ≤ 最优 {optimal} 步"
    elif detours == 0:
        eff = f"🟡 可接受 — 实际 {actual} 步，比最优多 {actual-optimal} 步"
    else:
        eff = f"⚠️ 有绕路 — {detours} 步非必要调用"

    # Root cause
    rc = ""
    failed = [s for s in steps if not s.success]
    if failed:
        rc = f"工具调用失败: {', '.join(s.tool for s in failed)}"
    elif actual > 4:
        rc = f"工具调用步数过多（{actual}步），LLM 未能快速定位正确工具"
    if not rc and not steps:
        rc = "LLM 未调用任何工具"

    return LinkAnalysis(steps=steps, detour_count=detours, optimal_turns=optimal,
        actual_turns=actual, efficiency_note=eff, root_cause=rc)


# ═══════════════════════════════════════════════
# 单报告生成
# ═══════════════════════════════════════════════

def make_report(trace_path: Path, case_id: str, prompt: str, model: str = "",
                temperature: float = 0.0, metadata: dict[str, Any] | None = None,
                passed: bool = True, output_dir: Path | None = None,
                expect: dict[str, Any] | None = None) -> Path:
    if not trace_path.exists():
        raise FileNotFoundError(f"trace 不存在: {trace_path}")

    lines = [json.loads(l) for l in trace_path.read_text(encoding="utf-8").splitlines() if l.strip()]
    events = [TraceEvent.from_json(obj, i+1) for i, obj in enumerate(lines)]
    link = analyse_chain(events, expect or {})

    stats = _calc_stats(events)
    now = datetime.now(timezone.utc).astimezone().strftime("%Y-%m-%d %H:%M:%S")
    chat = _build_chat(events, link)
    chain = _build_chain_html(link.steps)

    eff_cls = "eff-ok" if "✅" in link.efficiency_note else ("eff-warn" if "🟡" in link.efficiency_note else "eff-bad")
    rc_html = ""
    if link.root_cause:
        rc_html = f'<div class="rc"><div class="rc-title">🔍 失败根因</div>{_esc(link.root_cause)}</div>'

    html = f"""<!DOCTYPE html>
<html lang="zh-CN">
<head><meta charset="UTF-8"><title>测试报告: {_esc(case_id)}</title><style>{CSS}</style></head>
<body>
<h1>测试报告: {_esc(case_id)}</h1>
<div class="subtitle">生成时间: {now} · 模型: {_esc(model)} · 温度: {temperature} · 结果: <span class="tag {'tag-pass' if passed else 'tag-fail'}">{'✅ 通过' if passed else '❌ 失败'}</span></div>

<div class="stats">
  <div class="stat"><div class="stat-v">{stats['turns']}</div><div class="stat-l">LLM 回合</div></div>
  <div class="stat"><div class="stat-v">{stats['tool_count']}</div><div class="stat-l">工具种类</div></div>
  <div class="stat"><div class="stat-v">{stats['tokens']}</div><div class="stat-l">消耗 Token</div></div>
  <div class="stat"><div class="stat-v">{stats['errors']}</div><div class="stat-l">错误次数</div></div>
</div>

<h2>💬 对话回放</h2>
<div class="chat">{chat}</div>

<h2>🔗 调用链路</h2>
<div class="eff {eff_cls}">{_esc(link.efficiency_note)}</div>
{rc_html}
{chain}

<script>{JS}</script>
</body></html>"""

    out = output_dir or trace_path.parent
    out.mkdir(parents=True, exist_ok=True)
    rp = out / "report.html"
    rp.write_text(html, encoding="utf-8")
    return rp


# ═══════════════════════════════════════════════
# 对比报告
# ═══════════════════════════════════════════════

COMPARE_CSS = CSS + r"""
.compare-grid{display:grid;grid-template-columns:1fr 1fr;gap:16px}
.col-old{border-left:3px solid #3b82f6}
.col-new{border-left:3px solid #7c3aed}
.col-hdr{font-weight:700;font-size:14px;padding:6px 12px;border-radius:6px 6px 0 0;margin-bottom:8px}
.col-old .col-hdr{background:#dbeafe;color:#1e40af}
.col-new .col-hdr{background:#ede9fe;color:#6d28d9}
.chat .msg{font-size:12px}
.chat .msg-bubble{padding:6px 10px}
.answer-preview{max-height:100px;overflow:auto;font-size:12px;white-space:pre-wrap;background:#f9f9f9;padding:8px;border-radius:4px;margin-top:8px}
"""

COMPARE_JS = r"""
function toggleCase(id){var e=document.getElementById('case-'+id);e.classList.toggle('show')}
"""


def make_compare_report(results: list[dict[str, Any]], model: str, temperature: float, output_dir: Path) -> Path:
    now = datetime.now(timezone.utc).astimezone().strftime("%Y-%m-%d %H:%M:%S")
    old_pass = new_pass = 0
    old_turns = new_turns = old_tokens = new_tokens = old_errs = new_errs = 0
    rows = ""

    for i, r in enumerate(results):
        case = r["case"]
        cid = case["id"]
        expect = case.get("expect", {})
        oev, ost = _parse_trace(r["old_trace"])
        nev, nst = _parse_trace(r["new_trace"])
        oc = analyse_chain(oev, expect)
        nc = analyse_chain(nev, expect)

        if r["old_passed"]: old_pass += 1
        if r["new_passed"]: new_pass += 1
        old_turns += ost["turns"]; new_turns += nst["turns"]
        old_tokens += ost["tokens"]; new_tokens += nst["tokens"]
        old_errs += ost["errors"]; new_errs += nst["errors"]

        os = "✅ PASS" if r["old_passed"] else "❌ FAIL"
        ns = "✅ PASS" if r["new_passed"] else "❌ FAIL"
        oeff = "eff-ok" if "✅" in oc.efficiency_note else ("eff-warn" if "🟡" in oc.efficiency_note else "eff-bad")
        neff = "eff-ok" if "✅" in nc.efficiency_note else ("eff-warn" if "🟡" in nc.efficiency_note else "eff-bad")

        rows += f"""
<tr class="case-row" onclick="toggleCase({i})">
  <td><a href="old/{_esc(cid)}/report.html" target="_blank" title="旧服务单用例报告" onclick="event.stopPropagation()">🔵</a>
      <a href="new/{_esc(cid)}/report.html" target="_blank" title="新服务单用例报告" onclick="event.stopPropagation()">🟣</a>
      {_esc(cid)}</td>
  <td><span class="tag tag-old">{os}</span></td>
  <td><span class="tag tag-new">{ns}</span></td>
  <td>{oc.actual_turns} / {nc.actual_turns}</td>
  <td>{ost['tokens']} / {nst['tokens']}</td>
  <td>{ost['errors']} / {nst['errors']}</td>
</tr>
<tr class="case-detail" id="case-{i}">
  <td colspan="6">
    <p style="color:#666;margin-bottom:12px">
      <strong>用户:</strong> {_esc(case['prompt'])}
      <span style="float:right">
        <a href="old/{_esc(cid)}/report.html" target="_blank">📋 旧服务详细报告</a> &nbsp;
        <a href="new/{_esc(cid)}/report.html" target="_blank">📋 新服务详细报告</a>
      </span>
    </p>
    <div class="compare-grid">
      <div class="col-old">
        <div class="col-hdr">旧服务 · {ost['turns']} 回合 · {len(ost['tools'])} 种工具</div>
        <div class="eff {oeff}">{_esc(oc.efficiency_note)}</div>
        {_build_chain_html(oc.steps)}
        {'<div class="rc"><div class="rc-title">🔍 根因</div>'+_esc(oc.root_cause)+'</div>' if oc.root_cause else ''}
        <div class="answer-preview">{_esc(ost['final_answer'][:200])}</div>
      </div>
      <div class="col-new">
        <div class="col-hdr">新服务 · {nst['turns']} 回合 · {len(nst['tools'])} 种工具</div>
        <div class="eff {neff}">{_esc(nc.efficiency_note)}</div>
        {_build_chain_html(nc.steps)}
        {'<div class="rc"><div class="rc-title">🔍 根因</div>'+_esc(nc.root_cause)+'</div>' if nc.root_cause else ''}
        <div class="answer-preview">{_esc(nst['final_answer'][:200])}</div>
      </div>
    </div>
    <div class="llm-verdict" style="margin-top:12px;padding:10px;background:#f0fdf4;border-radius:6px;border-left:3px solid #16a34a">
      <strong>🤖 LLM 判定:</strong> 旧={_esc('✅' if r.get('old_passed') else '❌')} 新={_esc('✅' if r.get('new_passed') else '❌')}<br>
      {_esc(r.get('llm_analysis', '')[:500])}
    </div>
  </td>
</tr>"""

    html = f"""<!DOCTYPE html>
<html lang="zh-CN">
<head><meta charset="UTF-8"><title>MCP 对比报告</title><style>{COMPARE_CSS}</style></head>
<body>
<h1>MCP 对比报告: 旧服务(中移·276工具) vs 新服务(v2·6工具)</h1>
<div class="subtitle">生成时间: {now} · 模型: {_esc(model)} · 温度: {temperature}</div>

<h2>📋 总览</h2>
<div class="compare-grid">
  <div class="col-old"><div class="col-hdr">旧服务 · 276 工具</div>
    <div class="stats">
      <div class="stat"><div class="stat-v">{old_pass}/{len(results)}</div><div class="stat-l">通过</div></div>
      <div class="stat"><div class="stat-v">{old_turns}</div><div class="stat-l">总回合</div></div>
      <div class="stat"><div class="stat-v">{old_tokens}</div><div class="stat-l">总 Token</div></div>
      <div class="stat"><div class="stat-v">{old_errs}</div><div class="stat-l">总错误</div></div>
    </div>
  </div>
  <div class="col-new"><div class="col-hdr">新服务 · 6 工具</div>
    <div class="stats">
      <div class="stat"><div class="stat-v">{new_pass}/{len(results)}</div><div class="stat-l">通过</div></div>
      <div class="stat"><div class="stat-v">{new_turns}</div><div class="stat-l">总回合</div></div>
      <div class="stat"><div class="stat-v">{new_tokens}</div><div class="stat-l">总 Token</div></div>
      <div class="stat"><div class="stat-v">{new_errs}</div><div class="stat-l">总错误</div></div>
    </div>
  </div>
</div>

<h2>📊 逐用例对比 <span style="font-weight:normal;font-size:12px;color:#999">点击展开详情</span></h2>
<table>
  <tr><th>用例</th><th>旧服务</th><th>新服务</th><th>步数</th><th>Token</th><th>错误</th></tr>
  {rows}
</table>

<script>{COMPARE_JS}</script>
</body></html>"""

    rp = output_dir / "compare.html"
    rp.write_text(html, encoding="utf-8")
    return rp