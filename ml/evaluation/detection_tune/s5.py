"""G2-S5 W08-1: OWLv2 점수 임계값·질의·상자 여백을 학습 없이 조정한다(S15P31E101-435).

    # 1) 질의 묶음 하나를 v2 val 조각(434 S3 stage의 val 조각)에 낮은 임계값으로 탐지한다. guard.gpu_launch(S5) 아래에서만
    python -m evaluation.detection_tune.s5 detect --stage <434 stage.json> --stage-sha S --grid <s5-grid.json> \\
        --query-set Q1 --snapshot <snapshot> --overlay <overlay> --processes 8 --out-dir <새 폴더> --ledger L --run-id R

    # 2) 질의 묶음별 탐지 결과로 임계값×여백 그리드를 채점하고 채택 설정을 고른다(CPU)
    python -m evaluation.detection_tune.s5 score --stage <434 stage.json> --stage-sha S --labels <labels.csv> \\
        --labels-sha S --grid <s5-grid.json> --detect Q0 <detect.json> S --detect Q1 ... \\
        --reference <434 detect.json> S --out-dir <새 폴더> --ledger L --run-id R

그리드·채택 규칙은 커밋된 `s5-grid.json`에서만 읽는다. 결과를 보기 전에 고정했기 때문이다. 과검출 증가 상한은 커밋된
`g2-rules.json`의 `w08_1`과 같아야 한다. 임계값은 탐지 임계값(`detect_threshold`) 이상의 출력에 점수 필터로 적용한다.
NMS는 점수 내림차순 탐욕이라 높은 임계값으로 다시 돈 결과와 같다. `--reference`(434 기본 설정 결과)와 기준선 설정의
상자를 사진마다 비교해 이 동치를 확인한다.
대응은 crop_source와 같다(IoU 0.5 이상 중 IoU, 점수, 출력 순서). 과검출은 사진의 탐지 수에서 대응된 1개를 뺀 수다.
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import subprocess
import sys
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from guard import rules as rules_mod
from guard.exit_codes import GPU_ENV_REJECTED, INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from training.w09a import common, crop_source

JIRA = "S15P31E101-435"
HERE = Path(__file__).resolve().parent
GRID = HERE / "s5-grid.json"
REPORT_NAME, DETECT_NAME = "s5_report.json", "detect.json"


# ----------------------------------------------------------------------------- 그리드


def load_grid(path: str | Path, expected: str | None, rules: dict) -> dict:
    """커밋된 그리드만 읽는다. 작업 파일이 커밋본과 다르거나 규칙의 과검출 상한과 다르면 거부한다."""
    committed, _ = rules_mod.committed_sha(path)
    common.pin(path, expected or committed, "S5 그리드")
    if expected and expected != committed:
        raise GuardError(INPUT_PIN_MISMATCH, f"S5 그리드 기대 SHA {expected}가 커밋본 {committed}와 다르다")
    grid = json.loads(Path(path).read_text(encoding="utf-8"))
    if grid.get("schema") != "s5-grid-v1":
        raise GuardError(INPUT_REJECTED, f"모르는 그리드 schema다: {grid.get('schema')}")
    rule_max = rules_mod.require(rules, "w08_1", "max_false_positive_increase_per_photo")
    if grid["adoption"]["max_false_positive_increase_per_photo"] != rule_max:
        raise GuardError(INPUT_PIN_MISMATCH, f"그리드 과검출 상한이 규칙 w08_1({rule_max})과 다르다")
    if min(grid["thresholds"]) < grid["detect_threshold"]:
        raise GuardError(INPUT_REJECTED, "그리드 임계값이 탐지 임계값보다 낮다")
    return grid


def configs(grid: dict) -> list[dict]:
    return [{"query_set": q, "threshold": t, "margin": m}
            for q in grid["query_sets"] for t in grid["thresholds"] for m in grid["margins"]]


def config_key(cfg: dict) -> str:
    return f"{cfg['query_set']}|t={cfg['threshold']}|m={cfg['margin']}"


# ----------------------------------------------------------------------------- 상자 처리


def filter_dets(dets: list[dict], threshold: float) -> list[dict]:
    """임계값 이상인 탐지만 출력 순서대로 남긴다. 실행기 출력의 점수는 넷째 자리로 반올림돼 있다."""
    return [d for d in dets if d["score"] >= threshold]


def apply_margin(box, size, margin: float) -> list[int]:
    """상자 각 변을 폭·높이의 `margin` 비율만큼 늘리거나(양수) 줄이고(음수) 사진 안으로 자른다."""
    x0, y0, x1, y1 = box
    dx, dy = (x1 - x0) * margin, (y1 - y0) * margin
    w, h = size
    nx0, ny0 = max(0.0, x0 - dx), max(0.0, y0 - dy)
    nx1, ny1 = min(float(w), x1 + dx), min(float(h), y1 + dy)
    return [round(nx0), round(ny0), round(max(nx0, nx1)), round(max(ny0, ny1))]


def edge_bin(gt, size, px: int) -> str:
    """정답 상자가 사진 가장자리에 닿으면 잘림(가림 대리 지표)으로 본다."""
    w, h = size
    return "edge" if gt[0] <= px or gt[1] <= px or gt[2] >= w - px or gt[3] >= h - px else "inner"


def evaluate(photos: list[dict], dets_by_photo: dict, cfg: dict, grid: dict) -> dict:
    """한 설정의 재현율·과검출과 크기·가림 대리 지표·출처별 재현율."""
    groups = {k: defaultdict(lambda: [0, 0]) for k in ("by_size", "by_multi_food", "by_edge", "by_source")}
    fp_by_multi = defaultdict(int)
    matched = fp_total = 0
    fp_hist = Counter()
    for p in photos:
        found = dets_by_photo[p["name"]]
        kept = [{**d, "box": apply_margin(d["box"], found["size"], cfg["margin"])}
                for d in filter_dets(found["dets"], cfg["threshold"])]
        hit = crop_source.best_match(p["gt_box"], kept) is not None
        fp = len(kept) - hit
        matched += hit
        fp_total += fp
        fp_hist[min(fp, 3)] += 1
        fp_by_multi[p["multi_food"]] += fp
        for key, value in (("by_size", crop_source.size_bin(p["gt_box"], found["size"])),
                           ("by_multi_food", p["multi_food"]),
                           ("by_edge", edge_bin(p["gt_box"], found["size"], grid["edge_px"])),
                           ("by_source", p["source"])):
            groups[key][value][0] += 1
            groups[key][value][1] += hit
    n = len(photos)
    out = {**cfg, "photos": n, "matched": matched, "recall": matched / n if n else 0.0,
           "fp_total": fp_total, "fp_per_photo": fp_total / n if n else 0.0,
           "fp_hist": {("3+" if k == 3 else str(k)): v for k, v in sorted(fp_hist.items())}}
    for key, g in groups.items():
        out[key] = {k: {"total": a, "matched": b, "recall": b / a} for k, (a, b) in sorted(g.items())}
    for k, v in out["by_multi_food"].items():  # 다중 음식 사진의 과검출은 다른 음식을 맞힌 상자일 수 있다(W1 F4)
        v["fp_per_photo"] = fp_by_multi[k] / v["total"]
    return out


def choose(rows: list[dict], grid: dict) -> dict:
    """결과를 보기 전에 고정한 순서로 채택 설정을 고른다. 과검출 증가가 상한을 넘는 설정은 후보가 아니다."""
    base_cfg = grid["baseline"]
    base = next(r for r in rows if all(r[k] == base_cfg[k] for k in base_cfg))
    limit = grid["adoption"]["max_false_positive_increase_per_photo"]
    order = list(grid["query_sets"])
    eligible = [r for r in rows if r["fp_per_photo"] - base["fp_per_photo"] <= limit]
    # ±m 동점은 양수 여백(크롭이 정답을 덜 자름)을 앞에 둔다(W1 F2, 결과 보기 전 결정)
    best = min(eligible, key=lambda r: (-r["matched"], r["fp_total"], -r["threshold"], abs(r["margin"]), -r["margin"],
                                        order.index(r["query_set"])))
    beats = best["matched"] > base["matched"]
    adopted = best if beats or not grid["adoption"]["must_beat_baseline"] else base
    return {"baseline": config_key(base), "baseline_recall": base["recall"], "baseline_fp_per_photo": base["fp_per_photo"],
            "eligible": len(eligible), "excluded_by_fp": len(rows) - len(eligible), "best_eligible": config_key(best),
            "adopted": config_key(adopted), "adopted_changed": adopted is not base, "adopted_recall": adopted["recall"],
            "adopted_fp_per_photo": adopted["fp_per_photo"],
            "fp_increase": adopted["fp_per_photo"] - base["fp_per_photo"],
            "w08_2_recall_condition_met": adopted["recall"] < grid["w08_2_recall_below"]}


# ----------------------------------------------------------------------------- 입력


def val_photos(stage_doc: dict, labels: Path) -> list[dict]:
    """stage의 val 조각 사진과 labels.csv의 multi_food를 잇는다."""
    multi = {}
    with open(labels, encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            multi[(r["source"], r["stem"])] = r.get("multi_food") or "unknown"
    photos = []
    for chunk in stage_doc["chunks"]:
        if chunk["split"] != "val":
            continue
        for name, item in sorted(chunk["items"].items()):
            if item["split"] != "val":
                raise GuardError(INPUT_REJECTED, f"val 조각에 val이 아닌 사진이 있다: {name}")
            photos.append({"name": name, "chunk": chunk["name"], "gt_box": item["gt_box"], "source": item["source"],
                           "multi_food": multi.get((item["source"], item["stem"]), "unknown")})
    if not photos:
        raise GuardError(INPUT_REJECTED, "stage에 val 사진이 없다")
    return photos


def check_record(name: str, det_path: Path, rec_path: Path, items: dict, lock_sha: str, lock_det: dict,
                 expected_params: dict) -> dict:
    """실행 기록이 커밋된 lock, 결정성 확인, 출력 SHA, 입력 사진 SHA와 이어지고 바꾼 매개변수가 그리드 그대로인지 본다."""
    det_bytes = det_path.read_bytes()
    rec = json.loads(rec_path.read_text(encoding="utf-8"))
    problems = []
    if rec.get("env_lock_sha256") != lock_sha:
        problems.append("env_lock_sha256이 커밋된 lock과 다르다")
    if rec.get("determinism_validated") is not True:
        problems.append("determinism_validated가 true가 아니다")
    if rec.get("output_sha256") != rules_mod.sha256_bytes(det_bytes):
        problems.append("탐지 출력 SHA가 실행 기록과 다르다")
    want = {**lock_det, **expected_params}
    if rec.get("params") != want:
        problems.append(f"실행 매개변수가 그리드와 다르다: {rec.get('params')}")
    if set((rec.get("overrides") or {})) - {"threshold", "queries"}:
        problems.append(f"임계값·질의 밖의 매개변수를 바꿨다: {rec.get('overrides')}")
    rec_inputs = rec.get("inputs") or {}
    if set(rec_inputs) != set(items) or any(rec_inputs[n] != items[n]["sha256"] for n in items):
        problems.append("탐지 입력이 조각 목록·사진 SHA와 다르다")
    dets = json.loads(det_bytes.decode("utf-8"))
    if set(dets) != set(items):
        problems.append("탐지 출력 사진이 조각 목록과 다르다")
    if problems:
        raise GuardError(INPUT_PIN_MISMATCH, f"{name}: " + "; ".join(problems))
    return dets


def val_chunks(stage_doc: dict) -> dict:
    return {c["name"]: c for c in stage_doc["chunks"] if c["split"] == "val"}


# ----------------------------------------------------------------------------- detect


def detect(args: argparse.Namespace, rules: dict):
    if os.environ.get("CUDA_VISIBLE_DEVICES") != "0":
        raise GuardError(GPU_ENV_REJECTED, "CUDA_VISIBLE_DEVICES가 정확히 0이어야 한다")
    grid = load_grid(args.grid, args.grid_sha, rules)
    if args.query_set not in grid["query_sets"]:
        raise GuardError(INPUT_REJECTED, f"그리드에 없는 질의 묶음이다: {args.query_set}")
    stage_path, out_dir = Path(args.stage), Path(args.out_dir)
    common.pin(stage_path, args.stage_sha, "stage.json")
    chunks = val_chunks(json.loads(stage_path.read_text(encoding="utf-8")))
    lock_sha, lock_commit, lock = crop_source.lock_reference()
    if lock["inference"].get("batch_size_fixed") is not True:
        raise GuardError(INPUT_PIN_MISMATCH, "커밋된 OWLv2 lock의 batch_size_fixed가 true가 아니다")
    if not 1 <= args.processes <= args.cpus <= common.CPU_BUDGET:
        raise GuardError(INPUT_REJECTED, f"--processes ≤ --cpus ≤ CPU 예산 {common.CPU_BUDGET}이어야 한다")
    groups = crop_source.assign(list(chunks), args.processes)
    sizes = crop_source.check_balance(groups, chunks)
    threads = args.cpus // args.processes
    env = {**os.environ, **common.thread_env(threads)}
    queries = grid["query_sets"][args.query_set]
    params = {"threshold": grid["detect_threshold"], "queries": queries}
    out_dir.mkdir(parents=True)

    def command(name: str) -> list[str]:
        return [args.python, "-m", args.detector_module, "run", "--snapshot", args.snapshot, "--overlay", args.overlay,
                "--inputs", str(stage_path.parent / chunks[name]["dir"]), "--out", str(out_dir / f"{name}.det.json"),
                "--record", str(out_dir / f"{name}.rec.json"), "--threshold", str(grid["detect_threshold"]),
                "--queries", *queries]

    def run_group(group: list[str]) -> dict[str, int]:
        status = {}
        for name in group:
            with open(out_dir / f"{name}.log", "xb") as log:
                status[name] = subprocess.run(command(name), cwd=common.ML, env=env, stdout=log,
                                              stderr=subprocess.STDOUT).returncode
        return status

    with ThreadPoolExecutor(len(groups)) as ex:
        exits = {n: c for r in ex.map(run_group, groups) for n, c in r.items()}
    failed = sorted(n for n, c in exits.items() if c != 0)
    files = {}
    for name in sorted(set(chunks) - set(failed)):
        det, rec = out_dir / f"{name}.det.json", out_dir / f"{name}.rec.json"
        check_record(name, det, rec, chunks[name]["items"], lock_sha, lock["detector"], params)
        files[name] = {"detections": common.pin(det, None, "탐지 출력"), "record": common.pin(rec, None, "실행 기록")}
    doc = {"inputs": {"stage": args.stage_sha, "grid": common.pin(args.grid, None, "S5 그리드"), "env_lock": lock_sha,
                      "env_lock_commit": lock_commit},
           "query_set": args.query_set, "params": params, "processes": args.processes, "omp_num_threads": threads,
           "detector_module": args.detector_module, "groups": groups, "group_images": sizes,
           "exit_codes": dict(sorted(exits.items())), "failed": failed, "chunks": files}
    if failed:
        raise common.Stop(f"탐지 자식 {len(failed)}개가 실패했다: {failed[:5]}", doc, common.CHILD_FAILED)
    return doc, []


# ----------------------------------------------------------------------------- score


def load_detect(path: str, expected: str, stage_sha: str, chunks: dict, lock_sha: str, lock_det: dict,
                params: dict | None, grid_sha: str | None = None) -> dict:
    """detect 결과(또는 434 S3 결과)의 조각 출력을 기록과 대조해 사진별 탐지로 합친다. `params`가 None이면 lock 기본값이다."""
    common.pin(path, expected, "detect 결과")
    doc = json.loads(Path(path).read_text(encoding="utf-8"))
    if doc["inputs"]["stage"] != stage_sha:
        raise GuardError(INPUT_PIN_MISMATCH, f"detect 결과의 stage SHA가 다르다: {path}")
    if params is not None and doc.get("params") != params:
        raise GuardError(INPUT_PIN_MISMATCH, f"detect 결과의 매개변수가 그리드와 다르다: {path}")
    if grid_sha is not None and doc["inputs"].get("grid") != grid_sha:  # detect 뒤 그리드 변경 거부(W1 F3)
        raise GuardError(INPUT_PIN_MISMATCH, f"detect 때 그리드 SHA가 채점 그리드와 다르다: {path}")
    base, merged = Path(path).parent, {}
    for name, chunk in chunks.items():
        shas = doc["chunks"].get(name)
        if shas is None:
            raise GuardError(INPUT_REJECTED, f"detect 결과에 val 조각 {name}이 없다: {path}")
        det, rec = base / f"{name}.det.json", base / f"{name}.rec.json"
        common.pin(det, shas["detections"], f"{name} 탐지 출력")
        common.pin(rec, shas["record"], f"{name} 실행 기록")
        merged.update(check_record(name, det, rec, chunk["items"], lock_sha, lock_det, params or {}))
    return merged


def reproduction(reference: dict, ours: dict, threshold: float) -> dict:
    """434 기본 설정 결과와, 낮은 임계값 결과를 기준 임계값으로 거른 결과를 사진마다 비교한다."""
    mismatched = sorted(n for n in reference if reference[n]["dets"] != filter_dets(ours[n]["dets"], threshold))
    return {"photos": len(reference), "mismatched": len(mismatched), "examples": mismatched[:10]}


def score(args: argparse.Namespace, rules: dict):
    grid = load_grid(args.grid, args.grid_sha, rules)
    stage_doc = json.loads(Path(args.stage).read_text(encoding="utf-8"))
    common.pin(args.stage, args.stage_sha, "stage.json")
    labels_sha = common.pin(args.labels, args.labels_sha, "labels.csv")
    chunks = val_chunks(stage_doc)
    photos = val_photos(stage_doc, Path(args.labels))
    lock_sha, lock_commit, lock = crop_source.lock_reference()
    given = {q: (p, s) for q, p, s in args.detect}
    if sorted(given) != sorted(grid["query_sets"]) or len(given) != len(args.detect):
        raise GuardError(INPUT_REJECTED, f"질의 묶음마다 detect 결과 하나가 필요하다: {sorted(given)}")
    grid_sha = common.pin(args.grid, None, "S5 그리드")
    dets = {q: load_detect(p, s, args.stage_sha, chunks, lock_sha, lock["detector"],
                           {"threshold": grid["detect_threshold"], "queries": grid["query_sets"][q]}, grid_sha)
            for q, (p, s) in given.items()}
    base = grid["baseline"]
    if grid["query_sets"][base["query_set"]] != lock["detector"]["queries"] or base["threshold"] != lock["detector"]["threshold"]:
        raise GuardError(INPUT_PIN_MISMATCH, "그리드 기준선이 커밋된 lock 기본 매개변수와 다르다")
    reference = load_detect(args.reference[0], args.reference[1], args.stage_sha, chunks, lock_sha, lock["detector"], None)
    repro = reproduction(reference, dets[base["query_set"]], base["threshold"])
    limit = grid["reproduction_max_mismatch_permille"]
    rows = [evaluate(photos, dets[c["query_set"]], c, grid) for c in configs(grid)]
    doc = {"inputs": {"stage": args.stage_sha, "labels_csv": labels_sha, "grid": common.pin(args.grid, None, "S5 그리드"),
                      "detect": {q: s for q, (_, s) in given.items()}, "reference": args.reference[1],
                      "env_lock": lock_sha, "env_lock_commit": lock_commit},
           "reproduction": repro, "decision": choose(rows, grid), "rows": rows}
    if repro["mismatched"] * 1000 > limit * repro["photos"]:
        raise common.Stop(f"기준선 재현 불일치 {repro['mismatched']}/{repro['photos']}가 {limit}‰를 넘는다", doc)
    return doc, []


# ----------------------------------------------------------------------------- CLI


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = parser.add_subparsers(dest="cmd", required=True)
    d = sub.add_parser("detect")
    d.add_argument("--stage", required=True)
    d.add_argument("--stage-sha", required=True)
    d.add_argument("--grid", default=str(GRID))
    d.add_argument("--grid-sha")
    d.add_argument("--query-set", required=True)
    d.add_argument("--snapshot", required=True)
    d.add_argument("--overlay", required=True)
    d.add_argument("--processes", type=int, default=8)
    d.add_argument("--cpus", type=int, default=common.CPU_BUDGET)
    d.add_argument("--python", default=sys.executable)
    d.add_argument("--detector-module", default=crop_source.DETECTOR_MODULE, help="테스트용. 실제 실행은 기본값만 쓴다")
    d.add_argument("--out-dir", required=True)
    common.add_common_args(d)
    s = sub.add_parser("score")
    s.add_argument("--stage", required=True)
    s.add_argument("--stage-sha", required=True)
    s.add_argument("--labels", required=True)
    s.add_argument("--labels-sha", required=True)
    s.add_argument("--grid", default=str(GRID))
    s.add_argument("--grid-sha")
    s.add_argument("--detect", nargs=3, action="append", required=True, metavar=("QUERY_SET", "DETECT_JSON", "SHA256"))
    s.add_argument("--reference", nargs=2, required=True, metavar=("DETECT_JSON", "SHA256"),
                   help="434 S3 기본 설정 detect 결과. 기준선 재현 확인용")
    s.add_argument("--out-dir", required=True)
    common.add_common_args(s)
    args = parser.parse_args(argv)
    out = Path(args.out_dir)
    if out.exists():
        raise GuardError(INPUT_REJECTED, f"출력 폴더가 이미 있다: {out}")
    if args.cmd == "detect":
        doc = common.run(args, "S5-detect", [out / DETECT_NAME], [args.stage, args.grid],
                         lambda r: detect(args, r), jira=JIRA)
        print({"query_set": args.query_set, "failed": doc["failed"]})
    else:
        doc = common.run(args, "S5-score", [out / REPORT_NAME], [args.stage, args.labels, args.grid],
                         lambda r: score(args, r), jira=JIRA)
        print(json.dumps({"reproduction": doc["reproduction"], "decision": doc["decision"]}, ensure_ascii=False))
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))
