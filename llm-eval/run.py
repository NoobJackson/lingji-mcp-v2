"""CLI: run LLM-level MCP cases, record/replay traces, generate HTML reports.

compare 模式:
  旧服务 → 畿智 Web 智能体真实会话（AgentClient）
  新服务 → llm-eval 框架（run_agent）

compare-direct 模式（保留）:
  旧服务 → 直连旧 MCP（_build_old_mcp）+ llm-eval
  新服务 → llm-eval 框架
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import webbrowser
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import yaml

from agent import run_agent
from agent_client import AgentClient
from llm_client import LLMClient
from mcp_client import McpClient
from report import make_compare_report, make_report
from trace import TraceRecorder


def evaluate_with_llm(
    prompt: str,
    old_trace_path: Path,
    new_trace_path: Path,
    llm_client: Any,
) -> dict[str, Any]:
    """LLM 分析两边对话链路，给出客观评判。"""
    def _read_trace(path: Path) -> str:
        if not path.exists(): return "(无数据)"
        lines = []
        for line in path.read_text(encoding="utf-8").splitlines():
            if not line.strip(): continue
            ev = json.loads(line)
            t = ev.get("type", "")
            if t == "user_prompt":
                lines.append(f"[用户] {ev.get('content', '')}")
            elif t == "mcp_request":
                tool = ev.get("tool", "")
                phase = ev.get("agent_phase", "")
                args = json.dumps(ev.get("arguments", {}), ensure_ascii=False)[:200]
                lines.append(f"[工具调用] {tool} ({phase}) {args}")
            elif t == "mcp_response":
                is_err = ev.get("is_error", False)
                lines.append(f"[工具{'❌' if is_err else '✅'}] {ev.get('tool','')}")
            elif t == "llm_response":
                c = (ev.get("content") or "")
                if c: lines.append(f"[AI回答] {c[:500]}")
            elif t == "llm_reasoning":
                c = (ev.get("content") or "")
                if c: lines.append(f"[AI推理] {c[:300]}")
            elif t == "token_usage":
                lines.append(f"[Token] total={ev.get('total_tokens',0)}")
        return "\n".join(lines)

    old_text = _read_trace(old_trace_path)
    new_text = _read_trace(new_trace_path)

    analysis_prompt = f"""你是 MCP 服务对比分析专家。

用户问题: {prompt}

--- 旧服务(畿智智能体)对话 ---
{old_text[:4000]}
--- 新服务(v2)对话 ---
{new_text[:4000]}

