"""TDD 用例生成：
1. 用畿智智能体会话发现真实数据（与新服务完全无关）
2. 解析 agent 回答提取项目名，生成纯自然语言 prompt
"""
import json, os, re, sys, yaml
from pathlib import Path
from agent_client import AgentClient

BASE = Path(__file__).resolve().parent

def load_env():
    for line in (BASE / ".env").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            k, v = line.split("=", 1)
            os.environ.setdefault(k.strip(), v.strip())

def extract_project_names(text: str) -> list[str]:
    """从 agent 回答中提取项目名。"""
    # 跳过已知的非项目名短语
    skip_words = {"工作项", "优先级", "组织架构", "流水线", "合并请求",
                  "这里先", "前几个", "我可以", "下面是", "列出来", "以下是",
                  "接下来", "第一步", "列几个", "项目列", "先列出", "一部分"}
    names = set()
    for m in re.finditer(r'[\u4e00-\u9fa5][\u4e00-\u9fa5\d\-\u3000]{3,40}', text):
        n = m.group().strip()
        if len(n) >= 4 and n not in skip_words and not any(w in n for w in skip_words):
            names.add(n)
    return list(names)[:5]

def main():
    load_env()
    token = os.environ["MCP_TOKEN"]
    base_url = os.environ.get("AGENT_API_URL", "https://portal-tiangong.tools.cmic.online/api/agent")
    model = os.environ.get("AGENT_MODEL", "moma-deepseek-v4.1-flash")

    agent = AgentClient(base_url=base_url, token=token, model=model)

    print("=== 用畿智智能体发现数据 ===")

    # 会话1: 查项目列表
    t1 = agent.send_message("我看下现在有哪些项目，列几个名字就行")
    projects = extract_project_names(t1.final_answer)
    print(f"  项目: {projects}")

    # 会话2: 用第一个项目查成员（顺便验证项目有数据）
    members = []
    if projects:
        t2 = agent.send_message(f"{projects[0]} 有哪些成员？")
        # 提取成员名
        members = re.findall(r'[\u4e00-\u9fa5]{2,4}(?=[:：\s]*[\(（])', t2.final_answer)
        if not members:
            members = re.findall(r'[\u4e00-\u9fa5]{2,4}', t2.final_answer)
            members = [m for m in members if m not in ("项目", "成员", "角色", "账号")][:5]
        print(f"  成员: {members}")

    # 生成用例
    p1 = projects[0] if projects else None
    p2 = projects[1] if len(projects) > 1 else None
    m1 = members[0] if members else None

    cases = []

    # 全局查询
    cases.append({
        "id": "global_priority",
        "prompt": "工作项的优先级有哪些可选？",
        "max_turns": 6, "expect": {"no_error": True},
    })
    cases.append({
        "id": "global_projects",
        "prompt": "我看下现在有哪些项目，列几个就行",
        "max_turns": 4, "expect": {"no_error": True},
    })

    if p1:
        cases.append({
            "id": "project_detail",
            "prompt": f"帮我查一下 {p1} 这个项目的详细信息",
            "max_turns": 6, "expect": {"no_error": True},
        })
        cases.append({
            "id": "project_members",
            "prompt": f"{p1} 有哪些成员？",
            "max_turns": 6, "expect": {"no_error": True},
        })
        cases.append({
            "id": "project_iterations",
            "prompt": f"{p1} 有哪些迭代？",
            "max_turns": 6, "expect": {"no_error": True},
        })
        cases.append({
            "id": "project_workitems",
            "prompt": f"看看 {p1} 有哪些工作项？前几个就行",
            "max_turns": 6, "expect": {"no_error": True},
        })
        cases.append({
            "id": "project_bug_status",
            "prompt": f"{p1} 项目的 Bug 可以选哪些状态？",
            "max_turns": 6, "expect": {"no_error": True},
        })
        cases.append({
            "id": "project_workitem_types",
            "prompt": f"{p1} 项目支持哪些工作项类型？",
            "max_turns": 6, "expect": {"no_error": True},
        })

    if p1 and p2:
        cases.append({
            "id": "cross_compare",
            "prompt": f"对比一下 {p1} 和 {p2}，哪个项目成员更多？",
            "max_turns": 8, "expect": {"no_error": True},
        })

    cases.append({
        "id": "fuzzy_which_project",
        "prompt": "帮我看看最近有哪些 Bug 还没解决",
        "max_turns": 4, "expect": {"no_error": True},
    })

    print(f"\n=== {len(cases)} 条用例（纯畿智发现，与新服务无关）===")
    for c in cases:
        print(f"  {c['id']}: {c['prompt'][:70]}")

    (BASE / "cases_tdd.yaml").write_text(
        "# TDD 用例 — 畿智智能体发现数据，纯自然语言（与新服务完全无关）\n\n"
        + yaml.dump({"cases": cases}, allow_unicode=True, default_flow_style=False, sort_keys=False),
        encoding="utf-8")
    print(f"\n已保存: cases_tdd.yaml")

if __name__ == "__main__":
    sys.exit(main())