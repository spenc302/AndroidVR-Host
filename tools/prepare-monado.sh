#!/system/bin/sh
set -eu

ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
MONADO="$ROOT/third_party/monado"
PATCH="$ROOT/compat-runtime/openxr/patches/monado/0001-androidvr-quest-head-pose.patch"

if ! git -C "$ROOT" submodule status third_party/monado >/dev/null 2>&1; then
    echo "Unable to inspect the Monado submodule. Run this script from a complete AndroidVR Host Git checkout."
    exit 1
fi

if [ ! -f "$MONADO/CMakeLists.txt" ]; then
    echo "Initializing pinned Monado submodule..."
    git -C "$ROOT" submodule update --init third_party/monado
fi

if git -C "$MONADO" apply --reverse --check "$PATCH" >/dev/null 2>&1; then
    echo "AndroidVR Monado patch is already applied."
    exit 0
fi

git -C "$MONADO" apply --check "$PATCH"
git -C "$MONADO" apply "$PATCH"
echo "Applied AndroidVR Quest tracking, view-configuration and compositor-output integration patch to Monado."
echo "The submodule working tree is intentionally modified; rerun this script after a clean checkout."
