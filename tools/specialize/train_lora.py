#!/usr/bin/env python3
"""Sarah AI v2 — Offline LoRA Specialization & GGUF Export Harness.

Runs on an external Linux workstation or Google Colab GPU (not on Android).
Fine-tunes Qwen3-0.6B or Qwen3-1.7B with LoRA (r=16..32), merges adapters into
base weights, and prints/runs llama.cpp GGUF conversion + Q4_0 / Q4_K_M quantization.
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Train Sarah v2 LoRA adapter on JSONL ChatML data.")
    parser.add_argument("--model", default="Qwen/Qwen3-0.6B", choices=["Qwen/Qwen3-0.6B", "Qwen/Qwen3-1.7B"])
    parser.add_argument("--dataset", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, default=Path("tools/specialize/checkpoints/sarah-v2"))
    parser.add_argument("--lora-rank", type=int, default=16)
    parser.add_argument("--epochs", type=int, default=3)
    parser.add_argument("--lr", type=float, default=2e-4)
    parser.add_argument("--max-seq-len", type=int, default=2048)
    parser.add_argument("--quant", default="Q4_0", choices=["Q4_0", "Q4_K_M"])
    parser.add_argument("--merge-and-export-cmd", action="store_true", help="Print export commands without GPU dependencies.")
    return parser.parse_args()


def print_export_pipeline(model_name: str, out_dir: Path, quant: str) -> None:
    merged_dir = out_dir / "merged-hf"
    fp16_gguf = out_dir / "sarah-v2-f16.gguf"
    quant_gguf = out_dir / f"sarah-v2-{quant.lower()}.gguf"
    print("=== Merge & GGUF Quantization Pipeline ===")
    print(f"Base model   : {model_name}")
    print(f"Merged dir   : {merged_dir}")
    print(f"Quantization : {quant}")
    print("")
    print(f"python3 llama.cpp/convert_hf_to_gguf.py {merged_dir} --outfile {fp16_gguf} --outtype f16")
    print(f"./llama.cpp/build/bin/llama-quantize {fp16_gguf} {quant_gguf} {quant}")
    print(f"sha256sum {quant_gguf}")


def train(args: argparse.Namespace) -> None:
    try:
        import torch  # type: ignore
        from datasets import load_dataset  # type: ignore
        from peft import LoraConfig, get_peft_model  # type: ignore
        from transformers import AutoModelForCausalLM, AutoTokenizer, TrainingArguments  # type: ignore
        from trl import SFTTrainer  # type: ignore
    except ImportError as exc:
        raise SystemExit(
            f"Missing GPU training package ({exc}). Install: pip install torch transformers datasets peft trl"
        ) from exc

    tokenizer = AutoTokenizer.from_pretrained(args.model, use_fast=True)
    if tokenizer.pad_token is None:
        tokenizer.pad_token = tokenizer.eos_token

    dtype = torch.bfloat16 if torch.cuda.is_available() and torch.cuda.is_bf16_supported() else torch.float16
    model = AutoModelForCausalLM.from_pretrained(args.model, torch_dtype=dtype, device_map="auto")

    lora_cfg = LoraConfig(
        r=args.lora_rank,
        lora_alpha=args.lora_rank * 2,
        lora_dropout=0.05,
        bias="none",
        task_type="CAUSAL_LM",
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
    )
    model = get_peft_model(model, lora_cfg)

    raw_ds = load_dataset("json", data_files=str(args.dataset), split="train")

    def format_row(row: dict) -> dict[str, str]:
        text = tokenizer.apply_chat_template(
            row["messages"],
            tokenize=False,
            add_generation_prompt=False,
            enable_thinking=False,
        )
        return {"text": text}

    train_ds = raw_ds.map(format_row, remove_columns=raw_ds.column_names)
    training_args = TrainingArguments(
        output_dir=str(args.output_dir),
        num_train_epochs=args.epochs,
        per_device_train_batch_size=4,
        gradient_accumulation_steps=4,
        learning_rate=args.lr,
        bf16=(dtype == torch.bfloat16),
        fp16=(dtype == torch.float16),
        logging_steps=10,
        save_strategy="epoch",
        report_to="none",
    )

    trainer = SFTTrainer(
        model=model,
        tokenizer=tokenizer,
        train_dataset=train_ds,
        dataset_text_field="text",
        max_seq_length=args.max_seq_len,
        args=training_args,
    )
    trainer.train()

    merged_dir = args.output_dir / "merged-hf"
    merged = model.merge_and_unload()
    merged.save_pretrained(merged_dir, safe_serialization=True)
    tokenizer.save_pretrained(merged_dir)

    meta = {
        "baseModel": args.model,
        "loraRank": args.lora_rank,
        "epochs": args.epochs,
        "quantTarget": args.quant,
        "thinkingTemplateDefault": False,
    }
    (args.output_dir / "training_meta.json").write_text(json.dumps(meta, indent=2), encoding="utf-8")
    print_export_pipeline(args.model, args.output_dir, args.quant)


def main() -> None:
    args = parse_args()
    if args.merge_and_export_cmd:
        print_export_pipeline(args.model, args.output_dir, args.quant)
        return
    if not args.dataset.exists():
        raise SystemExit(f"Dataset file not found: {args.dataset}")
    train(args)


if __name__ == "__main__":
    main()
