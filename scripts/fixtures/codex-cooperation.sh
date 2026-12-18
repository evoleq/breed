#!/bin/sh
set -eu

if [ "$1" = app-server ]; then
    read -r initialize
    printf '%s\n' '{"id":1,"result":{}}'
    read -r initialized
    read -r limits
    printf '%s\n' '{"id":2,"result":{"rateLimits":{"primary":{"usedPercent":35}}}}'
    exit 0
fi

case "$PWD" in
    */reviewer) role=REVIEWER ;;
    */implementor) role=IMPLEMENTOR ;;
    *) exit 1 ;;
esac
printf '%s\n' "$@" | grep -Fxq 'default_permissions="breed"'
printf '%s\n' "$@" | grep -Fxq 'permissions.breed.extends=":read-only"'
printf '%s\n' "$@" | grep -Fq '"/var/lib/breed/state/breed-gradle-example/gradle-mcp-01"="deny"'
printf '%s\n' "$@" | grep -Fq '"/var/lib/breed-codex/auth.json"="deny"'
task=$(cat)
printf '%s\n' "$task" | grep -qx "Role: $role"
case "$task" in
    *'Phase: REVIEWER_PLAN'*) command=PROPOSE; phase=REVIEWER_PLAN; message='Inspect the example' ;;
    *'Phase: IMPLEMENTOR_PLAN'*) command=PROPOSE; phase=IMPLEMENTOR_PLAN; message='Plan the example' ;;
    *'Phase: REVIEWER_DIALOGUE'*) command=ASK; phase=REVIEWER_DIALOGUE; message='Confirm the example scope' ;;
    *) exit 1 ;;
esac
printf '{"type":"thread.started","thread_id":"%s"}\n' "$phase"
printf '{"type":"item.completed","item":{"type":"agent_message","text":"{\\"command\\":\\"%s\\",\\"text\\":\\"%s\\",\\"messages\\":[],\\"codeSelections\\":[]}"}}\n' "$command" "$message"
printf '%s\n' '{"type":"turn.completed","usage":{"input_tokens":10,"output_tokens":5}}'
