#!/system/bin/sh
set -eu

ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
sh "$ROOT/tools/prepare-monado.sh"
cd "$ROOT/third_party/monado"
exec ./gradlew :src:xrt:targets:openxr_android:assembleOutOfProcessRelease
