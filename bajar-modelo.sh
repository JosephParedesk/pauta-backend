#!/bin/sh
# Baja el modelo multilingual-e5-small (cuantizado) y su tokenizador a modelo/, y verifica el SHA-256.
set -e
DIR="${1:-modelo}"
REV=761b726dd34fb83930e26aab4e9ac3899aa1fa78
BASE="https://huggingface.co/Xenova/multilingual-e5-small/resolve/$REV"
mkdir -p "$DIR"
curl -fsSL -o "$DIR/model_quantized.onnx" "$BASE/onnx/model_quantized.onnx"
curl -fsSL -o "$DIR/tokenizer.json" "$BASE/tokenizer.json"
cd "$DIR"
echo "f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193  model_quantized.onnx
0b44a9d7b51c3c62626640cda0e2c2f70fdacdc25bbbd68038369d14ebdf4c39  tokenizer.json" | sha256sum -c -
