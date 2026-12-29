#!/bin/bash
# pack-words.sh FOLDER: puts into FOLDER what the recorder fetches to write down the words of its recordings, as its
# makers made it: the engine for each kind of server, and the two words models. The same bytes each time, as recorder.py
# holds the sum of each file.
set -e
FROM=https://github.com/k2-fsa/sherpa-onnx/releases/download
ENGINE=v2.0.3
LARGE=sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8
SMALL=sherpa-onnx-nemo-parakeet_tdt_transducer_110m-en-36000-int8
mkdir -p "$1"
to=$(realpath "$1")
cd "$(mktemp -d)"

fetch() {
  curl -fsSL --retry 5 "$FROM/$1" | tar xj
}

# NAME FOLDER FILES...: one zip of those files, and of what is written about them in NAME.txt.
pack() {
  rm -rf one "$to/$1.zip"
  mkdir one
  cp "$1.txt" one/ABOUT.txt
  for f in "${@:3}"; do cp "$2/$f" one/; done
  chmod 644 one/*
  TZ=UTC touch -d 2026-01-01T00:00:00Z one/*
  (cd one && printf '%s\n' * | LC_ALL=C sort | TZ=UTC zip -q -X -6 "$to/$1.zip" -@)
}

for kind in x86_64:x64-shared-no-tts aarch64:aarch64-shared-cpu; do
  name=recorder-engine-${kind%%:*}
  build=sherpa-onnx-$ENGINE-linux-${kind##*:}
  fetch "$ENGINE/$build.tar.bz2"
  cat > "$name.txt" <<T
sherpa-onnx $ENGINE by the k2-fsa project, Apache License 2.0: https://github.com/k2-fsa/sherpa-onnx
ONNX Runtime by Microsoft, MIT License: https://github.com/microsoft/onnxruntime
Unchanged, from $build.
T
  pack "$name" "$build/lib" libonnxruntime.so libsherpa-onnx-c-api.so
done

# NAME MODEL TITLE PAGE FILES...
model() {
  fetch "asr-models/$2.tar.bz2"
  cat > "$1.txt" <<T
$3 by NVIDIA, CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/): $4
Made ready for sherpa-onnx by the k2-fsa project: $2.
T
  # Most of its memory is only on loan from the disk this way.
  printf 'EnableCpuMemArena=0\nSessionConfig.session.disable_prepacking=1\n' > "$2/engine.config"
  pack "$1" "$2" engine.config decoder.int8.onnx encoder.int8.onnx joiner.int8.onnx tokens.txt "${@:5}"
}

model recorder-words-large $LARGE "Parakeet TDT 0.6B V2" https://huggingface.co/nvidia/parakeet-tdt-0.6b-v2 encoder.int8.weights
model recorder-words-small $SMALL "Parakeet TDT-CTC 110M" https://huggingface.co/nvidia/parakeet-tdt_ctc-110m
cd "$to"
sha256sum recorder-*.zip
