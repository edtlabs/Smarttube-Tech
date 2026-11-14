#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

UPSTREAM_REMOTE="${ST_UPSTREAM_REMOTE:-origin}"
PUSH_REMOTE="${ST_PUSH_REMOTE:-gitea}"
OUTPUT_DIR="${ST_APK_DIR:-$HOME/Pictures/Screenshots}"
DO_APPLY=0
DO_PUSH=0
FORCE=0
WORKROOT=""

usage() {
    cat <<'EOF'
Usage: tools/upstream-sync.sh [options]

Detect the newest numeric upstream tag, merge it into a disposable worktree,
build the Tech APK, and optionally commit the clean merge on a new branch.

Options:
  --check             Test only; do not create a branch or commit (default).
  --apply             After a successful test build, create mod-<version> and
                      commit the merge locally.
  --push              With --apply, push the new branch to ST_PUSH_REMOTE.
  --force             Rebuild even when HEAD is already at the newest tag.
  --output-dir DIR    Where to write the APK and build/merge logs.
  -h, --help          Show this help.

The script never installs an APK, touches Kodi, or pushes unless --push is set.

Environment:
  ST_UPSTREAM_REMOTE  Upstream git remote (default: origin)
  ST_PUSH_REMOTE      Fork remote for --push (default: gitea)
  ST_APK_DIR          Output directory (default: ~/Pictures/Screenshots)
  JAVA_HOME           JDK 17 (falls back to /usr/lib/jvm/java-17-openjdk-amd64)
  ANDROID_SDK_ROOT    Android SDK (falls back to local.properties sdk.dir)
  ST_DEBUG_KEYSTORE   Signing keystore (default: ~/.android/debug.keystore)
  ST_DEBUG_KEY_ALIAS  Key alias (default: androiddebugkey)
  ST_DEBUG_KEY_PASS   Debug keystore password (default: android)
EOF
}

log() { printf '==> %s\n' "$*"; }
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }

cleanup() {
    cd "$REPO_ROOT" 2>/dev/null || true
    if [ -n "$WORKROOT" ] && [ -d "$WORKROOT" ]; then
        rm -rf "$WORKROOT"
    fi
    git worktree prune >/dev/null 2>&1 || true
}
trap cleanup EXIT

while [ "$#" -gt 0 ]; do
    case "$1" in
        --check)
            DO_APPLY=0
            ;;
        --apply)
            DO_APPLY=1
            ;;
        --push)
            DO_PUSH=1
            ;;
        --force)
            FORCE=1
            ;;
        --output-dir)
            [ "$#" -ge 2 ] || die "--output-dir needs a path"
            OUTPUT_DIR="$2"
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            die "unknown argument: $1"
            ;;
    esac
    shift
done

[ "$DO_PUSH" = 1 ] && [ "$DO_APPLY" != 1 ] && die "--push requires --apply"
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || die "not a git worktree"

log "Fetching $UPSTREAM_REMOTE tags"
git fetch "$UPSTREAM_REMOTE" --tags --prune
UPSTREAM_REF="$UPSTREAM_REMOTE/master"
git rev-parse --verify "$UPSTREAM_REF" >/dev/null 2>&1 || die "missing $UPSTREAM_REF"

LATEST="$(git tag --list --merged "$UPSTREAM_REF" | grep -E '^[0-9]+(\.[0-9]+)+$' | sort -V | tail -1 || true)"
[ -n "$LATEST" ] || die "no numeric upstream release tags found"

CURRENT="$(git describe --tags --abbrev=0 HEAD 2>/dev/null || true)"
if ! [[ "$CURRENT" =~ ^[0-9]+(\.[0-9]+)+$ ]]; then
    CURRENT="0.0"
fi

log "Current base: $CURRENT"
log "Newest upstream: $LATEST"

if [ "$CURRENT" = "$LATEST" ] && [ "$FORCE" != 1 ]; then
    log "Already at the newest numeric tag; nothing to test."
    exit 0
fi
if [ "$(printf '%s\n%s\n' "$CURRENT" "$LATEST" | sort -V | tail -1)" = "$CURRENT" ] && [ "$FORCE" != 1 ]; then
    log "Current base is newer than the newest upstream tag; nothing to test."
    exit 0
fi
if [ "$DO_APPLY" = 1 ] && [ "$CURRENT" = "$LATEST" ]; then
    die "--apply needs a newer upstream tag than the current base"
fi

BRANCH="mod-$LATEST"
if [ "$DO_APPLY" = 1 ] && git show-ref --verify --quiet "refs/heads/$BRANCH"; then
    die "branch $BRANCH already exists"
fi

git diff --quiet && git diff --cached --quiet || die "tracked changes exist; commit or stash first"
git rev-parse -q --verify MERGE_HEAD >/dev/null 2>&1 && die "a merge is already in progress"

mkdir -p "$OUTPUT_DIR"
WORKROOT="$(mktemp -d "${TMPDIR:-/tmp}/smarttube-sync.XXXXXX")"
WORKTREE="$WORKROOT/tree"
BUILD_LOG="$OUTPUT_DIR/upstream-$LATEST-build.log"
MERGE_LOG="$OUTPUT_DIR/upstream-$LATEST-merge.log"

log "Creating disposable worktree"
git worktree add --detach "$WORKTREE" HEAD >/dev/null

cd "$WORKTREE"
log "Testing merge of $LATEST"
set +e
git merge --no-commit "$LATEST" >"$MERGE_LOG" 2>&1
MERGE_RC=$?
set -e
if [ "$MERGE_RC" -ne 0 ] || [ -n "$(git ls-files -u)" ]; then
    printf 'Merge conflicts:\n'
    git diff --name-only --diff-filter=U || true
    git merge --abort >/dev/null 2>&1 || true
    printf 'Merge log: %s\n' "$MERGE_LOG"
    exit 4
