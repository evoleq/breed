#!/bin/sh
# A long-lived test command with a descendant. No agent or provider call.
set -eu
test "$(id -u)" != 0
grep -Eq '^0::/breed-(deadline|cancel)$' /proc/self/cgroup
cd /var/lib/breed-work
exec /usr/local/bin/codex -c 'default_permissions="breed"' -c 'permissions.breed.extends=":read-only"' \
  sandbox -P breed -C "$PWD" -- /bin/sh -c 'sleep 60 & echo READY; wait'
