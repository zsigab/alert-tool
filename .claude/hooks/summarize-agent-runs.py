#!/usr/bin/env python3
"""Write one summary file for each finished milestone agent run.

Stop hook. It reads the subagent transcripts of all sessions of this project.
For each finished run of the developer, tester or reviewer agent, it writes
docs/milestones/mXX-runYY.md. XX is the milestone ID from the agent prompt.
YY is the run number in the milestone, in start-time order.

A run that has a file already is not written again. The script finds the
agent ID in the existing files, so the run numbers do not change when old
transcripts are deleted.

The script replaces the home path with "~", the user name with "<user>" and
the git e-mail address with "<email>".

The transcripts do not contain the text of the thinking blocks. The file
contains the prompt, the text notes of the agent, its tool calls, and its
final report.

Manual use: python3 .claude/hooks/summarize-agent-runs.py
"""
import getpass
import glob
import json
import os
import re
import subprocess
import sys
from datetime import datetime

AGENTS = {"developer", "tester", "reviewer"}
MILESTONE_RE = re.compile(r"\bM(\d+)\b")
FILE_RE = re.compile(r"^m(\d+)-run(\d+)\.md$")
ID_RE = re.compile(r"^\| Agent ID \| `([0-9a-f]+)` \|", re.M)
MAX_CMD_CHARS = 600
MAX_ERR_CHARS = 600


def project_dir():
    return os.environ.get("CLAUDE_PROJECT_DIR") or os.getcwd()


def transcripts_dir(hook_input):
    path = hook_input.get("transcript_path")
    if path:
        return os.path.dirname(path)
    encoded = re.sub(r"[^A-Za-z0-9]", "-", project_dir())
    return os.path.expanduser(os.path.join("~/.claude/projects", encoded))


def read_jsonl(path):
    rows = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line:
                try:
                    rows.append(json.loads(line))
                except json.JSONDecodeError:
                    pass
    return rows


def text_of(content):
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        return "\n".join(c.get("text", "") for c in content if isinstance(c, dict))
    return ""


def parse_time(ts):
    try:
        return datetime.fromisoformat(ts.replace("Z", "+00:00")).astimezone()
    except (AttributeError, ValueError):
        return None


def fmt_duration(seconds):
    seconds = int(seconds)
    return f"{seconds // 60} min {seconds % 60} s"


def fence(text, lang=""):
    ticks = "```"
    while ticks in text:
        ticks += "`"
    return f"{ticks}{lang}\n{text.rstrip()}\n{ticks}"


def shorten(text, limit):
    text = text.strip()
    if len(text) <= limit:
        return text
    return text[:limit].rstrip() + f"\n... ({len(text) - limit} more characters)"


def rel(path):
    root = project_dir().rstrip("/") + "/"
    return path[len(root):] if isinstance(path, str) and path.startswith(root) else path


def describe_tool(name, inp):
    """Return (one-line summary, optional detail block) for a tool call."""
    if name == "Bash":
        desc = inp.get("description") or "Run a command"
        return desc, fence(shorten(inp.get("command", ""), MAX_CMD_CHARS), "bash")
    if name in ("Read", "Edit", "Write", "NotebookEdit"):
        return f"`{rel(inp.get('file_path', ''))}`", None
    if name in ("Grep", "Glob"):
        where = rel(inp.get("path", "")) or "."
        return f"`{inp.get('pattern', '')}` in `{where}`", None
    return "", None


