"""Check the read-only Breed MCP surface through its normal HTTP endpoint."""

import argparse
import json
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen


def post(url, method, params=None, *, notification=False, headers=None):
    message = {"jsonrpc": "2.0", "method": method}
    if not notification:
        message["id"] = 1
    if params is not None:
        message["params"] = params
    request = Request(url, json.dumps(message).encode(), {
        "Content-Type": "application/json",
        "Accept": "application/json, text/event-stream",
        **(headers or {}),
    })
    with urlopen(request, timeout=5) as response:
        body = response.read()
        return response.status, json.loads(body) if body else None


def initialize(url):
    params = {
        "protocolVersion": "2025-11-25",
        "clientInfo": {"name": "breed-integration-test", "version": "1"},
        "capabilities": {},
    }
    deadline = time.monotonic() + 30
    while True:
        try:
            status, response = post(url, "initialize", params)
            break
        except HTTPError:
            raise
        except (URLError, ConnectionError, TimeoutError):
            if time.monotonic() >= deadline:
                raise
            time.sleep(0.5)
    assert status == 200 and response["result"]["serverInfo"]["name"] == "breed", response
    version = response["result"]["protocolVersion"]
    headers = {"MCP-Protocol-Version": version}
    status, _ = post(url, "notifications/initialized", notification=True, headers=headers)
    assert status == 202, status
    return headers


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:8740/mcp")
    parser.add_argument("--project", default="breed-gradle-example")
    parser.add_argument("--mission", default="gradle-mcp-01")
    parser.add_argument("--revision", type=int, default=0)
    parser.add_argument("--phase", default="REVIEWER_PLAN")
    parser.add_argument("--next", default="STATUS")
    args = parser.parse_args()
    headers = initialize(args.url)

    _, response = post(args.url, "tools/list", headers=headers)
    tools = response["result"]["tools"]
    assert [tool["name"] for tool in tools] == ["breed_status"], tools
    assert tools[0]["annotations"]["readOnlyHint"] is True, tools

    params = {"name": "breed_status"}
    _, response = post(args.url, "tools/call", params, headers=headers)
    result = response["result"]
    state = result["structuredContent"]
    assert state == json.loads(result["content"][0]["text"]), result
    assert set(state) == {"project", "mission", "revision", "phase", "nextAction"}, state
    assert state["project"] == args.project and state["mission"] == args.mission, state
    assert state["revision"] == args.revision and state["phase"] == args.phase, state
    assert state["nextAction"]["kind"] == args.next, state

    _, response = post(args.url, "tools/call",
                       {**params, "arguments": {"unexpected": True}}, headers=headers)
    assert response["result"]["isError"] is True, response

    for header in ({"Origin": "https://example.invalid"}, {"Host": "example.invalid"}):
        try:
            post(args.url, "tools/list", headers={**headers, **header})
        except HTTPError as error:
            assert error.code == 403, error
        else:
            raise AssertionError(f"Unexpected acceptance of {header}")

    print(f"PASS MCP lifecycle, read-only tools, state and HTTP restrictions at revision {args.revision}")


if __name__ == "__main__":
    main()
