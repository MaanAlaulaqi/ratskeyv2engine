#!/usr/bin/env bash
# Build or sign RatsKey V2 release APK. No passwords are stored or supplied on the command line.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
if [[ -z ${JAVA_HOME:-} ]] && command -v mise >/dev/null; then
  JAVA_HOME="$(mise where java@17)"; export JAVA_HOME
fi
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
if [[ -z $sdk && -f local.properties ]]; then sdk=$(sed -n 's/^sdk.dir=//p' local.properties | head -1); fi
sdk=${sdk:-$HOME/Android/Sdk}
build_tools=${RATSKEY_BUILD_TOOLS:-$sdk/build-tools/35.0.0}
version=$(sed -nE "s/^[[:space:]]*versionName '([^']+)'.*/\1/p" app/build.gradle)
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo 'Unable to read versionName.' >&2; exit 1; }
output="app/build/outputs/apk/release"
aligned="$output/ratskeyv2engine-v$version-aligned-unsigned.apk"
signed="$output/ratskeyv2engine-v$version.apk"
case ${1:-build} in
  build)
    ./gradlew :app:assembleRelease :app:testReleaseUnitTest :engine:test
    input="$output/ratskeyv2engine-release-unsigned.apk"
    [[ -f $input ]] || { echo "Missing unsigned APK: $input" >&2; exit 1; }
    "$build_tools/zipalign" -f -P 16 4 "$input" "$aligned"
    "$build_tools/zipalign" -c -P 16 4 "$aligned"
    printf 'Aligned unsigned APK: %s\n' "$aligned"
    ;;
  sign)
    [[ $# -eq 2 ]] || { echo "Usage: $0 sign /path/to/release-keystore.jks" >&2; exit 2; }
    [[ -f $2 ]] || { echo 'Signing keystore does not exist.' >&2; exit 1; }
    [[ -f $aligned ]] || { echo 'Run the build operation first.' >&2; exit 1; }
    [[ -t 0 ]] || { echo 'Run this command in an interactive terminal to enter your password privately.' >&2; exit 1; }
    # Explicit alias, interactive secret prompt; signing output remains local.
    "$build_tools/apksigner" sign --ks "$2" --ks-key-alias "${RATSKEY_KEY_ALIAS:-ratskey}" --out "$signed" "$aligned"
    "$build_tools/apksigner" verify --verbose --print-certs "$signed"
    "$build_tools/zipalign" -c -P 16 4 "$signed"
    (cd -- "$output" && sha256sum "$(basename -- "$signed")" > "$(basename -- "$signed").sha256")
    printf 'Signed APK: %s\nChecksum: %s.sha256\n' "$signed" "$signed"
    ;;
  *) echo "Usage: $0 {build|sign /path/to/key.jks}" >&2; exit 2 ;;
esac
