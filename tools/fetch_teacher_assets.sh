#!/usr/bin/env bash
# Downloads the offline neural voice runtime and the Persian voice into the project (used by GitHub Actions).
# Voice: Piper fa_IR-amir-medium (dataset CC0, repo MIT). Runtime: sherpa-onnx (Apache-2.0).
# The package (csukuangfj/vits-piper-fa_IR-amir-medium) includes espeak-ng-data (GPL-3, text->phoneme rules): fine for personal / non-commercial use.
set -euo pipefail
cd "$(dirname "$0")/.."
V=1.12.21   # matches the pre-converted Persian voice package (2.0.x did not build the espeak frontend for it)
mkdir -p app/libs
rm -f app/libs/*.aar
curl -fL --retry 3 -o app/libs/sherpa-onnx-$V.aar \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/v$V/sherpa-onnx-$V.aar \
 || curl -fL --retry 3 -o app/libs/sherpa-onnx-$V.aar \
  https://huggingface.co/csukuangfj/sherpa-onnx-libs/resolve/main/android/aar/sherpa-onnx-$V.aar
D=app/src/main/assets/teacher/voices/fa_amir
if [ ! -f $D/model.onnx ]; then
  rm -rf $D; mkdir -p $D
  # Ready-made sherpa-onnx package of the Piper voice (model with metadata, tokens.txt and the matching espeak-ng-data)
  pip install --quiet huggingface_hub
  python3 - "$D" <<'PY'
import sys
from huggingface_hub import snapshot_download
snapshot_download(repo_id="csukuangfj/vits-piper-fa_IR-amir-medium", local_dir=sys.argv[1])
PY
  mv $D/fa_IR-amir-medium.onnx $D/model.onnx
  rm -rf $D/.git $D/.cache $D/.gitattributes $D/vits-piper.py $D/vits-piper.sh $D/fa_IR-amir-medium.onnx.json
  test -f $D/tokens.txt && test -f $D/espeak-ng-data/phontab && test -f $D/espeak-ng-data/phondata
fi
ls -la $D | head -20
