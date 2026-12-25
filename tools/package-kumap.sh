#!/usr/bin/env bash
# Usage: ./tools/package-kumap.sh 2 1.0.1
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ $# != 2 || ! $1 =~ ^[1-9][0-9]{0,9}$ || ! $2 =~ ^[0-9][a-zA-Z0-9._-]*$ ]]; then
    echo "Usage: $0 VERSION_CODE VERSION_NAME" >&2
    exit 2
fi
export FGA_VERSION_CODE=$1 FGA_VERSION_NAME=$2
export ANDROID_HOME=${ANDROID_HOME:-"$HOME/Android/Sdk"}
tools="$ANDROID_HOME/build-tools/36.0.0"
keys="$HOME/.config/fga-release"
out="$HOME/FGA-releases/v$2"
name="FGA-Kumap-$2"
if [[ ! -r "$keys/kumap.p12" || ! -r "$keys/password" ]]; then
    echo "Restore kumap.p12 and password in $keys before signing." >&2
    exit 1
fi
if [[ -e "$out" ]]; then
    echo "Release directory already exists: $out" >&2
    exit 1
fi

# Snapshot the working tree without staging anything in the user's index.
mkdir -p "$HOME/FGA-releases"
tmp=$(mktemp -d "$HOME/FGA-releases/.build-XXXXXXXX")
trap 'rm -r -- "$tmp"' EXIT
index_tree=$(git write-tree)
tree=$(
    set -e
    export GIT_INDEX_FILE="$tmp/index"
    git read-tree "$index_tree"
    git add -u
    git add -- tools/package-kumap.sh app/src/kumap/res/values/strings.xml
    if [[ -n $(git ls-files --others --exclude-standard) ]]; then
        echo "Review untracked files and stage any new source files before packaging." >&2
        git ls-files --others --exclude-standard >&2
        exit 1
    fi
    if git ls-files | grep -E '(^|/)(password|local\.properties|serviceaccount\.json)$|\.(p12|jks|keystore)$' | grep -vx 'app/fgadebug.keystore'; then
        echo "Remove private signing files or local settings from the source snapshot." >&2
        exit 1
    fi
    git write-tree
)
mkdir "$tmp/output"
git archive --prefix="$name/" --format=zip -o "$tmp/output/$name-source.zip" "$tree"
git archive --prefix="$name/" --format=tar.gz -o "$tmp/output/$name-source.tar.gz" "$tree"
tar -xzf "$tmp/output/$name-source.tar.gz" -C "$tmp"
cd "$tmp/$name"
./gradlew -Dorg.gradle.jvmargs="-Xmx4g -XX:MaxMetaspaceSize=1g -XX:+UseParallelGC" \
    :scripts:test spotlessCheck :app:assembleKumap

apk="$tmp/output/$name.apk"
"$tools/apksigner" sign --ks "$keys/kumap.p12" --ks-key-alias kumap \
    --ks-pass "file:$keys/password" --v4-signing-enabled false \
    --out "$apk" app/build/outputs/apk/kumap/app-kumap-unsigned.apk
"$tools/apksigner" verify --verbose --print-certs "$apk"
mkdir -p "$HOME/.local/state/fga-release"
cp app/build/outputs/mapping/kumap/mapping.txt "$HOME/.local/state/fga-release/$name-mapping.txt"
python3 -m zipfile -c "$tmp/output/$name-apk.zip" "$apk" LICENSE
cd "$tmp/output"
sha256sum *.apk *.zip *.tar.gz > SHA256SUMS
mv -T "$tmp/output" "$out"
echo "Release files: $out"
