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
                token=os.environ.get("MCP_TOKEN", ""), timeout=120)

r = mcp.call_tool("ipd_query", {"payload": {"scope": "project", "pageSize": 20, "pageNum": 1}})
txt = r["content"][0]["text"]
data = json.loads(txt)
inner = data.get("data", data).get("data", {})
total = inner.get("total")
has_more = inner.get("hasMore")
count = inner.get("returnedCount")
hint = inner.get("totalHint")
plist = inner.get("projectInfoList", [])
print(f"total={total} hasMore={has_more} returnedCount={count} actual_items={len(plist)}")
print(f"totalHint={hint}")