def load_run(jsonl_path):
    meta_path = jsonl_path[: -len(".jsonl")] + ".meta.json"
    if not os.path.exists(meta_path):
        return None
    with open(meta_path, encoding="utf-8") as f:
        meta = json.load(f)
    if meta.get("agentType") not in AGENTS or not meta.get("finished"):
        return None
    rows = read_jsonl(jsonl_path)
    if not rows:
        return None

    prompt = ""
    for r in rows:
        if r.get("type") == "user" and not r.get("isMeta"):
            prompt = text_of(r.get("message", {}).get("content"))
            if prompt:
                break
    match = MILESTONE_RE.search(prompt) or MILESTONE_RE.search(meta.get("description", ""))
    if not match:
        return None

    results = {}
    for r in rows:
        if r.get("type") != "user":
            continue
        content = r.get("message", {}).get("content")
        if isinstance(content, list):
            for c in content:
                if isinstance(c, dict) and c.get("type") == "tool_result":
                    results[c.get("tool_use_id")] = c

    log, tools, report = [], {}, ""
    output_tokens = 0
    times = [t for t in (parse_time(r.get("timestamp")) for r in rows) if t]
    for r in rows:
        if r.get("type") != "assistant":
            continue
        msg = r.get("message", {})
        output_tokens += (msg.get("usage") or {}).get("output_tokens", 0) or 0
        stamp = parse_time(r.get("timestamp"))
        clock = stamp.strftime("%H:%M:%S") if stamp else "--:--:--"
        for c in msg.get("content") or []:
            if c.get("type") == "text" and c.get("text", "").strip():
                report = c["text"]
                log.append(f"**{clock} Note:** {c['text'].strip()}")
            elif c.get("type") == "thinking" and c.get("thinking", "").strip():
                log.append(f"**{clock} Thinking:**\n\n> " + c["thinking"].strip().replace("\n", "\n> "))
            elif c.get("type") == "tool_use":
                name, inp = c.get("name", "?"), c.get("input") or {}
                if name == "SubagentHandback":
                    report = inp.get("message", "") or report
                    continue
                tools[name] = tools.get(name, 0) + 1
                summary, detail = describe_tool(name, inp)
                res = results.get(c.get("id"), {})
                failed = res.get("is_error") is True
                line = f"- {clock} **{name}**" + (f": {summary}" if summary else "")
                if failed:
                    line += " (FAILED)"
                entry = [line]
                if detail:
                    entry.append("\n  <details><summary>Command</summary>\n\n" + detail + "\n\n  </details>")
                if failed:
                    err = shorten(text_of(res.get("content")), MAX_ERR_CHARS)
                    entry.append("\n  <details><summary>Error</summary>\n\n" + fence(err) + "\n\n  </details>")
                log.append("\n".join(entry))

    verdict = ""
    m = re.search(r"RESULT:\s*\**\s*([A-Z][A-Z ]+[A-Z])", report)
    if m:
        verdict = m.group(1)

    return {
        "id": meta.get("agentId") or os.path.basename(jsonl_path)[len("agent-"):-len(".jsonl")],
        "milestone": int(match.group(1)),
        "agent": meta["agentType"],
        "description": meta.get("description", ""),
        "model": meta.get("model", ""),
        "session": os.path.basename(os.path.dirname(os.path.dirname(jsonl_path))),
        "start": min(times) if times else None,
        "end": max(times) if times else None,
        "prompt": prompt,
        "log": log,
        "tools": tools,
        "output_tokens": output_tokens,
        "report": report,
        "verdict": verdict,
    }