fi

log "Updating submodules"
git submodule sync --recursive >/dev/null
git submodule update --init --recursive >>"$MERGE_LOG" 2>&1

if [ -f "$REPO_ROOT/local.properties" ]; then
    cp "$REPO_ROOT/local.properties" local.properties
fi
if [ -f "$REPO_ROOT/smarttubetv/google-services.json" ]; then
    cp "$REPO_ROOT/smarttubetv/google-services.json" smarttubetv/google-services.json
fi
[ -f local.properties ] || die "local.properties is missing; configure the Android SDK first"

SDK_DIR="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [ -z "$SDK_DIR" ]; then
    SDK_DIR="$(sed -n 's/^sdk.dir=//p' local.properties | head -1)"
fi
[ -n "$SDK_DIR" ] && [ -d "$SDK_DIR" ] || die "Android SDK not found"
BUILD_TOOLS="$(find "$SDK_DIR/build-tools" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -V | tail -1)"
[ -n "$BUILD_TOOLS" ] || die "Android build-tools not found"

if [ -z "${JAVA_HOME:-}" ] && [ -d /usr/lib/jvm/java-17-openjdk-amd64 ]; then
    export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
fi

log "Building ststable release"
if ! ./gradlew :smarttubetv:assembleStstableRelease >"$BUILD_LOG" 2>&1; then
    printf 'Build failed. Last log lines:\n'
    tail -n 100 "$BUILD_LOG"
    printf 'Build log: %s\n' "$BUILD_LOG"
    exit 5
fi

grep -q "versionName \"$LATEST\"" smarttubetv/build.gradle || die "merged tree is not versionName $LATEST"
grep -q 'applicationId "org.smarttube.tech"' smarttubetv/build.gradle || die "Tech applicationId missing"

APK_SRC="$(find smarttubetv/build/outputs/apk/ststable/release -maxdepth 1 -name '*universal.apk' -print -quit)"
[ -n "$APK_SRC" ] || die "universal APK not found after build"

KEYSTORE="${ST_DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}"
KEY_ALIAS="${ST_DEBUG_KEY_ALIAS:-androiddebugkey}"
[ -f "$KEYSTORE" ] || die "debug keystore not found: $KEYSTORE"
[ -x "$BUILD_TOOLS/zipalign" ] || die "zipalign not found in $BUILD_TOOLS"
[ -x "$BUILD_TOOLS/apksigner" ] || die "apksigner not found in $BUILD_TOOLS"
[ -x "$BUILD_TOOLS/aapt" ] || die "aapt not found in $BUILD_TOOLS"

OUT="$OUTPUT_DIR/SmartTube_tech_${LATEST}_auto.apk"
ALIGNED="$WORKROOT/aligned.apk"
rm -f "$OUT" "$ALIGNED"
"$BUILD_TOOLS/zipalign" -p -f 4 "$APK_SRC" "$ALIGNED"
export ST_KS_PASS="${ST_DEBUG_KEY_PASS:-android}"
"$BUILD_TOOLS/apksigner" sign \
    --ks "$KEYSTORE" \
    --ks-key-alias "$KEY_ALIAS" \
    --ks-pass env:ST_KS_PASS \
    --key-pass env:ST_KS_PASS \
    --out "$OUT" "$ALIGNED"
"$BUILD_TOOLS/apksigner" verify --verbose "$OUT" >/dev/null 2>&1 || die "APK signature verification failed"

BADGING="$("$BUILD_TOOLS/aapt" dump badging "$OUT" | sed -n '1p')"
case "$BADGING" in
    *"package: name='org.smarttube.tech'"*"versionName='$LATEST'"*) ;;
    *) die "unexpected APK metadata: $BADGING" ;;
esac

SHA="$(sha256sum "$OUT" | awk '{print $1}')"
log "Build and signing passed"
printf 'APK: %s\n' "$OUT"
printf 'SHA256: %s\n' "$SHA"
printf 'Build log: %s\n' "$BUILD_LOG"

if [ "$DO_APPLY" = 1 ]; then
    cd "$REPO_ROOT"
    git diff --quiet && git diff --cached --quiet || die "working tree changed during test"
    log "Creating $BRANCH and committing the clean merge"
    git switch -c "$BRANCH"
    set +e
    git merge --no-commit "$LATEST" >"$MERGE_LOG" 2>&1
    APPLY_RC=$?
    set -e
    if [ "$APPLY_RC" -ne 0 ] || [ -n "$(git ls-files -u)" ]; then
        git merge --abort >/dev/null 2>&1 || true
        git switch - >/dev/null 2>&1 || true
        git branch -D "$BRANCH" >/dev/null 2>&1 || true
        die "merge failed in the main worktree; no branch was kept"
    fi
    git submodule sync --recursive >/dev/null
    git submodule update --init --recursive >>"$MERGE_LOG" 2>&1
    git commit -m "Merge upstream SmartTube $LATEST" \
        -m "Automated clean merge from upstream tag $LATEST after the isolated build passed."
    printf 'BRANCH: %s\nCOMMIT: %s\n' "$BRANCH" "$(git rev-parse --short HEAD)"
    if [ "$DO_PUSH" = 1 ]; then
        log "Pushing $BRANCH to $PUSH_REMOTE"
        git push -u "$PUSH_REMOTE" "$BRANCH"
    else
        log "Branch is local only; no push requested."
    fi
else
    log "Test only: no branch or commit created."
fi

log "No APK was installed and Kodi was not touched."
