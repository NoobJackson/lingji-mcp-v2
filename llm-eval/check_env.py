# -*- coding: utf-8 -*-
"""临时脚本：检查 VM 本地 MCP 服务状态 + token 有效性（用完删）。"""
import json
import sys
import urllib.request
import urllib.error
from pathlib import Path

BASE = Path(__file__).resolve().parent
URL = "http://127.0.0.1:8082/mcp"

token = ""
env = BASE / ".env"
if env.exists():
    for line in env.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line.startswith("MCP_TOKEN="):
            token = line.split("=", 1)[1].strip()


def rpc(method, params, token_value):
    payload = json.dumps({"jsonrpc": "2.0", "id": 1, "method": method, "params": params}).encode()
    req = urllib.request.Request(URL, data=payload, method="POST")
    req.add_header("Content-Type", "application/json")
    req.add_header("Accept", "application/json, text/event-stream")
    if token_value:
        req.add_header("Authorization", "Bearer " + token_value)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return resp.status, resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")
    except Exception as e:
        return None, f"{type(e).__name__}: {e}"


status, body = rpc("tools/list", {}, token)
print("tools/list http:", status)
if status == 200:
    # SSE 或纯 JSON 都可能，找 data: 行
    names = []
    for line in body.splitlines():
        if line.startswith("data:"):
            d = json.loads(line[5:])
            names = [t["name"] for t in d.get("result", {}).get("tools", [])]
            break
    print("tools:", names)
else:
    print("body:", body[:200])

# 无 token 的对照（预期 401）
s2, _ = rpc("tools/list", {}, "")
print("no-token http:", s2, "(预期 401)")
sys.exit(0 if status == 200 else 1)
