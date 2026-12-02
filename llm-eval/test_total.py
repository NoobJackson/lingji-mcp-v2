"""测试 codebuild getProjectList 的 total 字段行为"""
import json, os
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

for ps, pn in [(5, 1), (10, 1), (50, 1), (100, 1), (100, 2), (100, 3)]:
    r = mcp.call_tool("ipd_query", {"payload": {"scope": "project", "pageSize": ps, "pageNum": pn}})
    txt = r["content"][0]["text"]
    data = json.loads(txt)
    inner = data.get("data", data).get("data", {})
    plist = inner.get("projectInfoList", [])
    total = inner.get("total", "?")
    print(f"pageSize={ps} pageNum={pn}: total={total}, returned={len(plist)}")