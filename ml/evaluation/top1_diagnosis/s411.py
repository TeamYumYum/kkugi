"""411(G1 측정) 산출물에서 진단 입력을 읽는다(S15P31E101-433 플랜 2.2).

영수증 사슬로 대조한다. `s3/receipt.json` → `per_truth`·`photos`·`frozen-inputs.json`, `stage-summary.json` → 단계
`result.json` → checkpoint 파일과 `payload` 다이제스트. 재사용 행은 원천 파일 SHA와 행·점수 다이제스트로 본다.
411 산출물 안에는 `stage-summary.json`의 SHA를 담은 영수증이 없으므로, 그 기대 SHA는 호출자가 넘긴다.
하나라도 다르면 코드 4다. checkpoint는 기록된 절대 경로가 아니라 단계 폴더의 같은 파일 이름으로 찾는다.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from guard.paths import reject_sealed

MODELS = ("B8", "v3")


def sha256_file(path: str | Path) -> str:
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def digest(x) -> str:
    """411 `common.digest`와 같은 정규 JSON 다이제스트."""
    text = json.dumps(x, ensure_ascii=False, sort_keys=True, indent=2, allow_nan=False) + "\n"
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def _read(path: Path):
    reject_sealed(path)
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise GuardError(INPUT_REJECTED, f"411 산출물을 읽지 못했다: {path}: {e}") from e


def _pin(path: Path, expected: str, what: str) -> None:
    reject_sealed(path)
    actual = sha256_file(path)
    if actual != expected:
        raise GuardError(INPUT_PIN_MISMATCH, f"{what} SHA {actual}가 기대값 {expected}와 다르다: {path}")


def _stage_vectors(out: Path, summary: list[dict], model: str, codes: list[str]) -> dict[str, list[float]]:
    vectors: dict[str, list[float]] = {}
    for stage in summary:
        if stage["batch"].rsplit("-", 1)[0] != model:
            continue
        folder = out / "stages" / stage["batch"]
        _pin(folder / "result.json", stage["result_sha256"], f"단계 {stage['batch']} result.json")
        for row in _read(folder / "result.json")["rows"]:
            cp_path = folder / "checkpoints" / Path(row["checkpoint_path"].replace("\\", "/")).name
            _pin(cp_path, row["checkpoint_sha256"], f"checkpoint {row['roi_id']}")
            cp = _read(cp_path)
            payload = cp["payload"]
            if not digest(payload) == cp["row_sha256"] == row["row_sha256"] or cp["task"]["roi_id"] != row["roi_id"]:
                raise GuardError(INPUT_PIN_MISMATCH, f"checkpoint 다이제스트가 다르다: {row['roi_id']}")
            if len(payload["full_scores"]) != len(codes) or payload.get("ordered_codes", codes) != codes:
                raise GuardError(INPUT_PIN_MISMATCH, f"점수 벡터의 코드 순서가 모델과 다르다: {row['roi_id']}")
            if row["roi_id"] in vectors:
                raise GuardError(INPUT_REJECTED, f"같은 영역이 두 번 있다: {model} {row['roi_id']}")
            vectors[row["roi_id"]] = payload["full_scores"]
    return vectors


def _reuse_vectors(reuse: dict[str, dict], codes: list[str]) -> dict[str, list[float]]:
    vectors, sources = {}, {}
    for roi, ref in reuse.items():
        path = Path(ref["source_path"])
        if path not in sources:
            _pin(path, ref["source_sha256"], f"재사용 원천 {path.name}")
            sources[path] = _read(path)
        row = sources[path]
        for key in ref["pointer"]:
            row = row[key]
        if digest(row) != ref["row_sha256"] or digest(row["full_scores"]) != ref["scores_sha256"]:
            raise GuardError(INPUT_PIN_MISMATCH, f"재사용 행 다이제스트가 다르다: {roi}")
        if len(row["full_scores"]) != len(codes):
            raise GuardError(INPUT_PIN_MISMATCH, f"재사용 벡터 길이가 모델과 다르다: {roi}")
        vectors[roi] = row["full_scores"]
    return vectors


def load(out_dir: str | Path, stage_summary_sha256: str, models: tuple[str, ...] = MODELS) -> dict:
    """진단 묶음. foods는 per_truth의 모든 음식, roi는 대응된 탐지 영역 ID(`D:<사진>:<두 자리>`) 또는 None이다."""
    out = Path(out_dir)
    receipt_path = out / "s3" / "receipt.json"
    receipt = _read(receipt_path)
    _pin(out / "s3" / "per_truth.json", receipt["outputs"]["per_truth"], "per_truth.json")
    _pin(out / "s3" / "photos.json", receipt["outputs"]["photos"], "photos.json")
    _pin(out / "frozen-inputs.json", receipt["frozen_inputs_sha256"], "frozen-inputs.json")
    _pin(out / "stage-summary.json", stage_summary_sha256, "stage-summary.json")
    per_truth = _read(out / "s3" / "per_truth.json")
    photos = _read(out / "s3" / "photos.json")
    frozen = _read(out / "frozen-inputs.json")
    summary = _read(out / "stage-summary.json")

    codes = {m: frozen["models"][m]["ordered_codes"] for m in models}
    vectors = {}
    for m in models:
        stage = _stage_vectors(out, summary, m, codes[m])
        reused = _reuse_vectors(frozen["reuse"].get(m, {}), codes[m])
        overlap = stage.keys() & reused.keys()
        if overlap:
            raise GuardError(INPUT_REJECTED, f"재사용과 새 실행이 겹친다: {m} {sorted(overlap)[:3]}")
        vectors[m] = {**stage, **reused}

    assignment = {}
    for m in models:
        assignment[m] = {fid: f"D:{p['photo_id']}:{j:02d}" for p in photos[m] for fid, j in p["matches"]}
    if any(assignment[m] != assignment[models[0]] for m in models):
        raise GuardError(INPUT_REJECTED, "모델마다 탐지 대응이 다르다")

    first = per_truth[models[0]]
    foods = []
    for fid in sorted(first):
        rows = {m: per_truth[m][fid] for m in models}
        t = rows[models[0]]
        roi = assignment[models[0]].get(fid)
        foods.append({"id": fid, "photo": t["photo_id"], "cluster": t["cluster"], "name": t["name"], "roi": roi,
                      "not_run": bool(t["not_run"]), "d1_411": {m: bool(rows[m]["D1"]) for m in models}})
        for m in models:
            if roi is not None and not t["not_run"] and roi not in vectors[m]:
                raise GuardError(INPUT_PIN_MISMATCH, f"대응 영역의 벡터가 없다: {m} {roi}")

    return {
        "codes": codes, "foods": foods, "vectors": vectors,
        "rois": {r["roi_id"]: r for r in frozen["rois"]},
        "model_pins": {m: frozen["models"][m]["model_pins"] for m in models},
        "inputs": {"s3_receipt": sha256_file(receipt_path), "frozen_inputs": receipt["frozen_inputs_sha256"],
                   "per_truth": receipt["outputs"]["per_truth"], "photos": receipt["outputs"]["photos"],
                   "stage_summary": stage_summary_sha256},
    }