def render(run, number):
    title = f"M{run['milestone']} run {number:02d}: {run['agent']}"
    start, end = run["start"], run["end"]
    tools = ", ".join(f"{k} {v}" for k, v in sorted(run["tools"].items(), key=lambda kv: -kv[1]))
    rows = [
        ("Agent", run["agent"]),
        ("Task", run["description"]),
        ("Result", run["verdict"] or "see the final report"),
        ("Model", run["model"]),
        ("Agent ID", f"`{run['id']}`"),
        ("Session", f"`{run['session']}`"),
        ("Start", start.strftime("%Y-%m-%d %H:%M:%S %Z") if start else "unknown"),
        ("End", end.strftime("%Y-%m-%d %H:%M:%S %Z") if end else "unknown"),
        ("Duration", fmt_duration((end - start).total_seconds()) if start and end else "unknown"),
        ("Tool calls", f"{sum(run['tools'].values())} ({tools})" if tools else "0"),
        ("Output tokens", str(run["output_tokens"])),
    ]
    parts = [f"# {title}", "", "Generated by `.claude/hooks/summarize-agent-runs.py`. Do not edit.", "",
             "| Field | Value |", "|---|---|"]
    parts += [f"| {k} | {v} |" for k, v in rows]
    # Move the report headings one level down, below "## Final report".
    report = re.sub(r"^(#{1,5}) ", r"#\1 ", run["report"].strip(), flags=re.M)
    parts += ["", "## Final report", "", report or "(no report)", "",
              "## Prompt from the orchestrator", "", fence(run["prompt"]), "",
              "## Work log", "",
              "The text notes and the tool calls of the agent, in time order. "
              "The transcript does not keep the text of the thinking blocks.", ""]
    parts += [entry + "\n" for entry in run["log"]] or ["(empty)"]
    return "\n".join(parts).rstrip() + "\n"


def redactions():
    """Return (pattern, replacement) pairs that hide personal data.

    The files go to GitHub. They must not show the home path, the user name
    or the git e-mail address.
    """
    home = os.path.expanduser("~").rstrip("/")
    pairs = [
        (re.escape(home), "~"),
        (re.escape(re.sub(r"[^A-Za-z0-9]", "-", home)), "~"),
    ]
    try:
        email = subprocess.run(["git", "config", "user.email"], capture_output=True,
                               text=True, cwd=project_dir(), timeout=5).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        email = ""
    if email:
        pairs.append((re.escape(email), "<email>"))
    user = getpass.getuser()
    if user:
        pairs.append((r"\b" + re.escape(user) + r"\b", "<user>"))
    return [(re.compile(p), r) for p, r in pairs]


def redact(text, pairs):
    for pattern, replacement in pairs:
        text = pattern.sub(replacement, text)
    return text


def main():
    try:
        hook_input = json.load(sys.stdin) if not sys.stdin.isatty() else {}
    except json.JSONDecodeError:
        hook_input = {}
    src = transcripts_dir(hook_input)
    out_dir = os.path.join(project_dir(), "docs", "milestones")

    known, last_number = set(), {}
    if os.path.isdir(out_dir):
        for name in os.listdir(out_dir):
            m = FILE_RE.match(name)
            if not m:
                continue
            ms, num = int(m.group(1)), int(m.group(2))
            last_number[ms] = max(last_number.get(ms, 0), num)
            with open(os.path.join(out_dir, name), encoding="utf-8") as f:
                idm = ID_RE.search(f.read())
            if idm:
                known.add(idm.group(1))

    runs = []
    for path in glob.glob(os.path.join(src, "*", "subagents", "agent-*.jsonl")):
        agent_id = os.path.basename(path)[len("agent-"):-len(".jsonl")]
        if agent_id in known:
            continue
        try:
            run = load_run(path)
        except (OSError, ValueError) as e:
            print(f"summarize-agent-runs: skip {path}: {e}", file=sys.stderr)
            continue
        if run:
            runs.append(run)

    pairs = redactions()
    written = []
    min_time = datetime.fromtimestamp(0).astimezone()
    for run in sorted(runs, key=lambda r: (r["milestone"], r["start"] or min_time)):
        ms = run["milestone"]
        number = last_number.get(ms, 0) + 1
        last_number[ms] = number
        os.makedirs(out_dir, exist_ok=True)
        name = f"m{ms:02d}-run{number:02d}.md"
        with open(os.path.join(out_dir, name), "w", encoding="utf-8") as f:
            f.write(redact(render(run, number), pairs))
        written.append(name)

    if written:
        print(json.dumps({"systemMessage": "Agent run summaries written: " + ", ".join(written)}))


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # A hook failure must not block the session.
        print(f"summarize-agent-runs: {e}", file=sys.stderr)
    sys.exit(0)
