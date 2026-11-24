# Sarah AI v2 — Offline Model Specialization (`tools/specialize`)

Offline LoRA fine-tuning, merging, and GGUF quantization workflow for **Qwen3-0.6B** (Lane 1 Fast Brain) and **Qwen3-1.7B** (Lane 2 Deep Brain).

All training runs **off-device** on a Linux workstation or Google Colab GPU. Only the merged, quantized, SHA-256 verified `.gguf` artifact is imported onto Android (via SAF or `scripts/fetch_native.sh` + model download manifest).

---

## Pipeline Overview

1. **`build_dataset.py`**
   - Generates original `Sarah-Data` ChatML/JSONL training & golden evaluation splits from the frozen 20-tool registry (`SarahToolRegistry` v2) and Sass / Plain / Academic / Coding persona rules.
   - Enforces zero copyrighted show lines, separates tool JSON turns cleanly, embeds prosody markers (`[pause]`, `[fast]`) sparingly, and strips them automatically on serious/health/safety/financial/legal examples.
2. **`train_lora.py`**
   - Fine-tunes `Qwen/Qwen3-0.6B` (Fast) or `Qwen/Qwen3-1.7B` (Deep) using LoRA (`r=16..32`), exports the merged Hugging Face checkpoint, and emits exact `llama.cpp` `convert_hf_to_gguf.py` + `llama-quantize` commands for `Q4_0` (ARM dotprod repack) and `Q4_K_M`.
3. **Evaluation Gates**
   - 100% JSON tool-call schema validity under GBNF grammar.
   - Zero jokes across all serious/distress/safety golden prompts.
   - French and English multilingual retrieval + spoken brevity parity (<= 2 sentences on Lane 1).

---

## Quick Start

```bash
# 1. Generate dataset & golden validation splits
python3 tools/specialize/build_dataset.py --out tools/specialize/out --variations 25

# 2. Train LoRA on Colab / GPU workstation (defaults to Qwen/Qwen3-0.6B)
python3 tools/specialize/train_lora.py \
  --model Qwen/Qwen3-0.6B \
  --dataset tools/specialize/out/sarah_train.jsonl \
  --output-dir tools/specialize/checkpoints/qwen3-0.6b-sarah \
  --merge-and-export-cmd
```
