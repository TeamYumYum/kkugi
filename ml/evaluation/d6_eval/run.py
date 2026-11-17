"""W11: G3 동결 모델로 봉인 자료 D6를 한 번 평가한다(S15P31E101-745).

순서가 1회 제한을 지킨다.

1. 사진을 모델에 넣기 전에 입력을 모두 검사하고 모델을 연다. 설정·군집 파일 SHA, 정답, 사진 bytes SHA,
   G3 기록(`g3_record.validate`), 동결 폴더와 G3 SHA 대조다. 여기서 실패하면 원장에 아무것도 쓰지 않는다.
2. `authorize_d6_eval`로 원장에 `d6_eval` 행과 표지 파일을 남긴다. 이 뒤로는 실패해도 접근 1회로 센다.
3. 동결 파일로 서빙과 같은 추론을 하고, 채점하고, 익명 집계만 출력한다. 출력 SHA를 원장 `w11_result` 행에 남긴다.

매핑과 sim 표는 G3 기록이 가리키는 동결 파일을 읽는다. 사진 ID·SHA·음식 이름·영역 좌표는 출력에 넣지 않는다.

    cd ml && python -m evaluation.d6_eval.run --record <g3_record.json> --ledger ~/runs/S15P31E101-427/ledger.jsonl \\
        --truth <정답.json> --clusters <d6_clusters_20261030_v2.1.json> --images <봉인 사진 폴더> --out <결과.json> --run-id <ID>
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import platform
import sys
from collections import Counter
from pathlib import Path

from evaluation.d6_eval import score, truth
from guard import g3_record
from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli
from guard.ledger import Ledger

CONFIG = Path(__file__).with_name("w11-config.json")
REPO = Path(__file__).resolve().parents[3]


def _sha_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _sha(path) -> str:
    return _sha_bytes(Path(path).read_bytes())


def _clusters(path, cfg: dict) -> dict:
    data = Path(path).read_bytes()
    c = cfg["clusters"]
    if _sha_bytes(data) != c["sha256"]:
        raise ValueError("군집 파일 SHA가 설정의 고정값과 다르다")
    doc = json.loads(data)
    if doc.get("schema") != c["schema"] or not str(doc.get("scope", "")).startswith(c["scope_prefix"]):
        raise ValueError("군집 파일의 schema나 scope가 다르다")
    scope = list(doc["scope_photo_ids"])
    cluster_of = {a["photo_id"]: a["cluster_id"] for a in doc["assignments"]}
    if len(set(scope)) != len(scope) or set(cluster_of) != set(scope):
        raise ValueError("군집 배정이 범위 사진과 하나씩 맞지 않는다")
    if len(scope) != c["photos"] or len(set(cluster_of.values())) != c["clusters"]:
        raise ValueError("범위 사진 수나 군집 수가 설정과 다르다")
    return cluster_of


def _frozen(record_doc: dict) -> tuple[dict, set, set]:
    """G3 기록의 매핑·sim 표에서 (코드 → 정준 ID, sim 쌍, 정답에 허용할 정준 ID)."""
    art = record_doc["artifacts"]
    mapping = json.loads(Path(art["mapping"]["path"]).read_text(encoding="utf-8"))
    if mapping.get("status") != "approved":
        raise ValueError("동결 매핑이 승인 상태가 아니다")
    to_canonical = {r["code"]: r["canonical_id"] for r in mapping["rows"]}
    sim = json.loads(Path(art["sim_table"]["path"]).read_text(encoding="utf-8"))
    pairs = {(p["truth"], p["candidate"]) for p in sim["pairs"]}
    allowed = set(to_canonical.values()) | {e["id"] for e in sim.get("eval_only_ids", [])}
    return to_canonical, pairs, allowed


def _images(images_dir, scope: set[str]) -> dict:
    """봉인 사진 폴더에서 bytes SHA → 경로. 사진을 디코드하지 않는다."""
    found = {}
    for p in sorted(Path(images_dir).rglob("*")):
        if p.is_file():
            sha = _sha(p)
            if sha in scope:
                found.setdefault(sha, p)
    if set(found) != scope:
        raise ValueError(f"범위 사진 {len(scope - set(found))}장을 사진 폴더에서 찾지 못했다")
    return found


def _versions(*names) -> dict:
    from importlib import metadata
    out = {}
    for n in names:
        try:
            out[n] = metadata.version(n)
        except metadata.PackageNotFoundError:
            out[n] = None
    return out


def run(*, record, rules: dict, ledger: Ledger, run_id: str, truth_path, clusters_path, images_dir, out_path,
        cfg: dict, predictor_factory, rules_sha: str | None = None) -> dict:
    out_path = Path(out_path)
    if out_path.exists():
        raise ValueError(f"출력 파일이 이미 있다: {out_path}")
    # 1. 승인 전 검사. 원장에 쓰지 않는다.
    record_doc = g3_record.validate(record, rules, ledger)
    cluster_of = _clusters(clusters_path, cfg)
    scope = set(cluster_of)
    to_canonical, sim, allowed = _frozen(record_doc)
    photos = truth.load(truth_path, scope_ids=scope, allowed_ids=allowed)
    paths = _images(images_dir, scope)
    predict = predictor_factory(record_doc)  # 모델 적재 실패로 접근 횟수를 쓰지 않도록 승인 전에 연다

    # 2. D6 접근 1회.
    g3_record.authorize_d6_eval(record, rules, ledger, run_id, rules_sha)

    # 3. 추론·채점.
    results, regions_total, unmatched, whole = [], 0, 0, 0
    for photo in sorted(photos, key=lambda p: p.photo_id):
        regions = predict(paths[photo.photo_id].read_bytes())
        regions_total += len(regions)
        whole += any(r.box is None for r in regions)
        if photo.status != "labeled":
            unmatched += sum(r.box is not None for r in regions)
            continue
        objs, n = score.score_photo(photo, regions, to_canonical=to_canonical, sim=sim, cfg=cfg)
        results.extend(objs)
        unmatched += n

    labeled = [p for p in photos if p.status == "labeled"]
    flags = Counter(k for p in labeled for o in p.objects for k in truth.FLAGS if getattr(o, k))
    doc = {
        "schema": "w11-result/1",
        "run_id": run_id,
        "inputs": {"g3_record_sha256": _sha(record), "truth_sha256": _sha(truth_path), "clusters_sha256": _sha(clusters_path),
                   "config_sha256": _sha_bytes(json.dumps(cfg, sort_keys=True, ensure_ascii=False).encode("utf-8"))},
        "photos": {"scope": len(scope), "labeled": len(labeled),
                   "excluded": dict(sorted(Counter(p.status for p in photos if p.status != "labeled").items()))},
        "objects": {"targets": len(results), "supported": sum(r.supported for r in results),
                    "not_target": dict(sorted(flags.items()))},
        "regions": {"total": regions_total, "unmatched": unmatched, "whole_photo_photos": whole},
        "metrics": score.aggregate(results, cluster_of, cfg),
        "environment": {"python": platform.python_version(), **_versions(*SERVING_PACKAGES)},
    }
    data = (json.dumps(doc, ensure_ascii=False, indent=1) + "\n").encode("utf-8")
    with open(out_path, "xb") as f:
        f.write(data)
    ledger.append({"run_id": run_id, "stage": "w11_result", "output_path": str(out_path), "output_sha": _sha_bytes(data),
                   "g3_record_sha": doc["inputs"]["g3_record_sha256"], "exit_code": 0})
    return doc


SERVING_PACKAGES = ("onnxruntime", "pillow", "numpy")


def check_serving_pins(requirements: str, installed: dict) -> None:
    """추론 패키지가 `ai/requirements.txt`의 고정 버전과 같아야 운영과 같은 추론이다. 다르면 승인 전에 멈춘다."""
    pins = {}
    for line in requirements.splitlines():
        name, sep, version = line.split("#")[0].strip().partition("==")
        if sep:
            pins[name.strip().lower()] = version.strip()
    diff = {n: (installed.get(n), pins.get(n)) for n in SERVING_PACKAGES if installed.get(n) != pins.get(n)}
    if diff:
        raise ValueError(f"추론 패키지 버전이 ai/requirements.txt와 다르다(설치, 고정): {diff}")


def serving_predictor(record_doc: dict):
    """동결 파일 폴더로 `ai/app/services`를 띄워 운영과 같은 추론을 한다. 시간 마감 폴백만 끈다."""
    art = record_doc["artifacts"]
    folders = {"classifier": Path(art["model"]["path"]).parent, "detector": Path(art["detector"]["path"]).parent}
    expect = {("classifier", "model.onnx"): "model", ("classifier", "classes.json"): "dictionary",
              ("classifier", "preprocess.json"): "preprocess", ("detector", "model.onnx"): "detector",
              ("detector", "detector.json"): "thresholds"}
    for (folder, name), slot in expect.items():
        if _sha(folders[folder] / name) != art[slot]["sha256"]:
            raise ValueError(f"{folder}/{name}가 G3 {slot} 슬롯과 다르다")
    check_serving_pins((REPO / "ai" / "requirements.txt").read_text(encoding="utf-8"), _versions(*SERVING_PACKAGES))
    sys.path.insert(0, str(REPO / "ai"))
    from app.model_loader import LoadedModel
    from app.services import vision_service

    vision_service.set_model(LoadedModel("nyamnyam-vision", "g3", "frozen", str(folders["classifier"]), "cache"))
    vision_service.set_detector(LoadedModel("nyamnyam-vision-detector", "g3", "frozen", str(folders["detector"]), "cache"))
    vision_service.DEADLINE_SECONDS = math.inf
    top_k = json.loads(CONFIG.read_text(encoding="utf-8"))["top_k"]

    def predict(image_bytes: bytes):
        return score.regions_from_serving(vision_service.recognize(image_bytes, top_k, True), top_k)

    return predict


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(description="W11 D6 1회 평가")
    for name in ("--record", "--ledger", "--truth", "--clusters", "--images", "--out", "--run-id"):
        p.add_argument(name, required=True)
    p.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    args = p.parse_args(argv)
    ledger = Ledger(args.ledger)
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    cfg = json.loads(CONFIG.read_text(encoding="utf-8"))
    try:
        doc = run(record=args.record, rules=info["rules"], ledger=ledger, run_id=args.run_id, truth_path=args.truth,
                  clusters_path=args.clusters, images_dir=args.images, out_path=args.out, cfg=cfg,
                  predictor_factory=serving_predictor, rules_sha=info["rules_sha"])
    except ValueError as e:
        raise GuardError(INPUT_REJECTED, str(e)) from e
    print(json.dumps({"out": args.out, "top3_supported": doc["metrics"]["top3_supported"]}, ensure_ascii=False))


if __name__ == "__main__":
    sys.exit(run_cli(main))
