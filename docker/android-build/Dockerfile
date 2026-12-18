# Android build environment for the Pocket Casts fork.
# JDK 21 + Android SDK (cmdline-tools, platform-tools, platform 37, build-tools).
# The project targets Java 17 bytecode, but some dependencies (e.g. Automattic
# tracks crashlogging 6.0.9) ship Java 21 class files (v65), which JDK 17's
# compiler cannot read. Automattic's own CI builds with Corretto 21, so we use 21.
# Pinned to an old, guaranteed-present cmdline-tools build; sdkmanager fetches live
# metadata so it can still install the newest platforms/build-tools.
FROM eclipse-temurin:21-jdk

# A long-lived cmdline-tools build number (Android SDK cmdline-tools 12.0).
ARG CMDLINE_TOOLS_BUILD=11076708

ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    DEBIAN_FRONTEND=noninteractive

ENV PATH="$PATH:${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools"

RUN apt-get update \
    && apt-get install -y --no-install-recommends wget unzip git ca-certificates \
    && rm -rf /var/lib/apt/lists/*

# Install cmdline-tools into the required latest/ layout.
RUN mkdir -p "${ANDROID_HOME}/cmdline-tools" \
    && cd /tmp \
    && wget -q "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_BUILD}_latest.zip" -O cmdline.zip \
    && unzip -q cmdline.zip -d "${ANDROID_HOME}/cmdline-tools" \
    && mv "${ANDROID_HOME}/cmdline-tools/cmdline-tools" "${ANDROID_HOME}/cmdline-tools/latest" \
    && rm cmdline.zip

# Accept all SDK licenses so AGP can auto-install whatever the project needs.
RUN yes | sdkmanager --licenses >/dev/null 2>&1 || true

# Pre-install the certain pieces. API 37 is published only as minor platforms
# (android-37.0/.1/.2); compileSdk=37 resolves to the base android-37.0. Any still
# missing component is auto-fetched by AGP at build time (SDK is writable below).
RUN sdkmanager --install "platform-tools" "build-tools;37.0.0" "platforms;android-37.0" \
    || echo "WARN: explicit SDK install incomplete; relying on AGP auto-download"

# Make the SDK writable by any runtime user so AGP/sdkmanager can install whatever
# the project still needs (we run the container as the host user, not root).
RUN chmod -R a+rwX "${ANDROID_HOME}" || true

WORKDIR /w
CMD ["/bin/bash"]