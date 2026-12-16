#!/usr/bin/env bash
# Dedicated runtime; never sources the interview platform's .env or modifies its services.
set -euo pipefail
script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
action="${1:-status}"
runtime_root="${INTERVIEW_AVATAR_HOME:-$HOME/.local/share/interview-guide}"
source_dir="$runtime_root/opentalking"
model_dir="${INTERVIEW_AVATAR_MODELS:-$runtime_root/models/quicktalk/checkpoints}"
revision=8c739a5a6f114daf71aeace832a668c3ad60f536
model_revision=532a36f58232fa80ee86274b3a0564b75b4f8c25
port="${INTERVIEW_AVATAR_PORT:-8000}"
pid_file="$runtime_root/opentalking-$port.pid"
log_file="$runtime_root/opentalking-$port.log"
mkdir -p "$runtime_root"
case "$action" in
  install)
    for tool in python3 git ffmpeg; do command -v "$tool" >/dev/null || { echo "Missing prerequisite: $tool" >&2; exit 2; }; done
    if [ ! -d "$source_dir/.git" ]; then
      git clone --filter=blob:none --sparse https://github.com/datascale-ai/opentalking.git "$source_dir"
      git -C "$source_dir" sparse-checkout set opentalking apps configs scripts
      git -C "$source_dir" checkout "$revision"
    elif [ "$(git -C "$source_dir" rev-parse HEAD)" != "$revision" ]; then
      echo "Runtime source revision differs; preserve it and select a new INTERVIEW_AVATAR_HOME." >&2; exit 2
    fi
    python3 -m venv "$runtime_root/bootstrap"
    "$runtime_root/bootstrap/bin/pip" install uv --index-url "${PIP_INDEX_URL:-https://pypi.org/simple}"
    "$runtime_root/bootstrap/bin/uv" venv --python 3.11 "$source_dir/.venv" --allow-existing
    # Active-platform resolution avoids the upstream universal Python 3.10 / ORT-GPU conflict.
    "$runtime_root/bootstrap/bin/uv" pip install --python "$source_dir/.venv/bin/python" \
      -e "$source_dir[models,quicktalk-cuda]" 'tokenizers==0.22.1' --torch-backend cu128 --default-index "${PIP_INDEX_URL:-https://pypi.org/simple}"
    # The 0.22.2 native wheel crashes on import in the tested WSL / CPython 3.11 runtime.
    # CPU and GPU distributions share the same onnxruntime module; install GPU last.
    "$runtime_root/bootstrap/bin/uv" pip install --python "$source_dir/.venv/bin/python" \
      --reinstall-package onnxruntime-gpu onnxruntime-gpu==1.23.2 --default-index "${PIP_INDEX_URL:-https://pypi.org/simple}"
    mkdir -p "$model_dir"
    "$source_dir/.venv/bin/python" - "$model_dir" "$model_revision" <<'PY'
import hashlib,sys
from pathlib import Path
from huggingface_hub import snapshot_download
path=Path(sys.argv[1])
checks={
 'quicktalk.pth':'fc8a7ea025c99a471ef00738874be5ecb6b5dfaf88ff6a1255a5d45a05d73001',
 'repair.npy':'9ea50edde851bf3b12aa22d67b6f0db4f2930f3d9b7b3febcbd383e14117bfca',
 'chinese-hubert-large/pytorch_model.bin':'9cf43abec3f0410ad6854afa4d376c69ccb364b48ddddfd25c4c5aa16398eab0'}
if not all((path/name).is_file() for name in checks):
 snapshot_download('datascale-ai/quicktalk',revision=sys.argv[2],local_dir=path,
     allow_patterns=['quicktalk.pth','repair.npy','chinese-hubert-large/*','auxiliary/models/buffalo_l/*.onnx'])
for name,expected in checks.items():
 with (path/name).open('rb') as stream: actual=hashlib.file_digest(stream,'sha256').hexdigest()
 if actual != expected: raise SystemExit('Model checksum mismatch: '+name)
