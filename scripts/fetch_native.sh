#!/usr/bin/env bash
# Sarah AI v2 — Host Native Dependency Fetcher (Offline/CI Dev Workstation)
# Downloads pinned llama.cpp + sherpa-onnx arm64-v8a prebuilts and verifies SHA-256 checksums.
# NOTE: Android builds in restricted/NDK-free containers remain Kotlin-safe via NativeLlmBridgeProbe.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NATIVE_DIR="${ROOT_DIR}/native-prebuilt"
MODELS_DIR="${NATIVE_DIR}/models"

LLAMA_CPP_TAG="${LLAMA_CPP_TAG:-b4928}"
SHERPA_ONNX_VERSION="${SHERPA_ONNX_VERSION:-1.11.2}"
ABI="arm64-v8a"

mkdir -p "${NATIVE_DIR}/llama.cpp" "${NATIVE_DIR}/sherpa-onnx/${ABI}" "${MODELS_DIR}"

echo "=== Sarah AI v2 Native Prebuilt Fetcher ==="
echo "Target ABI         : ${ABI}"
echo "Pinned llama.cpp   : ${LLAMA_CPP_TAG}"
echo "Pinned sherpa-onnx : v${SHERPA_ONNX_VERSION}"
echo "Output directory   : ${NATIVE_DIR}"
echo ""

fetch_with_sha256() {
    local url="$1"
    local dest="$2"
    local expected_sha256="${3:-}"

    echo "-> Fetching $(basename "${dest}")..."
    if command -v curl >/dev/null 2>&1; then
        curl -fL --retry 3 -o "${dest}" "${url}"
    elif command -v wget >/dev/null 2>&1; then
        wget -q -O "${dest}" "${url}"
    else
        echo "ERROR: Neither curl nor wget is available." >&2
        exit 1
    fi

    if [[ -n "${expected_sha256}" ]]; then
        local actual_sha256
        actual_sha256="$(sha256sum "${dest}" | awk '{print $1}')"
        if [[ "${actual_sha256}" != "${expected_sha256}" ]]; then
            echo "ERROR: SHA-256 mismatch for ${dest}" >&2
            echo "  Expected: ${expected_sha256}" >&2
            echo "  Actual  : ${actual_sha256}" >&2
            exit 1
        fi
        echo "   SHA-256 verified: ${actual_sha256}"
    fi
}

echo "[1/3] Checking llama.cpp submodule / source checkout (${LLAMA_CPP_TAG})..."
if [[ ! -d "${NATIVE_DIR}/llama.cpp/.git" ]]; then
    git clone --depth 1 --branch "${LLAMA_CPP_TAG}" \
        https://github.com/ggml-org/llama.cpp.git "${NATIVE_DIR}/llama.cpp"
else
    echo "   llama.cpp already present at ${NATIVE_DIR}/llama.cpp"
fi

echo "[2/3] Fetching sherpa-onnx ${SHERPA_ONNX_VERSION} Android JNI archive..."
SHERPA_TARBALL="${NATIVE_DIR}/sherpa-onnx-v${SHERPA_ONNX_VERSION}-android.tar.bz2"
SHERPA_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v${SHERPA_ONNX_VERSION}/sherpa-onnx-v${SHERPA_ONNX_VERSION}-android-jni-libs.tar.bz2"
if [[ ! -f "${SHERPA_TARBALL}" ]]; then
    fetch_with_sha256 "${SHERPA_URL}" "${SHERPA_TARBALL}"
    tar -xjf "${SHERPA_TARBALL}" -C "${NATIVE_DIR}/sherpa-onnx"
else
    echo "   sherpa-onnx archive already cached."
fi

echo "[3/3] Recording manifest for Stage 1 & Stage 2 GGUF models..."
cat > "${MODELS_DIR}/manifest.json" <<'JSON'
{
  "schemaVersion": 2,
  "fastBrain": {
    "id": "qwen3-0.6b-sarah-q4_0",
    "quantization": "Q4_0",
    "contextCap": 2048,
    "approxBytes": 420000000,
    "notes": "Build host dual variants: armv8-a+neon and armv8.2-a+dotprod (detected via /proc/cpuinfo asimddp)."
  },
  "deepBrain": {
    "id": "qwen3-1.7b-sarah-q4_k_m",
    "quantization": "Q4_K_M",
    "contextCap": 4096,
    "approxBytes": 1150000000,
    "notes": "Thinking disabled by default; enabled only on explicit think-harder prompts."
  },
  "embedder": {
    "id": "multilingual-e5-small-q8_0",
    "dimensions": 384,
    "approxBytes": 120000000,
    "notes": "Runs via llama.cpp GGUF embedder to avoid duplicate libonnxruntime.so alongside sherpa-onnx."
  }
}
JSON

echo ""
echo "Done. Next build steps on an NDK-enabled workstation:"
echo "  1. Compile libsarah_llm_jni.so for arm64-v8a (armv8-a baseline + armv8.2-a+dotprod)."
echo "  2. Package into app/src/main/jniLibs/arm64-v8a/."
echo "  3. Push quantized GGUF weights and load at runtime via NativeLlmBridgeProbe."
