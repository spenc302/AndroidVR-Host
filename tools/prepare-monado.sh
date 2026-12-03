#!/system/bin/sh
set -eu

ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
MONADO="$ROOT/third_party/monado"
PATCH_DIR="$ROOT/compat-runtime/openxr/patches/monado"

if ! git -C "$ROOT" submodule status third_party/monado >/dev/null 2>&1; then
    echo "Unable to inspect the Monado submodule. Run this script from a complete AndroidVR Host Git checkout."
    exit 1
fi

if [ ! -f "$MONADO/CMakeLists.txt" ]; then
    echo "Initializing pinned Monado submodule..."
    git -C "$ROOT" submodule update --init third_party/monado
fi

for PATCH in "$PATCH_DIR"/0001-androidvr-quest-head-pose.patch \
             "$PATCH_DIR"/0002-androidvr-pose-history.patch \\
             "$PATCH_DIR"/0003-androidvr-controller-state-bridge.patch; do
    if git -C "$MONADO" apply --reverse --check "$PATCH" >/dev/null 2>&1; then
        echo "Already applied: $(basename "$PATCH")"
        continue
    fi
    git -C "$MONADO" apply --check "$PATCH"
    git -C "$MONADO" apply "$PATCH"
    echo "Applied: $(basename "$PATCH")"
done

echo "Monado source preparation complete. No build or test was run."
echo "The submodule working tree is intentionally modified; rerun this script after a clean checkout."