print('QuickTalk model checksums verified')
PY
    echo "Installed. Run: bash $0 start"
    ;;
  start)
    test -x "$source_dir/.venv/bin/opentalking-unified" || { echo 'Install dependencies first.' >&2; exit 2; }
    test -f "$model_dir/quicktalk.pth" || { echo 'QuickTalk weights are missing.' >&2; exit 2; }
    test "$(basename "$model_dir")" = checkpoints || { echo 'ModelDirectory must be the checkpoints directory.' >&2; exit 2; }
    if [ -f "$pid_file" ]; then
      pid="$(cat "$pid_file")"
      if [ -r "/proc/$pid/cmdline" ] && tr '\0' ' ' <"/proc/$pid/cmdline" | grep -q opentalking-unified; then
        echo 'Already running'; exit 0
      fi
    fi
    export OPENTALKING_QUICKTALK_BACKEND=local OPENTALKING_DEFAULT_MODEL=quicktalk
    export OPENTALKING_QUICKTALK_ASSET_ROOT="$(dirname "$model_dir")"
    mkdir -p "$runtime_root/avatars"
    export OPENTALKING_QUICKTALK_RESOLUTION="${OPENTALKING_QUICKTALK_RESOLUTION:-256}"
    export OPENTALKING_QUICKTALK_MAX_LONG_EDGE="${OPENTALKING_QUICKTALK_MAX_LONG_EDGE:-512}"
    export OPENTALKING_QUICKTALK_FPS="${OPENTALKING_QUICKTALK_FPS:-15}"
    "$source_dir/.venv/bin/python" "$script_dir/prepare_avatars.py" "$script_dir/avatars" "$runtime_root/avatars"
    export OPENTALKING_AVATARS_DIR="$runtime_root/avatars"
    export OPENTALKING_TORCH_DEVICE=cuda:0 OPENTALKING_QUICKTALK_DEVICE=cuda:0
    export OPENTALKING_QUICKTALK_HUBERT_DEVICE=cpu
    export OPENTALKING_QUICKTALK_WORKER_CACHE=1 OPENTALKING_QUICKTALK_WORKER_CACHE_MAX=1
    export OPENTALKING_STT_PREWARM_ON_STARTUP=0 OPENTALKING_UNIFIED_UVICORN_WORKERS=1
    export OPENTALKING_INFERENCE_MOCK=0
    export PYTHONFAULTHANDLER=1 OMP_NUM_THREADS=2 MKL_NUM_THREADS=2 OPENBLAS_NUM_THREADS=2
    cd "$source_dir"
    nohup .venv/bin/opentalking-unified --host 127.0.0.1 --port "$port" </dev/null >"$log_file" 2>&1 &
    echo "$!" >"$pid_file"
    pid="$(cat "$pid_file")"
    for _ in {1..60}; do
      if ! kill -0 "$pid" 2>/dev/null; then
        echo "OpenTalking exited during startup; log: $log_file" >&2
        tail -n 60 "$log_file" >&2
        exit 1
      fi
      if curl --fail --silent --max-time 1 "http://127.0.0.1:$port/health" >/dev/null; then
        echo "Ready PID $pid; health: http://127.0.0.1:$port/health; log: $log_file"
        exit 0
      fi
      sleep 0.5
    done
    echo "OpenTalking is still initializing; check status again. PID: $pid; log: $log_file" >&2
    tail -n 20 "$log_file" >&2
    exit 1
    ;;
  status)
    if [ -f "$pid_file" ] && kill -0 "$(cat "$pid_file")" 2>/dev/null; then
      curl --fail --silent --show-error "http://127.0.0.1:$port/health"
      echo; curl --fail --silent --show-error "http://127.0.0.1:$port/models"
    else echo 'OpenTalking is not running'; fi
    ;;
  stop)
    if [ -f "$pid_file" ]; then
      pid="$(cat "$pid_file")"
      # Stop only the recorded process if it is still our runtime binary.
      if [ -r "/proc/$pid/cmdline" ] && tr '\0' ' ' <"/proc/$pid/cmdline" | grep -q opentalking-unified; then
        kill "$pid"
        for _ in {1..100}; do
          if ! kill -0 "$pid" 2>/dev/null; then break; fi
          sleep 0.1
        done
      fi
    fi
    ;;
  *) echo 'Usage: manage.sh install|start|status|stop' >&2; exit 2 ;;
esac
