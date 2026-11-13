"""서빙용 탐지 모델 내보내기(S15P31E101-661).

열린 어휘 탐지기 OWL-ViT의 이미지 경로만 ONNX로 내보낸다. 질의 임베딩을 모델 안에 상수로 넣으므로 서빙(`ai/`)에는
토크나이저와 텍스트 모델이 필요 없다. 결과 폴더는 `model.onnx`와 `detector.json`이고, `ml/registry/register.py --kind detector`가
이 폴더를 올린다. 탐지 매개변수는 `lock.json`의 `detector`가 유일한 출처다. `ai/`는 `detector.json`만 읽는다.

    python -m detection.serving.export --snapshot <HF snapshot 폴더> --out <새 폴더> [--max-boxes N] [--crop-margin M]

종료 코드는 `guard`와 같다. 인자·경로 충돌 2, snapshot 핀 불일치 4.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
from collections.abc import Callable
from pathlib import Path

HERE = Path(__file__).resolve().parent
DEFAULT_LOCK = HERE / "lock.json"
EXIT_INPUT, EXIT_PIN = 2, 4
Build = Callable[[Path, Path, dict], None]


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def load_lock(path: Path = DEFAULT_LOCK) -> dict:
    return json.loads(Path(path).read_text(encoding="utf-8"))


def snapshot_problems(snapshot: Path, lock: dict) -> list[str]:
    problems = []
    for name, expected in lock["model"]["files"].items():
        path = snapshot / name
        if not path.is_file():
            problems.append(f"{name}: 없음")
        elif sha256(path) != expected:
            problems.append(f"{name}: SHA가 lock과 다름")
    return problems


MAX_REGIONS = 6  # ai·Spring 계약의 영역 수 상한(ai/app/services/vision_detect.py와 같다)


def detector_json(lock: dict, model_sha256: str, overrides: dict | None = None) -> dict:
    doc = {**lock["detector"], **(overrides or {})}
    if not 1 <= doc["max_boxes"] <= MAX_REGIONS:
        print(f"max_boxes는 1~{MAX_REGIONS}이어야 한다: {doc['max_boxes']}", file=sys.stderr)
        raise SystemExit(EXIT_INPUT)
    doc["source"] = {
        "model_id": lock["model"]["id"],
        "revision": lock["model"]["revision"],
        "license": lock["model"]["license"],
        "precision": lock["export"]["precision"],
        "queries": lock["queries"],
        "model_sha256": model_sha256,
    }
    return doc


def build_onnx(snapshot: Path, out: Path, lock: dict) -> None:
    """torch와 transformers(ml/detection/requirements-owlv2.txt의 버전)가 필요하다. safetensors만 오프라인으로 읽는다."""
    import torch
    import transformers

    proc = transformers.OwlViTProcessor.from_pretrained(snapshot, local_files_only=True)
    model = transformers.OwlViTForObjectDetection.from_pretrained(snapshot, local_files_only=True, use_safetensors=True).eval()
    tokens = proc(text=[lock["queries"]], return_tensors="pt")
    with torch.no_grad():
        text = model.owlvit.get_text_features(input_ids=tokens["input_ids"], attention_mask=tokens["attention_mask"])
    queries = (text / text.norm(dim=-1, keepdim=True))[None]

    class ImagePath(torch.nn.Module):
        def __init__(self):
            super().__init__()
            self.model = model
            self.register_buffer("queries", queries)

        def forward(self, pixel_values):
            feature_map, _ = self.model.image_embedder(pixel_values=pixel_values)
            b, h, w, d = feature_map.shape
            feats = feature_map.reshape(b, h * w, d)
            logits, _ = self.model.class_predictor(feats, self.queries, None)
            return logits, self.model.box_predictor(feats, feature_map)

    size = lock["detector"]["input_size"]
    extra = {"dynamo": False} if tuple(int(v) for v in torch.__version__.split("+")[0].split(".")[:2]) >= (2, 6) else {}
    torch.onnx.export(
        ImagePath().eval(),
        torch.zeros(1, 3, size, size),
        str(out),
        input_names=[lock["export"]["input_name"]],
        output_names=lock["export"]["output_names"],
        opset_version=lock["export"]["opset"],
        do_constant_folding=True,
        **extra,
    )


def export(snapshot: Path, out: Path, lock: dict, overrides: dict | None = None, build: Build = build_onnx) -> dict:
    """핀을 확인한 뒤 `out`(새 폴더)에 두 파일을 쓴다. 핀이 다르면 아무것도 쓰지 않는다."""
    if out.exists():
        print(f"출력 폴더가 이미 있다: {out}", file=sys.stderr)
        raise SystemExit(EXIT_INPUT)
    problems = snapshot_problems(snapshot, lock)
    if problems:
        print("snapshot이 lock과 다르다: " + "; ".join(problems), file=sys.stderr)
        raise SystemExit(EXIT_PIN)
    detector_json(lock, "", overrides)  # 잘못된 상한은 무거운 내보내기 전에 거른다
    out.mkdir(parents=True)
    build(snapshot, out / "model.onnx", lock)
    doc = detector_json(lock, sha256(out / "model.onnx"), overrides)
    (out / "detector.json").write_text(json.dumps(doc, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    return doc


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--snapshot", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--lock", type=Path, default=DEFAULT_LOCK)
    p.add_argument("--max-boxes", type=int, help="lock의 상한 대신 쓸 값. 운영 지연을 잰 뒤 올릴 때 쓴다")
    p.add_argument("--crop-margin", type=float, help="G1이 고른 크롭 여백")
    a = p.parse_args(argv)
    overrides = {k: v for k, v in (("max_boxes", a.max_boxes), ("crop_margin", a.crop_margin)) if v is not None}
    doc = export(a.snapshot, a.out, load_lock(a.lock), overrides)
    print(json.dumps({"out": str(a.out), "model_sha256": doc["source"]["model_sha256"]}, ensure_ascii=False))


if __name__ == "__main__":
    main()
