"""w09a 테스트 공용 준비물. 모든 자료는 합성이다. 실제 분할·사진·모델은 쓰지 않는다.

`ml/`을 import 경로에 올려 `guard`와 `training.w09a`를 CLI(`cd ml && python -m ...`)와 같은 이름으로 읽는다.
"""

from __future__ import annotations

import csv
import hashlib
import json
import sys
from pathlib import Path

ML = Path(__file__).resolve().parents[3]
if str(ML) not in sys.path:
    sys.path.insert(0, str(ML))

FIELDS = ["source", "stem", "set_id", "code", "split", "raw_path", "work_path", "raw_w", "raw_h", "work_w", "work_h",
          "dish_xmin", "dish_ymin", "dish_xmax", "dish_ymax", "food_xmin", "food_ymin", "food_xmax", "food_ymax"]
CODES = ["01011001", "01011002", "07014002"]


def sha(path: Path) -> str:
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def member(source: str, stem: str, code: str) -> dict:
    return {"source": source, "stem": stem, "code": code, "work_path": f"work1024/{code}/{stem}.jpg"}


def default_bundles() -> list[dict]:
    """train 묶음 4개(그중 1개는 상자 없음), val 묶음 2개, test 세 부분(진단·게이트·71564 나머지)."""
    b = []
    for i, code in enumerate(CODES + ["01011001"]):
        b.append({"bundle_id": f"aihub74:tr{i}", "code": code, "split": "train",
                  "members": [member("aihub74", f"tr{i}a", code), member("aihub74", f"tr{i}b", code)]})
    b.append({"bundle_id": "aihub71564:v0", "code": CODES[0], "split": "val", "members": [member("aihub71564", "v0", CODES[0])]})
    b.append({"bundle_id": "aihub74:v1", "code": CODES[2], "split": "val", "members": [member("aihub74", "v1", CODES[2])]})
    b.append({"bundle_id": "aihub74:d0", "code": CODES[1], "split": "test", "eval_half": "diagnosis",
              "members": [member("aihub74", "d0", CODES[1])]})
    b.append({"bundle_id": "aihub74:g0", "code": CODES[1], "split": "test", "eval_half": "gate",
              "members": [member("aihub74", "g0", CODES[1])]})
    b.append({"bundle_id": "aihub71564:t0", "code": CODES[0], "split": "test", "members": [member("aihub71564", "t0", CODES[0])]})
    return b


def write_union(root: Path, bundles: list[dict] | None = None, no_box: set[str] | None = None,
                extra_label_rows: int = 1, images: bool = True) -> dict:
    """union 빌드 폴더, manifest, 동결 기록을 쓰고 경로와 SHA를 돌려준다. `no_box` stem은 food·dish 상자가 없다."""
    from PIL import Image

    bundles = bundles if bundles is not None else default_bundles()
    no_box = no_box if no_box is not None else {"tr3a", "tr3b"}
    union = root / "union"
    union.mkdir(parents=True)
    rows = []
    for b in bundles:
        for m in b["members"]:
            boxed = m["stem"] not in no_box
            rows.append({"source": m["source"], "stem": m["stem"], "set_id": b["bundle_id"], "code": m["code"],
                         "split": "train", "raw_path": "", "work_path": m["work_path"], "raw_w": 200, "raw_h": 160,
                         "work_w": 100, "work_h": 80,
                         **{f"{p}_{k}": (v if boxed else "") for p in ("dish", "food")
                            for k, v in zip(("xmin", "ymin", "xmax", "ymax"), (10, 10, 90, 70) if p == "dish" else (20, 15, 80, 65))}})
            if images:
                (union / m["work_path"]).parent.mkdir(parents=True, exist_ok=True)
                shade = 40 + 70 * CODES.index(m["code"])
                Image.new("RGB", (100, 80), (shade, 120, 255 - shade)).save(union / m["work_path"])
    for k in range(extra_label_rows):  # manifest에 없는 union 행(격리·제외)은 출력에 들어가지 않는다
        rows.append(dict(rows[0], stem=f"orphan{k}", work_path=f"work1024/x/orphan{k}.jpg"))
    rows.reverse()  # 입력 행 순서와 무관하게 출력이 같은지 보려고 뒤집어 둔다
    with open(union / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=FIELDS, lineterminator="\n")
        w.writeheader()
        w.writerows(rows)
    classes = {c: {"name": f"음식{i}", "serving_g": 100, "nutrition": {"kcal": 100.0}} for i, c in enumerate(CODES)}
    (union / "classes.json").write_text(json.dumps(classes, ensure_ascii=False), encoding="utf-8")
    (union / "stats.json").write_text(json.dumps({"dataset_version": "union-test", "preprocessing": {"exif_transpose": True}}),
                                      encoding="utf-8")
    manifest = root / "manifest.json"
    manifest.write_text(json.dumps({"bundles": bundles}), encoding="utf-8")
    freeze = root / "freeze.json"
    freeze.write_text(json.dumps({"split_version": "aihub-union-split-v2", "manifest_sha256": sha(manifest),
                                  "inputs": {"labels_csv": sha(union / "labels.csv")}}), encoding="utf-8")
    return {"union": union, "manifest": manifest, "freeze": freeze, "freeze_sha": sha(freeze)}


def tiny_model_dir(folder: Path, codes: list[str] = CODES, input_size: int = 16) -> dict[str, str]:
    """색 평균을 MatMul로 점수화하는 작은 ONNX 분류기 폴더(model.onnx·classes.json·preprocess.json)와 세 파일의 SHA."""
    import torch

    class Tiny(torch.nn.Module):
        def __init__(self):
            super().__init__()
            g = torch.Generator().manual_seed(0)
            self.w = torch.nn.Parameter(torch.randn(3, len(codes), generator=g))

        def forward(self, x):
            return torch.matmul(x.mean(dim=(2, 3)), self.w)

    folder.mkdir(parents=True, exist_ok=True)
    torch.onnx.export(Tiny().eval(), torch.randn(1, 3, input_size, input_size), str(folder / "model.onnx"),
                      input_names=["image"], output_names=["logits"], dynamic_axes={"image": {0: "batch"}, "logits": {0: "batch"}},
                      opset_version=17, dynamo=False)
    (folder / "classes.json").write_text(json.dumps([{"index": i, "code": c, "name": c} for i, c in enumerate(codes)]),
                                         encoding="utf-8")
    (folder / "preprocess.json").write_text(json.dumps({
        "input_size": input_size, "resize_short": input_size + 2, "center_crop": input_size, "interpolation": "bicubic",
        "mean": [0.5, 0.5, 0.5], "std": [0.25, 0.25, 0.25], "exif_transpose": True,
        "training_crop": {"box_source": ["food", "dish", "full"], "margin": 0.1}}), encoding="utf-8")
    return {f: sha(folder / f) for f in ("model.onnx", "classes.json", "preprocess.json")}


def convert(tmp: Path, u: dict, out_name: str = "ds") -> dict:
    from training.w09a import split_v2_labels

    out = tmp / out_name
    doc = split_v2_labels.main(["--freeze", str(u["freeze"]), "--freeze-sha", u["freeze_sha"], "--manifest", str(u["manifest"]),
                                "--union-dir", str(u["union"]), "--out-dir", str(out), "--ledger", str(tmp / "ledger.jsonl"),
                                "--run-id", f"conv-{out_name}"])
    return {"dir": out, "doc": doc, "labels_sha": doc["outputs"]["labels.csv"]}
