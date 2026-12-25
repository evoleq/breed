#!/bin/sh
# Stands in for the Claude CLI in the pilot container. Makes no model call.
set -eu

case "$PWD" in
    */reviewer) role=REVIEWER ;;
    */implementor) role=IMPLEMENTOR ;;
    *) exit 1 ;;
esac
test "$CLAUDE_CONFIG_DIR" = /var/lib/breed-claude
test -z "${CODEX_HOME:-}${ANTHROPIC_API_KEY:-}"
printf '%s\n' "$@" | grep -Fxq dontAsk
printf '%s\n' "$@" | grep -Fxq 'Bash,Read,Grep,Glob'
printf '%s\n' "$@" | grep -Fq '"Read(//var/lib/breed/state/breed-gradle-example/gradle-mcp-01/**)"'
printf '%s\n' "$@" | grep -Fq '"Read(//var/lib/breed-claude/.credentials.json)"'
if printf '%s\n' "$@" | grep -Fxq -- --allowedTools; then exit 1; fi
task=$(cat)
printf '%s\n' "$task" | grep -qx "Role: $role"
case "$task" in
    *'Phase: REVIEWER_PLAN'*) command=PROPOSE; phase=REVIEWER_PLAN; message='Inspect the example' ;;
    *'Phase: IMPLEMENTOR_PLAN'*) command=PROPOSE; phase=IMPLEMENTOR_PLAN; message='Plan the example' ;;
    *'Phase: REVIEWER_DIALOGUE'*) command=ASK; phase=REVIEWER_DIALOGUE; message='Confirm the example scope' ;;
    *) exit 1 ;;
esac
printf '{"type":"result","subtype":"success","is_error":false,"session_id":"%s",' "$phase"
printf '"structured_output":{"command":"%s","text":"%s","messages":[],"codeSelections":[]},' "$command" "$message"
printf '"modelUsage":{"fixture":{"inputTokens":10,"outputTokens":5,"cacheReadInputTokens":0,"cacheCreationInputTokens":0}}}\n'
