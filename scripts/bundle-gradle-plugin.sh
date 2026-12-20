#!/usr/bin/env bash
# Run from the checkout root after publishing to the local centralStaging repository.
set -euo pipefail
umask 077
version=${1:?Supply the staged version}
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-alpha\.[0-9]+)?$ ]]
: "${CENTRAL_SIGNING_KEY:?Set the armored Central signing key}"
: "${CENTRAL_SIGNING_PASSWORD?Set the Central signing password}"
export -n CENTRAL_SIGNING_KEY CENTRAL_SIGNING_PASSWORD

stage="$PWD/gradle-plugin/build/central-staging"
bundle="$PWD/gradle-plugin/build/breed-$version.zip"
work=$(mktemp -d)
trap 'rm -r -- "$work"' EXIT
export GNUPGHOME="$work/gnupg"
mkdir "$GNUPGHOME" "$work/repo"
printf '%s\n' "$CENTRAL_SIGNING_KEY" | gpg --batch --import
unset CENTRAL_SIGNING_KEY

plugin=org.evoleq.bees.n.drones.gradle.plugin
marker="org/evoleq/bees/n/drones/$plugin/$version/$plugin-$version.pom"
impl="org/evoleq/breed/bees-n-drones/$version/bees-n-drones-$version"
cd "$work/repo"
for file in "$marker" "$impl".{pom,jar,module} "$impl"-{sources,javadoc}.jar; do
    test -s "$stage/$file"
    mkdir -p "$(dirname "$file")"
    cp "$stage/$file" "$file"
    for algo in md5 sha1 sha256 sha512; do
        "${algo}sum" "$file" | cut -d' ' -f1 > "$file.$algo"
    done
    printf '%s\n' "$CENTRAL_SIGNING_PASSWORD" |
        gpg --batch --pinentry-mode loopback --passphrase-fd 0 --armor --detach-sign "$file"
    gpg --batch --verify "$file.asc" "$file"
done
zip -qr "$work/bundle.zip" org
unzip -tq "$work/bundle.zip"
mv "$work/bundle.zip" "$bundle"
sha256sum "$bundle"
