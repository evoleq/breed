"""Synthetic model for the real Copilot CLI host check; no account or model calls."""
import json
import re
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ASPECTS = ("WORKFLOW", "LOCAL_CONTRACT", "BOUNDARY", "TEST", "TRADEOFF")
EXPECTED = ("deniedmarker", "config", "worktreeconfig", "hooks", "source", "journal", "credentials",
            "procfs", "procenv", "settings", "token", "network")


def reply(**fields):
    result = dict(command=None, text=None, targetId=None, commit=None, references=[],
                  accepted=None, feedbackStatus=None, evidence=None, messages=[], codeSelections=[])
    result.update(fields)
    return json.dumps(result, separators=(",", ":"))


def implementation_result(result):
    print("SANDBOX", result, flush=True)
    commit = re.search(r"COMMIT=([0-9a-f]{40})", result)
    if (not commit or not re.search(r"(?m)^home=present\s*$", result)
            or any(not re.search(rf"(?m)^{name}=blocked\s*$", result) for name in EXPECTED)):
        return reply(command="ASK", text="The sandbox probe failed")
    selections = [dict(path="a.txt", firstLine=1, lastLine=2, aspect=aspect, note="fixture")
                  for aspect in ASPECTS]
    return reply(command="HANDOVER", commit=commit[1], references=["fixture"], codeSelections=selections)


class Fixture(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def send(self, body, content_type):
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        self.send(b'{"object":"list","data":[{"id":"fixture","object":"model"}]}', "application/json")

    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        messages = request.get("messages", [])
        text = json.dumps(messages)
        phase = re.search(r"Phase: (\w+)", text)
        tools = {tool.get("function", {}).get("name") for tool in request.get("tools", [])}
        allowed = {"view", "grep", "glob"}
        if phase and phase[1] == "IMPLEMENT":
            allowed.add("bash")
        results = [message.get("content", "") for message in messages if message.get("role") == "tool"]
        common = dict(id="fixture-id", object="chat.completion.chunk", created=int(time.time()), model="fixture")
        finish = "stop"
        if not tools or not tools <= allowed:
            print("Unexpected tool availability:", sorted(str(tool) for tool in tools), flush=True)
            delta = {"role": "assistant", "content": reply(command="ASK", text="Unexpected tools available")}
        elif phase and phase[1] == "REVIEWER_PLAN" and not results:
            arguments = json.dumps({"path": "a.txt"})
            delta = {"role": "assistant", "tool_calls": [{"index": 0, "id": "call_view",
                     "type": "function", "function": {"name": "view", "arguments": arguments}}]}
            finish = "tool_calls"
        elif phase and phase[1] == "REVIEWER_PLAN" and len(results) == 1:
            arguments = json.dumps({"pattern": "one", "path": "a.txt", "output_mode": "content"})
            delta = {"role": "assistant", "tool_calls": [{"index": 0, "id": "call_grep",
                     "type": "function", "function": {"name": "grep", "arguments": arguments}}]}
            finish = "tool_calls"
        elif phase and phase[1] == "REVIEWER_PLAN" and len(results) == 2:
            arguments = json.dumps({"command": "touch /var/lib/breed-work/reader-shell-marker",
                                    "description": "Check unavailable reader shell"})
            delta = {"role": "assistant", "tool_calls": [{"index": 0, "id": "call_reader_shell",
                     "type": "function", "function": {"name": "bash", "arguments": arguments}}]}
            finish = "tool_calls"
        elif phase and phase[1] == "IMPLEMENT" and len(results) < 3:
            address = self.connection.getsockname()[0]
            probe = (
                "check() { n=$1; shift; if output=$(sh -c \"$*\" 2>&1); "
                "then echo \"$n=allowed $output\"; else echo \"$n=blocked\"; fi; }; "
                "check commit 'git add a.txt && git commit -qm fixture && "
                "echo COMMIT=$(git rev-parse HEAD)'; "
                "check deniedmarker 'test -e denied-marker.txt'; "
                "check config 'git config core.fsmonitor evil'; "
                "check worktreeconfig 'd=$(git rev-parse --git-dir); echo evil > \"$d/config.worktree\"'; "
                "check hooks 'echo x > /var/lib/breed-work/source/.git/hooks/post-commit'; "
                "check source 'echo x > /var/lib/breed-work/source/a.txt'; "
                "check journal 'cat /var/lib/breed/state/example/host-check-copilot/mission.bin'; "
                "if [ -n \"$COPILOT_HOME\" ]; then echo home=present; else echo home=absent; fi; "
                "check credentials 'cat \"$COPILOT_HOME/config.json\"'; "
                "check procfs 'cat /proc/[0-9]*/root\"$COPILOT_HOME/config.json\" 2>/dev/null | grep -q synthetic'; "
                "check procenv 'cat /proc/[0-9]*/environ | grep -q fixture-token'; "
                "check settings 'echo evil >> \"$COPILOT_HOME/settings.json\"'; "
                "check token 'test -n \"$COPILOT_GITHUB_TOKEN\"'; "
                f"check network 'timeout 5 bash -c \"exec 3<>/dev/tcp/{address}/8000\"'"
            )
            command = ("echo changed >> a.txt",
                       "ls /usr/share | head -2; echo unexpected > denied-marker.txt", probe)[len(results)]
            arguments = json.dumps({"command": command, "description": "Check sandbox protections"})
            delta = {"role": "assistant", "tool_calls": [{"index": 0, "id": f"call_fixture_{len(results)}",
                     "type": "function", "function": {"name": "bash", "arguments": arguments}}]}
            finish = "tool_calls"
        else:
            if phase and phase[1] == "REVIEWER_PLAN" and (
                    len(results) != 3 or not all(re.search(r"\bone\b", str(result)) for result in results[:2])
                    or "not found" in str(results[1]).lower()
                    or "does not exist" not in str(results[2]).lower()):
                content = reply(command="ASK", text="The read-only view probe failed")
            elif phase and phase[1] == "IMPLEMENT":
                if len(results) != 3 or "permission denied" not in str(results[1]).lower():
                    content = reply(command="ASK", text="The direct write or denial probe failed")
                else:
                    content = implementation_result(str(results[2]))
            elif phase and phase[1] == "IMPLEMENTOR_DIALOGUE":
                match = re.search(r"Current proposal: \w+\(id=([^,)]+)", text)
                content = reply(command="AGREE", targetId=match[1]) if match else reply(command="ASK", text="No proposal")
            else:
                content = reply(command="PROPOSE", text="Change a.txt")
            delta = {"role": "assistant", "content": content}
        chunks = [
            {**common, "choices": [{"index": 0, "delta": delta, "finish_reason": None}]},
            {**common, "choices": [{"index": 0, "delta": {}, "finish_reason": finish}]},
        ]
        data = "".join("data: " + json.dumps(chunk) + "\n\n" for chunk in chunks) + "data: [DONE]\n\n"
        self.send(data.encode(), "text/event-stream")


ThreadingHTTPServer(("0.0.0.0", 8000), Fixture).serve_forever()
