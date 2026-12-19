#!/bin/sh
# Exercise the installed status service on the disposable fixture only.
set -eu
umask 077
case "$1" in first|reopen) ;; *) exit 2 ;; esac
grep -q '^0::/breed-operations$' /proc/self/cgroup
test "$(sha256sum /config/artifacts.sha256 | cut -d' ' -f1)" = "$EXPECTED_MANIFEST"
(cd /config && sha256sum -c inputs.sha256 >/dev/null)
test "$(id -u)" != 0
cat /proc/self/cgroup
grep -q '^project=fixture$' /config/pilot.properties
grep -q '^mission=offline-plan$' /config/pilot.properties
export BREED_PILOT_EXECUTION_CONFIG=/config/runner/execution.properties
file=/var/lib/breed/state/fixture/offline-plan/mission.bin
test -s "$file"
cd /var/lib/breed-work
/opt/mcp/bin/mcp /config/pilot.properties >/tmp/mcp.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; wait "$pid" || true' EXIT
post(){
  curl -fsS --noproxy '*' --max-time 4 -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' -H 'MCP-Protocol-Version: 2025-11-25' --data "$1" http://127.0.0.1:8740/mcp
}
for t in $(seq 1 60); do
 if post '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"offline-check","version":"1"}}}' >/tmp/init.json 2>/tmp/curl.log; then break; fi
 sleep 0.2
done
grep -q 'serverInfo' /tmp/init.json || { cat /tmp/curl.log; tail /tmp/mcp.log; exit 1; }
post '{"jsonrpc":"2.0","method":"notifications/initialized"}'
echo "MCP_TOOLS $(post '{"jsonrpc":"2.0","id":2,"method":"tools/list"}')"
check_state(){
  data=$(post '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"breed_status"}}')
  echo "MCP_STATE $data"
  echo "$data" | grep -Eq '"revision":'"$1"'[,}]'
  /opt/pilot/bin/pilot /config/pilot.properties status >/tmp/pilot-status
  grep -F "Mission: offline-plan | Revision: $1 | Phase: REVIEWER_PLAN" /tmp/pilot-status
}
if [ "$1" = first ]; then
  check_state 0
  /opt/pilot/bin/pilot /config/pilot.properties feedback fixture-check OBSERVATION REVIEWER INITIAL_GATE 'synthetic continuity check' >/tmp/feedback
else
  test "$(sha256sum "$file" | cut -d' ' -f1)" = "$(cat /var/lib/breed/reopen.sha256)"
fi
check_state 1
sha256sum "$file" | cut -d' ' -f1 > /var/lib/breed/reopen.sha256
echo "JOURNAL $(cut -d' ' -f1 /var/lib/breed/reopen.sha256)"
echo "MCP_OK"
