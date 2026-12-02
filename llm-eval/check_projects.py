"""快速查看项目列表"""
import json
import os
from pathlib import Path

from mcp_client import McpClient


def load_env(path: Path) -> None:
    if not path.exists():
        return
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        os.environ.setdefault(key.strip(), value.strip())


load_env(Path(__file__).parent / ".env")
mcp = McpClient(url=os.environ.get("MCP_URL", "http://127.0.0.1:8082/mcp"),
                token=os.environ.get("MCP_TOKEN", ""))

for ps in [5, 20, 100]:
    r = mcp.call_tool("ipd_query", {"payload": {"scope": "project", "pageSize": ps, "pageNum": 1}})
    txt = r["content"][0]["text"]
    data = json.loads(txt)
    inner = data.get("data", data).get("data", data.get("data", {}))
    plist = inner.get("projectInfoList", inner.get("list", []))
    total = inner.get("total", len(plist))
    print(f"pageSize={ps}: total={total}, returned={len(plist)}")
    for p in plist:
        a = p.get("archive", "?")
        print(f"  [{a}] {p.get('name','?')} (id={p.get('projectNumId','?')})")