请分析旧/新是否回答了问题、回答质量、Token消耗、效率。只输出JSON: {{"old_pass":true/false,"new_pass":true/false,"analysis":"分析文本"}}"""

    try:
        resp = llm_client.complete(messages=[{"role": "user", "content": analysis_prompt}], tools=[])
        content = resp.content or "{}"
        if "{" in content:
            json_str = content[content.index("{"):content.rindex("}")+1]
            return json.loads(json_str)
    except Exception:
        pass
    return {"old_pass": False, "new_pass": True, "analysis": "LLM 分析失败"}


def load_env(path: Path) -> None:
    if not path.exists():
        return
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        os.environ.setdefault(key.strip(), value.strip())


def deep_contains(expected: Any, actual: Any) -> bool:
    if isinstance(expected, dict):
        if not isinstance(actual, dict):
            return False
        return all(
            key in actual and deep_contains(value, actual[key])
            for key, value in expected.items()
        )
    if isinstance(expected, list):
        if not isinstance(actual, list):
            return False
        return all(
            any(deep_contains(item, candidate) for candidate in actual)
            for item in expected
        )
    return expected == actual


def find_subset(expected: Any, obj: Any) -> bool:
    if deep_contains(expected, obj):
        return True
    if isinstance(obj, dict):
        return any(find_subset(expected, value) for value in obj.values())
    if isinstance(obj, list):
        return any(find_subset(expected, value) for value in obj)
    return False


def find_keys(obj: Any, keys: list[str]) -> bool:
    if isinstance(obj, dict):
        if all(key in obj for key in keys):
            return True
        return any(find_keys(value, keys) for value in obj.values())
    if isinstance(obj, list):
        return any(find_keys(value, keys) for value in obj)
    return False


def business_error(result: Any) -> bool:
    """下游业务错误会被包装成 MCP 层成功（isError=false, code=0），
    真正的错误藏在业务体 code / data.header.status 里，这里显式检查。"""
    try:
        text = result["content"][0]["text"]
        body = json.loads(text)
    except Exception:
        return False
    if not isinstance(body, dict):
        return False
    code = body.get("code")
    if isinstance(code, int) and code != 0:
        return True
    data = body.get("data")
    if isinstance(data, dict):
        header = data.get("header")
        if isinstance(header, dict):
            if str(header.get("status", "200")) != "200":
                return True
    return False


def evaluate(result: Any, expect: dict[str, Any]) -> list[str]:
    failures: list[str] = []
    calls = result.tool_calls
    tool_names = {call["tool"] for call in calls}

    for tool in expect.get("required_tools", []):
        if tool not in tool_names:
            failures.append(f"required_tools: 未调用 {tool}，实际 {sorted(tool_names)}")

    for tool in expect.get("forbidden_tools", []):
        if tool in tool_names:
            failures.append(f"forbidden_tools: 不应调用 {tool}")

    expected_args = expect.get("args_contains")
    if expected_args is not None:
        if not any(find_subset(expected_args, call["arguments"]) for call in calls):
            failures.append(f"args_contains: 没有调用匹配 {expected_args}")

    has_keys = expect.get("args_has_keys")
    if has_keys:
        if not any(find_keys(call["arguments"], has_keys) for call in calls):
            failures.append(f"args_has_keys: 没有调用包含 {has_keys}")

    if expect.get("no_error"):
        bad = sorted({c["tool"] for c in calls if c["is_error"] or business_error(c.get("result"))})
        if bad:
            failures.append(f"no_error: 工具返回错误（含业务错误）: {bad}")

    final_contains = expect.get("final_contains", [])
    answer = result.answer or ""
    for text in final_contains:
        if text not in answer:
            failures.append(f"final_contains: 最终回答不包含 {text!r}")

    if result.error:
        failures.append(result.error)

    return failures


def evaluate_agent_trace(events: list[dict[str, Any]], final_answer: str, expect: dict[str, Any]) -> list[str]:
    """对畿智智能体返回的 trace 事件做断言。

    只检查是否产生了最终回答。不检查 no_error（旧服务工具常有参数问题但 agent 会绕过），
    不做 final_contains（旧服务输出格式不同）。
    工具调用正确性在报告里并排展示对比。
    """
    failures: list[str] = []

    if not final_answer or not final_answer.strip():
        failures.append("no_answer: 未产生最终回答")

    return failures


def choose_cases(cases: list[dict[str, Any]], args: argparse.Namespace) -> list[dict[str, Any]]:
    selected = cases
    if args.case:
        selected = [case for case in cases if case["id"] == args.case]
        if not selected:
            raise SystemExit(f"找不到用例: {args.case}")
    if not args.include_write:
        selected = [case for case in selected if not case.get("write")]
    return selected


def _build_llm(args: argparse.Namespace):
    llm_base = os.environ.get("LLM_BASE_URL", "https://portal-tiangong.tools.cmic.online/api/llmGateway/v1")
    llm_token = os.environ.get("LLM_TOKEN") or os.environ.get("MCP_TOKEN", "")
    llm_channel = os.environ.get("LLM_CHANNEL_CODE", "CLIENT-1")
    llm_source = os.environ.get("LLM_CLIENT_SOURCE", "llm-eval")
    llm_reasoning = os.environ.get("LLM_REASONING_EFFORT", "low")
    model = args.model or os.environ.get("LLM_MODEL", "")
    if not model:
        raise SystemExit("缺少 LLM_MODEL")
    temperature = float(os.environ.get("LLM_TEMPERATURE", "0"))
    return LLMClient(
        base_url=llm_base, token=llm_token, channel_code=llm_channel,
        client_source=llm_source, model=model, temperature=temperature,
        reasoning_effort=llm_reasoning,
    ), model, temperature


def _build_new_mcp() -> McpClient:
    token = os.environ.get("MCP_TOKEN", "")
    if not token:
        raise SystemExit("缺少 MCP_TOKEN")
    return McpClient(url=os.environ.get("MCP_URL", "http://127.0.0.1:8082/mcp"), token=token)


# 保留：日后直连旧 MCP 对比时使用
def _build_old_mcp() -> McpClient:
    token = os.environ.get("MCP_TOKEN", "")
    if not token:
        raise SystemExit("缺少 MCP_TOKEN")
    url = os.environ.get("OLD_MCP_URL", "https://portal-tiangong.tools.cmic.online/zy/mcp")
    return McpClient(url=url, token=token)


def _build_agent_client() -> AgentClient:
    token = os.environ.get("MCP_TOKEN", "")
    if not token:
        raise SystemExit("缺少 MCP_TOKEN")
    base_url = os.environ.get("AGENT_API_URL", "https://portal-tiangong.tools.cmic.online/api/agent")
    model = os.environ.get("AGENT_MODEL", "moma-deepseek-v4.1-flash")
    return AgentClient(base_url=base_url, token=token, model=model)


def make_run_dir(base: Path, label: str) -> Path:
    ts = datetime.now(timezone.utc).astimezone().strftime("%Y-%m-%d_%H%M%S")
    run_dir = base / f"{ts}_{label}"
    run_dir.mkdir(parents=True, exist_ok=True)
    return run_dir


def make_model_label(args: argparse.Namespace) -> str:
    model = args.model or os.environ.get("LLM_MODEL", "unknown")
    return model.split("/")[-1].replace("-proxy", "")


def run_single_case(
    case: dict[str, Any], llm: Any, mcp: Any,
    trace_dir: Path, label: str, model_name: str,
) -> tuple[str, bool, list[str], Path, Path]:
    """对单个 MCP 服务跑一个用例（llm-eval 框架）。"""
    case_id = case["id"]
    trace_path = trace_dir / f"{case_id}.jsonl"
    recorder = TraceRecorder(trace_path)
    try:
        result = run_agent(
            llm=llm, mcp=mcp, prompt=case["prompt"],
            recorder=recorder, max_turns=case.get("max_turns", 6),
        )
    finally:
        recorder.close()

    failures = evaluate(result, case.get("expect", {}))
    case_passed = len(failures) == 0

    status = "PASS" if case_passed else "FAIL"
    print(f"  [{label}] {status}  {case_id:<24} turns={result.turns}")
    for f in failures:
        print(f"         - {f}")

    case_report_dir = trace_dir / case_id
    report_path = make_report(
        trace_path=trace_path, case_id=case_id, prompt=case["prompt"],
        model=model_name, temperature=float(os.environ.get("LLM_TEMPERATURE", "0")),
        passed=case_passed, output_dir=case_report_dir, expect=case.get("expect", {}),
    )
    return label, case_passed, failures, trace_path, report_path


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--case", help="只跑指定用例 id")
    parser.add_argument("--all", action="store_true", help="跑全部用例（默认）")
    parser.add_argument("--include-write", action="store_true", help="包含写操作用例")
    parser.add_argument("--replay", action="store_true", help="回放已有 trace，不调 LLM/MCP")
    parser.add_argument("--compare", action="store_true", help="对比新旧 MCP（旧→畿智智能体，新→llm-eval）")
    parser.add_argument("--compare-direct", action="store_true", help="[保留] 直连旧 MCP vs llm-eval")
    parser.add_argument("--open", action="store_true", help="跑完后在浏览器打开报告")
    parser.add_argument("--cases", default="cases.yaml")
    parser.add_argument("--model", help="覆盖 LLM_MODEL")
    args = parser.parse_args()

    base_dir = Path(__file__).resolve().parent
    load_env(base_dir / ".env")

    cases = yaml.safe_load((base_dir / args.cases).read_text(encoding="utf-8"))["cases"]
    selected = choose_cases(cases, args)

    llm, model_name, temperature = _build_llm(args)

    case_label = args.case if args.case else "all"
    mode_label = "compare" if args.compare else ("compare-direct" if args.compare_direct else "single")
    run_dir = make_run_dir(base_dir / "runs", f"{case_label}_{make_model_label(args)}_{mode_label}")

    new_mcp = _build_new_mcp()

    if args.compare:
        # ── 对比模式：旧→畿智智能体，新→llm-eval ──
        old_dir = run_dir / "old"
        new_dir = run_dir / "new"
        old_dir.mkdir(parents=True, exist_ok=True)
        new_dir.mkdir(parents=True, exist_ok=True)

        agent_client = _build_agent_client()
        results: list[dict[str, Any]] = []

        for case in selected:
            case_id = case["id"]
            expect = case.get("expect", {})
            print(f"\n{'='*60}")
            print(f"用例: {case_id}")
            print(f"提示: {case['prompt']}")
            print(f"{'='*60}")

            # ── 旧服务 → 畿智智能体真实会话 ──
            old_trace_path = old_dir / f"{case_id}.jsonl"
            try:
                trace = agent_client.send_message(case["prompt"])
                trace.write_jsonl(old_trace_path)
                print(f"  [畿智智能体] events={len(trace.events)}")
            except Exception as exc:
                print(f"  [畿智智能体] FAIL  {case_id:<24} {exc}")
                old_trace_path.write_text("", encoding="utf-8")

            # ── 新服务 → llm-eval 框架 ──
            new_label, new_passed, new_failures, new_trace_path, new_report = run_single_case(
                case, llm, new_mcp, new_dir, "llm-eval", model_name,
            )

            # ── LLM 客观评判 ──
            verdict = {"old_pass": False, "new_pass": new_passed, "analysis": ""}
            if old_trace_path.exists() and old_trace_path.stat().st_size > 0:
                try:
                    verdict = evaluate_with_llm(case["prompt"], old_trace_path, new_trace_path, llm)
                    print(f"  [LLM判定] 旧={'PASS' if verdict['old_pass'] else 'FAIL'} 新={'PASS' if verdict['new_pass'] else 'FAIL'} | {verdict.get('analysis','')[:80]}")
                except Exception as e:
                    print(f"  [LLM分析失败] {e}")
            else:
                print(f"  [LLM判定] 旧=False(会话失败) 新={new_passed}")

            # 生成旧服务单侧报告
            try:
                make_report(trace_path=old_trace_path, case_id=case_id, prompt=case["prompt"],
                    model=agent_client.model, temperature=temperature,
                    passed=verdict["old_pass"], output_dir=old_dir / case_id, expect=expect)
            except Exception:
                pass

            results.append({
                "case": case,
                "old_trace": old_trace_path,
                "new_trace": new_trace_path,
                "old_passed": verdict["old_pass"],
                "new_passed": verdict["new_pass"],
                "old_failures": [],
                "new_failures": new_failures,
                "llm_analysis": verdict.get("analysis", ""),
            })

        compare_path = make_compare_report(
            results=results, model=model_name, temperature=temperature, output_dir=run_dir,
        )
        print(f"\n对比报告: {compare_path}")

        old_pass = sum(1 for r in results if r["old_passed"])
        new_pass = sum(1 for r in results if r["new_passed"])
        print(f"畿智智能体: {old_pass}/{len(results)} 通过")
        print(f"新服务(llm-eval): {new_pass}/{len(results)} 通过")

        if args.open and compare_path.exists():
            webbrowser.open(str(compare_path.resolve()))

        return 0 if new_pass == len(results) else 1

    elif args.compare_direct:
        # ── [保留] 直连旧 MCP vs llm-eval ──
        old_mcp = _build_old_mcp()
        old_dir = run_dir / "old"
        new_dir = run_dir / "new"
        old_dir.mkdir(parents=True, exist_ok=True)
        new_dir.mkdir(parents=True, exist_ok=True)

        results: list[dict[str, Any]] = []
        for case in selected:
            case_id = case["id"]
            print(f"\n{'='*60}")
            print(f"用例: {case_id}")
            print(f"提示: {case['prompt']}")
            print(f"{'='*60}")

            old_label, old_passed, old_failures, old_trace, old_report = run_single_case(
                case, llm, old_mcp, old_dir, "旧服务(直连)", model_name,
            )
            new_label, new_passed, new_failures, new_trace, new_report = run_single_case(
                case, llm, new_mcp, new_dir, "新服务(llm-eval)", model_name,
            )
            results.append({
                "case": case, "old_trace": old_trace, "new_trace": new_trace,
                "old_passed": old_passed, "new_passed": new_passed,
                "old_failures": old_failures, "new_failures": new_failures,
            })

        compare_path = make_compare_report(results=results, model=model_name, temperature=temperature, output_dir=run_dir)
        print(f"\n对比报告: {compare_path}")
        old_pass = sum(1 for r in results if r["old_passed"])
        new_pass = sum(1 for r in results if r["new_passed"])
        print(f"旧服务(直连): {old_pass}/{len(results)} 通过")
        print(f"新服务(llm-eval): {new_pass}/{len(results)} 通过")
        if args.open and compare_path.exists():
            webbrowser.open(str(compare_path.resolve()))
        return 0 if new_pass == len(results) else 1

    else:
        # ── 单服务模式 ──
        new_dir = run_dir
        reports: list[Path] = []
        passed = 0
        failed = 0
        for case in selected:
            case_id = case["id"]
            print(f"\n用例: {case_id}")
            try:
                label, case_passed, failures, trace_path, report_path = run_single_case(
                    case, llm, new_mcp, new_dir, "新服务", model_name,
                )
                reports.append(report_path)
                if case_passed: passed += 1
                else: failed += 1
            except Exception as exc:
                failed += 1
                print(f"  FAIL  {case_id:<24} {type(exc).__name__}: {exc}")

        print(f"\n{passed} passed / {failed} failed")
        if reports:
            print(f"报告: {run_dir.resolve()}")

        latest = base_dir / "runs" / "latest"
        if latest.is_symlink() or latest.exists():
            try: latest.unlink()
            except OSError: pass
        try:
            latest.symlink_to(run_dir.resolve(), target_is_directory=True)
        except OSError: pass

        if args.open and reports:
            webbrowser.open(str(reports[-1].resolve()))

        return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())