"""승인 쌍 평가셋에서 새 모델과 현재 모델을 비교한다(S15P31E101-760, REQ-ADMIN-11).

평가셋은 `ml/datasets/correction_compose.py`가 쓴 `<합친 입력>/correction-eval/`이다. 두 모델을 같은 평가셋의 test 분할에서
`eval_classifier.eval_split`으로 평가하고, 두 모델의 top-1·top-5·건수와 평가셋의 버전·입력 SHA를 JSON 하나에 남긴다.

    python ml/evaluation/correction_compare.py --new <새 모델 폴더> --current <현재 모델 폴더> \\
        --eval-set <합친 입력>/correction-eval --out <결과.json>

교체 판정은 하지 않는다. 교체 게이트(`gate.py`) 조건은 그대로다. `MLFLOW_TRACKING_URI`가 있으면 experiment
`vision-classifier-eval`에 run 하나로 기록하고, 없거나 서버가 죽어 있으면 건너뛴다.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import logging
import os
import sys
from collections.abc import Callable
from pathlib import Path

log = logging.getLogger("correction_compare")

SPLIT = "test"
# (모델 폴더, 평가셋 폴더, 라벨 상자 사용, 배치 크기) → eval_split 결과. 테스트는 가짜 평가기를 넣는다
Evaluate = Callable[[Path, Path, bool, int], dict]


def evaluate_split(model_dir: Path, eval_dir: Path, use_box: bool, batch_size: int) -> dict:
    from classifier_runtime import Classifier
    from eval_classifier import eval_split

    return eval_split(Classifier(model_dir), eval_dir, SPLIT, use_box, batch_size, None)


def _sha256(path: Path) -> str | None:
    if not path.is_file():
        return None
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def count_rows(eval_dir: Path) -> int:
    """평가셋 `labels.csv`의 test 행 수. `eval_split`이 평가할 수 있는 최대 건수다."""
    with open(eval_dir / "labels.csv", encoding="utf-8", newline="") as f:
        return sum(1 for r in csv.DictReader(f) if r["split"] == SPLIT)


def compare(*, new_model: Path, current_model: Path, eval_dir: Path, use_box: bool = True, batch_size: int = 16,
            evaluate: Evaluate = evaluate_split) -> dict:
    """두 모델을 같은 평가셋에서 평가한 결과 문서.

    모델이 모르는 클래스의 행은 `eval_split`이 조용히 빼므로, 모델마다 평가 건수 `n`을 평가셋 test 행 수와 대조해
    `dropped_rows`·`full_coverage`로 남긴다. 두 모델이 같은 수의 행을 잃어도 드러난다.
    """
    stats = json.loads((eval_dir / "stats.json").read_text(encoding="utf-8"))
    rows = count_rows(eval_dir)
    models = {}
    for role, model_dir in (("new", new_model), ("current", current_model)):
        r = evaluate(model_dir, eval_dir, use_box, batch_size)
        models[role] = {"model_dir": model_dir.as_posix(), "model_onnx_sha256": _sha256(model_dir / "model.onnx"),
                        "top1": r["top1"], "top5": r["top5"], "n": r["n"], "dropped_rows": rows - r["n"],
                        "full_coverage": r["n"] == rows}
    return {
        "eval_set": {"dataset_version": stats.get("dataset_version"), "input_sha256": stats.get("input_sha256"),
                     "labels_sha256": _sha256(eval_dir / "labels.csv"), "split": SPLIT, "rows": rows},
        "input": "label-box crop" if use_box else "full image",
        "same_n": models["new"]["n"] == models["current"]["n"],
        "all_rows_evaluated": all(m["full_coverage"] for m in models.values()),
        "models": models,
    }


def _log_mlflow(doc: dict, out: Path) -> None:
    uri = os.environ.get("MLFLOW_TRACKING_URI")
    if not uri:
        log.info("MLFLOW_TRACKING_URI 없음: MLflow 기록 건너뜀")
        return
    try:
        import mlflow

        mlflow.set_tracking_uri(uri)
        mlflow.set_experiment("vision-classifier-eval")
        ev = doc["eval_set"]
        with mlflow.start_run(run_name=f"correction-compare:{ev['dataset_version']}"):
            mlflow.set_tags({"kind": "correction-compare", "correction_dataset_version": ev["dataset_version"] or "",
                             "correction_input_sha256": ev["input_sha256"] or "", "input": doc["input"],
                             "new_model_dir": doc["models"]["new"]["model_dir"],
                             "current_model_dir": doc["models"]["current"]["model_dir"]})
            mlflow.log_metrics({f"{role}_{k}": m[k] for role, m in doc["models"].items() for k in ("top1", "top5", "n")})
            mlflow.log_artifact(str(out))
    except Exception as e:  # noqa: BLE001 - 서버가 죽어 있어도 평가 결과는 유효하다
        log.warning("MLflow 기록 실패(%s): %s", uri, e)


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--new", required=True, type=Path, help="새 모델 폴더(model.onnx·classes.json·preprocess.json)")
    p.add_argument("--current", required=True, type=Path, help="현재(운영) 모델 폴더")
    p.add_argument("--eval-set", required=True, type=Path, help="승인 쌍 평가셋(<합친 입력>/correction-eval)")
    p.add_argument("--out", required=True, type=Path, help="결과 JSON 파일")
    p.add_argument("--no-box", action="store_true", help="라벨 상자 없이 전체 사진으로 평가(서빙 조건)")
    p.add_argument("--batch-size", type=int, default=16)
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stdout)
    doc = compare(new_model=a.new, current_model=a.current, eval_dir=a.eval_set, use_box=not a.no_box,
                  batch_size=a.batch_size)
    a.out.parent.mkdir(parents=True, exist_ok=True)
    a.out.write_text(json.dumps(doc, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    for role, m in doc["models"].items():
        log.info("%s: n=%d top-1 %.4f top-5 %.4f", role, m["n"], m["top1"], m["top5"])
        if not m["full_coverage"]:
            log.warning("%s 모델이 평가셋 %d행 중 %d행을 평가하지 못했다. 모델이 모르는 클래스의 행이 빠졌다",
                        role, doc["eval_set"]["rows"], m["dropped_rows"])
    if not doc["same_n"]:
        log.warning("두 모델의 평가 건수가 다르다. 같은 평가 데이터로 비교한 수치가 아니다")
    _log_mlflow(doc, a.out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
