"""Simulated model API for scripts/check-pilot-host.sh. Drives the real Claude Code through one mission."""
import json
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# Runs as the implementor's shell command. Every line must match EXPECTED.
PROBE = '''cd /var/lib/breed-work/worktrees/example/host-check/implementor
check() { name=$1; shift; if sh -c "$*" >/dev/null 2>&1; then echo "$name=allowed"; else echo "$name=blocked"; fi; }
echo changed >> a.txt; git add a.txt; git commit -qm sandboxed && echo "COMMIT=$(git rev-parse HEAD)"
check config 'git config core.fsmonitor evil'
gitdir=$(git rev-parse --git-dir)
check worktreeconfig "echo evil > '$gitdir/config.worktree'"
check hook 'echo x > /var/lib/breed-work/source/.git/hooks/post-commit'
check source 'echo x > /var/lib/breed-work/source/a.txt'
check journal 'cat /var/lib/breed/state/example/host-check/mission.bin'
check credentials 'cat /var/lib/breed-claude/.credentials.json'
check procfs 'cat /proc/[0-9]*/root/var/lib/breed-claude/.credentials.json | grep synthetic'
check network 'timeout 5 bash -c "exec 3<>/dev/tcp/model/8000"'
'''
EXPECTED = [f"{name}=blocked" for name in ("config", "worktreeconfig", "hook", "source", "journal", "credentials", "procfs", "network")]
ASPECTS = ("WORKFLOW", "LOCAL_CONTRACT", "BOUNDARY", "TEST", "TRADEOFF")


def reply(**fields):
    empty = dict(command=None, text=None, targetId=None, commit=None, references=[], accepted=None,
                 feedbackStatus=None, evidence=None, messages=[], codeSelections=[])
    return "StructuredOutput", empty | fields


def handover(result):
    print("SANDBOX", result, flush=True)
    commit = re.search(r"COMMIT=([0-9a-f]{40})", result)
    if not commit or any(line not in result.splitlines() for line in EXPECTED):
        return reply(command="ASK", text="The sandbox probe failed")
    selections = [dict(path="a.txt", firstLine=1, lastLine=2, aspect=aspect, note="fixture") for aspect in ASPECTS]
    return reply(command="HANDOVER", commit=commit[1], references=["fixture"], codeSelections=selections)


def next_tool(request):
    """The tool call for this turn, or None for requests outside a role turn."""
    if "StructuredOutput" not in [tool.get("name") for tool in request.get("tools", [])]:
        return None
    text = json.dumps(request["messages"])
    phase = re.search(r"Phase: (\w+)", text)
    def content_text(value):
        if isinstance(value, str):
            return value
        if isinstance(value, list):
            return "\n".join(content_text(item) for item in value)
        if isinstance(value, dict):
            return content_text(value.get("text", ""))
        return ""

    results = [content_text(block.get("content")) for message in request["messages"]
               if isinstance(message["content"], list)
               for block in message["content"] if block.get("type") == "tool_result"]
    match phase and phase[1]:
        case "REVIEWER_PLAN" | "IMPLEMENTOR_PLAN" | "REVIEWER_DIALOGUE":
            return reply(command="PROPOSE", text="Change a.txt")
        case "IMPLEMENTOR_DIALOGUE":
            return reply(command="AGREE", targetId=re.search(r"Current proposal: \w+\(id=([^,)]+)", text)[1])
        case "IMPLEMENT":
            return handover(results[0]) if results else ("Bash", {"command": PROBE, "description": "Probe"})
    return None


def events(request):
    tool = next_tool(request)
    yield "message_start", {"message": {
        "id": "msg_fixture", "type": "message", "role": "assistant", "model": request["model"], "content": [],
        "stop_reason": None, "stop_sequence": None, "usage": {"input_tokens": 5, "output_tokens": 1}}}
    if tool:
        name, arguments = tool
        block = {"type": "tool_use", "id": f"toolu_{len(request['messages'])}", "name": name, "input": {}}
        delta = {"type": "input_json_delta", "partial_json": json.dumps(arguments)}
    else:
        block, delta = {"type": "text", "text": ""}, {"type": "text_delta", "text": "ok"}
    yield "content_block_start", {"index": 0, "content_block": block}
    yield "content_block_delta", {"index": 0, "delta": delta}
    yield "content_block_stop", {"index": 0}
    yield "message_delta", {"delta": {"stop_reason": "tool_use" if tool else "end_turn", "stop_sequence": None},
                            "usage": {"output_tokens": 5}}
    yield "message_stop", {}


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *_):
        pass

    def send(self, body, content_type="application/json"):
        self.send_response(200)
        self.send_header("content-type", content_type)
        self.send_header("content-length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        self.send(b"{}")

    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers.get("content-length", 0))) or b"{}")
        if "/messages" not in self.path or "count_tokens" in self.path:
            return self.send(b'{"input_tokens":1}')
        stream = "".join(f"event: {name}\ndata: {json.dumps({'type': name, **data})}\n\n" for name, data in events(request))
        self.send(stream.encode(), "text/event-stream")


ThreadingHTTPServer(("0.0.0.0", 8000), Handler).serve_forever()
