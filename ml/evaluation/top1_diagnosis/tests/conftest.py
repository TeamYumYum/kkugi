"""top1_diagnosis 테스트 공용 준비물. 모든 자료는 합성이다. 411 실제 산출물과 개발 사진은 쓰지 않는다.

`ml/`을 import 경로에 올려 `guard`와 `evaluation.top1_diagnosis`를 CLI(`cd ml && python -m ...`)와 같은 이름으로 읽는다.
"""

from __future__ import annotations

import copy
import hashlib
import json
import sys
from pathlib import Path

ML = Path(__file__).resolve().parents[3]
if str(ML) not in sys.path:
    sys.path.insert(0, str(ML))

from evaluation.top1_diagnosis.s411 import digest
from guard import rules as rules_mod

V3_CODES = ["E0", "E1", "E2", "E3"]
B8_CODES = ["E0", "E1", "N0", "E2", "N1", "E3"]
CLUSTERS = [f"C{i}" for i in range(9)]


def rules() -> dict:
    return copy.deepcopy(rules_mod.load(rules_mod.DEFAULT_RULES))


def scores(codes: list[str], ranking: list[str]) -> list[float]:
    """`ranking` 앞쪽 코드부터 높은 점수. 나머지는 낮은 같은 점수다."""
    out = [0.01] * len(codes)
    for rank, code in enumerate(ranking):
        out[codes.index(code)] = 0.9 - 0.1 * rank
    return out


def food(fid: str, cluster: str, name: str, b8: list[str] | None = None, v3: list[str] | None = None,
         matched: bool = True, not_run: bool = False) -> dict:
    """`b8`·`v3`는 점수 순위 앞부분이다. 411 D1은 그 순위의 Top1으로 채운다."""
    return {"id": fid, "cluster": cluster, "name": name, "b8": b8 or [name], "v3": v3 or [name],
            "matched": matched, "not_run": not_run}


def bundle(foods: list[dict]) -> dict:
    """s411.load와 같은 모양의 묶음."""
    out = {"codes": {"B8": B8_CODES, "v3": V3_CODES}, "foods": [], "vectors": {"B8": {}, "v3": {}}, "rois": {},
           "model_pins": {}, "inputs": {}}
    for f in foods:
        photo = f["id"].split("-")[0]
        roi = f"D:{photo}:{len(out['foods']):02d}" if f["matched"] and not f["not_run"] else None
        d1 = {"B8": False, "v3": False}
        if roi is not None:
            out["vectors"]["B8"][roi] = scores(B8_CODES, f["b8"])
            out["vectors"]["v3"][roi] = scores(V3_CODES, [c for c in f["v3"] if c in V3_CODES])
            d1 = {"B8": f["b8"][0] == f["name"], "v3": f["v3"][0] == f["name"]}
        out["foods"].append({"id": f["id"], "photo": photo, "cluster": f["cluster"], "name": f["name"], "roi": roi,
                             "not_run": f["not_run"], "d1_411": d1})
    return out


def spread(n_ok_b8: int, n_ok_v3: int, total: int, masked_extra: int = 0) -> list[dict]:
    """기존 음식 `total`개를 9군집에 고르게 나눈다. B8 정답 n_ok_b8, 마스크로 더 맞는 음식 masked_extra, v3 정답 n_ok_v3."""
    out = []
    for i in range(total):
        name = V3_CODES[i % len(V3_CODES)]
        wrong = next(c for c in V3_CODES if c != name)
        if i < n_ok_b8:
            b8 = [name]
        elif i < n_ok_b8 + masked_extra:
            b8 = ["N0", name]
        else:
            b8 = [wrong]
        v3 = [name] if i < n_ok_v3 else [wrong]
        out.append(food(f"p{i:03d}-t01", CLUSTERS[i % 9], name, b8, v3))
    return out


def write_json(path: Path, doc) -> str:
    path.parent.mkdir(parents=True, exist_ok=True)
    data = json.dumps(doc, ensure_ascii=False, indent=1).encode("utf-8")
    path.write_bytes(data)
    return hashlib.sha256(data).hexdigest()


def summary_sha(out: Path) -> str:
    return hashlib.sha256((out / "stage-summary.json").read_bytes()).hexdigest()


def write_s411(root: Path, b: dict, reuse_roi: str | None = None) -> Path:
    """묶음을 411 산출물 폴더 모양으로 쓴다. `reuse_roi`의 B8 벡터는 재사용 원천 파일에서 읽게 한다."""
    out = root / "out-v1"
    per_truth, photos = {}, {}
    for m in ("B8", "v3"):
        per_truth[m] = {f["id"]: {"D1": f["d1_411"][m], "cluster": f["cluster"], "name": f["name"],
                                  "photo_id": f["photo"], "not_run": f["not_run"], "matched": f["roi"] is not None}
                        for f in b["foods"]}
        by_photo: dict[str, dict] = {}
        for f in b["foods"]:
            p = by_photo.setdefault(f["photo"], {"photo_id": f["photo"], "cluster": f["cluster"], "matches": [],
                                                 "not_run": f["not_run"]})
            if f["roi"] is not None:
                p["matches"].append([f["id"], int(f["roi"].rsplit(":", 1)[1])])
        photos[m] = list(by_photo.values())
    reuse = {"B8": {}, "v3": {}}
    summary = []
    for m in ("B8", "v3"):
        batch = f"{m}-01"
        rows = []
        for roi, vec in b["vectors"][m].items():
            if m == "B8" and roi == reuse_roi:
                row = {"full_scores": vec, "roi": roi}
                src = root / "reuse" / "result.json"
                reuse["B8"][roi] = {"pointer": ["rows", 0], "row_sha256": digest(row), "scores_sha256": digest(vec),
                                    "source_path": str(src), "source_sha256": write_json(src, {"rows": [row]})}
                continue
            payload = {"full_scores": vec, "ordered_codes": b["codes"][m]}
            task = {"roi_id": roi}
            cp = {"payload": payload, "row_sha256": digest(payload), "task": task, "task_sha256": digest(task)}
            name = digest(task) + ".checkpoint.json"
            sha = write_json(out / "stages" / batch / "checkpoints" / name, cp)
            rows.append({"roi_id": roi, "checkpoint_path": "C:\\gone\\worktree\\checkpoints\\" + name,
                         "checkpoint_sha256": sha, "row_sha256": digest(payload), "task_sha256": digest(task)})
        summary.append({"batch": batch, "result_sha256": write_json(out / "stages" / batch / "result.json", {"rows": rows})})
    frozen = {"models": {m: {"ordered_codes": b["codes"][m], "model_pins": {}} for m in ("B8", "v3")},
              "reuse": reuse, "rois": [{"roi_id": r} for r in b["vectors"]["B8"]]}
    receipt = {"outputs": {"per_truth": write_json(out / "s3" / "per_truth.json", per_truth),
                           "photos": write_json(out / "s3" / "photos.json", photos)},
               "frozen_inputs_sha256": write_json(out / "frozen-inputs.json", frozen)}
    write_json(out / "s3" / "receipt.json", receipt)
    write_json(out / "stage-summary.json", summary)
    return out
