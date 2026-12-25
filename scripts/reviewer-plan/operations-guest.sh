#!/bin/sh
set -eu
export PATH=/bin:/usr/bin
# Source this file only from the disposable guest's PID 1 after mounting its test disk.
test "$$" -eq 1
test "$(id -u)" -eq 0
test "$BREED_TEST_GUEST" = offline-plan
test "$TEST_UID" -gt 0
test "$TEST_GID" -gt 0
grep -q '^project=fixture$' /config/pilot.properties
grep -q '^mission=offline-plan$' /config/pilot.properties
grep -q '^runtimeDirectory=/var/lib/breed/state/fixture/offline-plan$' /config/pilot.properties
test "$(sha256sum /config/artifacts.sha256 | cut -d' ' -f1)" = "$EXPECTED_MANIFEST"
sha256sum -c /config/artifacts.sha256 >/dev/null
(cd /config && sha256sum -c inputs.sha256 >/dev/null)
echo "OPERATIONS_MANIFEST $EXPECTED_MANIFEST"
cg=/sys/fs/cgroup
echo '+cpu +memory +pids' > "$cg/cgroup.subtree_control"
for group in operations cancel deadline; do
  dir="$cg/breed-$group"
  mkdir "$dir"
  echo '100000 100000' > "$dir/cpu.max"
  echo 1073741824 > "$dir/memory.max"
  echo 256 > "$dir/pids.max"
  echo 0 > "$dir/memory.swap.max"
done
isolated() {
  group=$1
  shift
  echo 0 > "$cg/breed-$group/cgroup.procs"
  exec /usr/bin/setpriv --reuid="$TEST_UID" --regid="$TEST_GID" --clear-groups \
    --bounding-set=-all --no-new-privs /usr/bin/env -i PATH=/usr/local/bin:/usr/bin:/bin \
    HOME=/home/breed CODEX_HOME=/var/lib/breed-codex JAVA_HOME="$JAVA_HOME" LC_ALL=C \
    EXPECTED_MANIFEST="$EXPECTED_MANIFEST" /bin/sh "$@"
}
if [ ! -e /var/lib/breed/state ]; then
  /bin/sh /peer &
  (isolated operations /runprobe)
  mode=first
else
  mode=reopen
fi
echo MODE=$mode
(isolated operations /opt/journal-test.sh "$mode")
for group in cancel deadline; do
  dir="$cg/breed-$group"
  isolated "$group" /opt/limit-subject.sh >"/tmp/$group.log" 2>&1 &
  child=$!
  for t in $(seq 1 80); do
    if grep -q '^READY' "/tmp/$group.log"; then break; fi
    sleep 0.1
  done
  grep -q '^READY' "/tmp/$group.log" || { head "/tmp/$group.log"; exit 1; }
  if [ "$group" = deadline ]; then sleep 2; fi
  grep -q '^populated 1' "$dir/cgroup.events"
  test "$(wc -l < "$dir/cgroup.procs")" -gt 2
  echo 1 > "$dir/cgroup.kill"
  rc=0
  wait "$child" || rc=$?
  test "$rc" -eq 137
  for t in $(seq 1 20); do
    if grep -q '^populated 0' "$dir/cgroup.events"; then break; fi
    sleep 0.1
  done
  grep -q '^populated 0' "$dir/cgroup.events"
  echo "CONTAINED $group rc=$rc"
done
dir="$cg/breed-operations"
for file in cpu.max memory.max memory.swap.max pids.max memory.peak pids.peak; do
  if test -r "$dir/$file"; then echo "$file=$(cat "$dir/$file")"; fi
done
grep '^oom_kill 0' "$dir/memory.events"
grep '^max 0' "$dir/pids.events"
grep '^populated 0' "$dir/cgroup.events"
sync
umount /var/lib/breed
echo OPERATIONS_OK
