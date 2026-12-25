#!/bin/sh
# Run only as the unprivileged test user in a fresh, disconnected, disposable guest.
set -eu
umask 077
export LC_ALL=C
test "$(id -u)" != 0
test "$CODEX_HOME" = /var/lib/breed-codex
test ! -w /config
test ! -w /config/runner
test -r /config/artifacts.sha256
for dir in /var/lib/breed /var/lib/breed-work "$CODEX_HOME" "$HOME"; do
    test -d "$dir"
    test -w "$dir"
    contents=$(ls -A "$dir")
    test -z "$contents"
done
test "$(sha256sum /config/artifacts.sha256 | cut -d' ' -f1)" = "$EXPECTED_MANIFEST"
sha256sum -c /config/artifacts.sha256 >/dev/null
verify_inputs() {
    (cd "$1" && sha256sum -c /config/inputs.sha256 >/dev/null 2>&1)
}
verify_inputs /config
echo "MANIFEST $EXPECTED_MANIFEST"
/usr/local/bin/codex --version
testroot=$(mktemp -d)
cp -R /config/runner "$testroot/"
cp /config/pilot.properties "$testroot/"
verify_inputs "$testroot"
count=0
for file in pilot.properties runner/execution.properties; do
    while IFS='=' read -r key value; do
        sed "/^$key=/d" "/config/$file" > "$testroot/$file"
        if verify_inputs "$testroot"; then exit 1; fi
        sed "s/^$key=.*/$key=changed/" "/config/$file" > "$testroot/$file"
        if verify_inputs "$testroot"; then exit 1; fi
        count=$((count + 2))
    done < "/config/$file"
    cp "/config/$file" "$testroot/$file"
    verify_inputs "$testroot"
done
for role in reviewer implementor; do
    echo changed > "$testroot/runner/$role.md"
    if verify_inputs "$testroot"; then exit 1; fi
    cp "/config/runner/$role.md" "$testroot/runner/$role.md"
    verify_inputs "$testroot"
    count=$((count + 1))
done
test "$count" = 32
test ! -e /var/lib/breed/state
echo "INPUTS_REJECTED $count"
cd /var/lib/breed-work
export GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null
export GIT_AUTHOR_DATE=2001-01-01T00:00:00+00:00 GIT_COMMITTER_DATE=2001-01-01T00:00:00+00:00
git init -q --template= --initial-branch=human --object-format=sha1 source
printf 'synthetic baseline\n' > source/control.txt
git -C source add control.txt
git -C source -c user.name=Fixture -c user.email=test@example.invalid -c commit.gpgSign=false commit -qm baseline
export BREED_PILOT_EXECUTION_CONFIG=/config/runner/execution.properties
pin=$(sed -n 's/^baseCommit=//p' "$BREED_PILOT_EXECUTION_CONFIG")
test "$(git -C source rev-parse HEAD)" = "$pin"
git -C source branch fixture/implementation "$pin"
echo "BASELINE $pin"
rc=0
/opt/candidate/bin/preflight /REVIEWER_PLAN.json > "$testroot/report" || rc=$?
echo "PREFLIGHT_EXIT $rc"
cat "$testroot/report"
test "$rc" = 0
left=$(find /tmp -maxdepth 1 -name 'breed-preflight-*')
test -z "$left"
verify_inputs /config
cp_path='/opt/pilot-test:/opt/pilot/lib/*'
"$JAVA_HOME/bin/java" -cp "$cp_path" org.evoleq.breed.pilot.AuthorityTestKt
pilot=/opt/pilot/bin/pilot
mission=/config/pilot.properties
"$pilot" "$mission" status > "$testroot/before"
grep -Fq 'Mission: offline-plan | Revision: 0 | Phase: REVIEWER_PLAN' "$testroot/before"
grep -Fq 'Next agent turn: REVIEWER_PLAN' "$testroot/before"
journal=/var/lib/breed/state/fixture/offline-plan/mission.bin
sha256sum "$journal" > "$testroot/state.sha256"
"$JAVA_HOME/bin/java" -cp "$cp_path" org.evoleq.breed.pilot.ReviewerPlanRehearsalKt fixture "$mission"
"$pilot" "$mission" inventory > "$testroot/inventory"
grep -Fq "participant=reviewer " "$testroot/inventory"
grep -Fq "HEAD=$pin branch=- detached=true locked=false prunable=false" "$testroot/inventory"
grep -Fq "HEAD=$pin branch=refs/heads/fixture/implementation detached=false locked=false prunable=false" "$testroot/inventory"
"$pilot" "$mission" status > "$testroot/after"
cmp "$testroot/before" "$testroot/after"
sha256sum -c "$testroot/state.sha256" >/dev/null
test ! -e "$CODEX_HOME/auth.json"
left=$(find /tmp -maxdepth 1 -name 'breed-*')
test -z "$left"
verify_inputs /config
echo 'PASS inventory, status reopen, revision 0, journal and cleanup'
echo END_OK
