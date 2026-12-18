#!/usr/bin/env bash
# Run a Gradle task inside the pc-android-build container against the repo.
# Usage: ./verify-baseline.sh [gradle-task...]   (default: :app:compileDebugKotlin)
#
# Runs as the host user so build outputs stay owned by you, caps the Gradle heap to
# fit this 8 GB host, persists the Gradle cache on the host, and restores
# gradle.properties on exit.
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
TASK="${*:-:app:compileDebugKotlin}"

UID_NUM="$(id -u)"; GID_NUM="$(id -g)"
# Gradle cache lives on the host (user-owned) so it survives between container runs
# and the non-root container user can write to it.
GRADLE_CACHE_HOST="$HOME/.cache/pc-android-gradle"
mkdir -p "$GRADLE_CACHE_HOST"

echo ">> Repo:  $REPO"
echo ">> Task:  $TASK"
echo ">> Cache: $GRADLE_CACHE_HOST"

# If the host has signing secrets (~/.a8c-secrets), expose them at the container's
# user home so release builds find the keystore (HOME=/tmp inside the container).
SECRETS_MOUNT=()
[ -d "$HOME/.a8c-secrets" ] && SECRETS_MOUNT=(-v "$HOME/.a8c-secrets:/tmp/.a8c-secrets:ro")

sudo docker run --rm \
    --user "${UID_NUM}:${GID_NUM}" \
    -e HOME=/tmp \
    -e GRADLE_USER_HOME=/gradle \
    -v "$REPO:/w" \
    -v "$GRADLE_CACHE_HOST:/gradle" \
    "${SECRETS_MOUNT[@]}" \
    -w /w \
    pc-android-build \
    bash -euo pipefail -c '
        set -o pipefail
        # settings.gradle.kts reads developer.properties at configuration time and
        # NPEs if a key is missing. It is gitignored, so create it for a fresh clone.
        [ -f developer.properties ] || printf "use_remote_build_cache_locally=false\n" > developer.properties

        # The JVM resolves user.home from the passwd database (UID 1000 maps to
        # /home/ubuntu in this image), not from $HOME, and settings.gradle.kts looks
        # for signing secrets under user.home. Link the mounted directory there.
        USER_HOME="$(getent passwd "$(id -u)" 2>/dev/null | cut -d: -f6 || true)"
        if [ -n "$USER_HOME" ]; then
            mkdir -p "$USER_HOME"
            ln -sfn /tmp/.a8c-secrets "$USER_HOME/.a8c-secrets"
        fi

        # Idempotent: make sure the base API-37 platform + build-tools are present.
        sdkmanager --install "platforms;android-37.0" "build-tools;37.0.0" >/dev/null 2>&1 \
          || echo "WARN: sdkmanager could not pre-install API 37; AGP will try to fetch."
        sdkmanager --list_installed 2>/dev/null | sed -n "1,20p" || true

        # Temporarily cap the Gradle heap; restore gradle.properties even on failure.
        cp gradle.properties gradle.properties.selfupdate-bak
        trap "mv -f gradle.properties.selfupdate-bak gradle.properties" EXIT
        sed -i "s/^org.gradle.jvmargs=.*/org.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=768m/" gradle.properties

        ./gradlew '"$TASK"' \
            --no-daemon \
            --no-configuration-cache \
            -Pkotlin.compiler.execution.strategy=in-process \
            --stacktrace
    '