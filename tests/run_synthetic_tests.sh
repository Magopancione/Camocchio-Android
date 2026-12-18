#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
ffmpeg -v error -f lavfi -i testsrc2=size=160x90:rate=20:duration=2 -c:v libx265 -preset ultrafast -x265-params bframes=0:pools=1:frame-threads=1:log-level=error -f hevc "$TMP/synthetic.h265"
javac -d "$TMP" app/src/main/java/it/daniele/v380android/*.java tests/*.java
java -cp "$TMP" it.daniele.v380android.SyntheticCoreTest "$TMP/synthetic.h265"
java -cp "$TMP" it.daniele.v380android.PreviewPlanTest
java -cp "$TMP" it.daniele.v380android.BatchPlanTest
ffmpeg -v error -f lavfi -i sine=frequency=440:sample_rate=8000:duration=1 -c:a adpcm_ima_wav -block_size 256 "$TMP/ima.wav"
ffmpeg -v error -i "$TMP/ima.wav" -f s16le "$TMP/reference.pcm"
python3 - "$TMP" <<'PY'
import sys,struct
from pathlib import Path
p=Path(sys.argv[1]);b=(p/'ima.wav').read_bytes();off=12
while off+8<=len(b):
 size=struct.unpack_from('<I',b,off+4)[0]
 if b[off:off+4]==b'data':
  (p/'blocks.ima').write_bytes(b[off+8:off+8+size]);break
 off+=8+size+(size&1)
else:raise RuntimeError('WAV data chunk missing')
PY
java -cp "$TMP" it.daniele.v380android.NativeLiveWireTest "$TMP/blocks.ima" "$TMP/reference.pcm" "$TMP/synthetic.h265"

java -cp "$TMP" it.daniele.v380android.VideoFitTest
java -cp "$TMP" it.daniele.v380android.SdSampleTest "$TMP/synthetic.h265"
ffmpeg -v error -i "$TMP/sd_sample_test.mp4" -frames:v 1 -f null -

java -cp "$TMP" it.daniele.v380android.LabReportTest

java -cp "$TMP" it.daniele.v380android.SdStreamTest "$TMP/synthetic.h265" "$TMP/blocks.ima"
