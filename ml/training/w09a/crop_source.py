"""S3 크롭 원천: 입력 조각 만들기(`stage`), 동시 탐지(`detect`), 정답 상자 대응(`match`)(S15P31E101-434 플랜 2.3).

    # 1) 조각 폴더. val 전체와 train 표본(묶음 ID SHA1 순, 묶음 단위)을 조각마다 링크 폴더로 만든다.
    #    `--chunks-per-split 64`면 val·train을 각 64조각(train 약 2,188장)으로 고르게 나눠, detect의 묶음마다 val 8·train 8조각이 간다
    python -m training.w09a.crop_source stage --dataset <변환기 출력> --labels-sha <labels.csv SHA> \\
        --image-root <union 폴더> --train-sample 140000 --chunks-per-split 64 --out-dir <새 폴더> --ledger L --run-id R

    # 2) GPU0에서 조각을 K=8 묶음으로 나눠 동시에 탐지한다(guard.gpu_launch 한 번 안에서, Q-434-12 A)
    python -m training.w09a.crop_source detect --stage <stage.json> --stage-sha S --snapshot <snapshot> \\
        --overlay <overlay> --processes 8 --out-dir <새 폴더> --ledger L --run-id R

    # 3) 대응. detect 결과와 SHA를 주거나(`--detect detect.json S`, 보충 결과가 있으면 한 번 더) 조각마다 `--chunk 이름 탐지출력 실행기록`
    python -m training.w09a.crop_source match --stage <stage.json> --stage-sha S --chunk val-000 D R ... \\
        --out-dir <새 폴더> --ledger L --run-id R

`detect`는 조각을 (val 먼저, 이름순)으로 K묶음에 돌아가며 나눈다(조각 i → 묶음 i mod K). 묶음별 장수 차이가 조각 하나보다
크면 띄우지 않는다. 커밋된 lock의 `batch_size_fixed`가 true가 아니어도 띄우지 않는다. 묶음마다 `owlv2_detect run`을 조각 순서대로
하나씩 돌리고, K묶음은 동시에 돈다. 프로세스마다 `OMP_NUM_THREADS`는 CPU 수÷K다. 끝나면 성공한 조각의 실행 기록을 `match`와
같은 대조로 확인하고 SHA를 남긴다. 자식이 하나라도 실패하면 종료 코드 11로 끝나고, `detect --only <조각>`으로 그 조각만
새 폴더에 다시 돌린 뒤 `match`에 두 결과를 함께 준다. `guard.gpu_launch` 아래에서만 실행한다.
`owlv2_detect run`은 한 폴더만 읽고 파일 이름을 키로 쓴다. 그래서 조각 폴더의 링크 이름은 `<source>__<stem><확장자>`다.
정답 food 상자가 없는 사진은 IoU를 잴 수 없으므로 고르지 않는다. 대응은 IoU 0.5 이상인 탐지 상자 중 IoU가 큰 것,
같으면 점수가 큰 것, 같으면 출력 순서가 앞선 것이다. 대응되지 않은 탐지 상자는 버린다(정답 코드가 없다).
train 표본의 대응률이 규칙 `stops.S3.min_match_permille` 미만이면 원인 분석 통계만 쓰고 종료 코드 1로 멈춘다.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import os
import shutil
import subprocess
import sys
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from guard import rules as rules_mod
from guard.exit_codes import GPU_ENV_REJECTED, INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from guard.paths import reject_sealed
from guard.rules import sha256_bytes

from . import common

IOU_MIN = 0.5
LOCK = common.ML / "detection" / "env-lock.json"
SIZE_BINS = ((0.1, "lt0.1"), (0.4, "0.1-0.4"), (float("inf"), "ge0.4"))
STAGE_NAME, MATCH_NAME, CROPS_NAME = "stage.json", "match_report.json", "crop_source.jsonl"
DETECT_NAME = "detect.json"
DETECTOR_MODULE = "detection.owlv2_detect"
DETECT_CPUS = common.CPU_BUDGET  # 드라이버가 나눠 줄 CPU 스레드 합계. 서버 192코어 전부가 아니라 우리 몫 48이다(Q-CPU-1 A)


# ----------------------------------------------------------------------------- stage


def food_box(lab: dict) -> list[int] | None:
    vals = [lab.get(f"food_{k}", "") for k in ("xmin", "ymin", "xmax", "ymax")]
    return [int(v) for v in vals] if all(v != "" for v in vals) else None


def link_name(source: str, stem: str, work_path: str) -> str:
    if "__" in source or any(c in stem for c in "/\\"):
        raise GuardError(INPUT_REJECTED, f"링크 이름을 만들 수 없는 행: {source} {stem}")
    return f"{source}__{stem}{Path(work_path).suffix.lower()}"


def select(rows: list[dict], train_sample: int) -> tuple[list[dict], list[dict], dict]:
    """(val 행, train 표본 행, 상자 보유 통계). 표본은 묶음 ID SHA1 순으로 묶음을 통째로 담고, 넘치면 그 묶음에서 멈춘다."""
    coverage: dict = defaultdict(lambda: defaultdict(lambda: {"rows": 0, "with_food_box": 0}))
    val, bundles = [], defaultdict(list)
    for r in rows:
        if r["split"] not in ("train", "val"):
            raise GuardError(INPUT_REJECTED, f"변환기 출력에 train·val이 아닌 행이 있다: {r['split']}")
        c = coverage[r["split"]][r["source"]]
        c["rows"] += 1
        if r["gt_box"] is None:
            continue
        c["with_food_box"] += 1
        if r["split"] == "val":
            val.append(r)
        else:
            bundles[r["bundle_id"]].append(r)
    train: list[dict] = []
    for bid in sorted(bundles, key=lambda b: (hashlib.sha1(b.encode()).hexdigest(), b)):
        if len(train) + len(bundles[bid]) > train_sample:
            break
        train += sorted(bundles[bid], key=lambda r: (r["source"], r["stem"]))
    val.sort(key=lambda r: (r["source"], r["stem"]))
    return val, train, {s: dict(sorted(v.items())) for s, v in sorted(coverage.items())}


def read_rows(dataset: Path) -> list[dict]:
    with open(dataset / "labels.csv", encoding="utf-8", newline="") as f:
        return [{"source": lab["source"], "stem": lab["stem"], "split": lab["split"], "code": lab["code"],
                 "bundle_id": lab["bundle_id"], "work_path": lab["work_path"], "gt_box": food_box(lab)}
                for lab in csv.DictReader(f)]


def split_rows(rows: list[dict], chunk_size: int | None, chunks_per_split: int | None) -> list[list[dict]]:
    """행을 앞에서부터 조각으로 자른다. `chunks_per_split`이면 장수 차이가 1 이하인 그 수의 조각, 아니면 `chunk_size`씩이다.

    `detect`가 조각을 K묶음에 돌아가며 나누므로, 분할마다 K조각이면 묶음마다 장수가 고르다(Q-434-12 A).
    """
    if chunks_per_split:
        n = min(chunks_per_split, len(rows))
        bounds = [len(rows) * i // n for i in range(n + 1)] if n else [0]
        return [rows[a:b] for a, b in zip(bounds, bounds[1:])]
    return [rows[k:k + chunk_size] for k in range(0, len(rows), chunk_size)]


def place(target: Path, link: Path, mode: str) -> None:
    reject_sealed(target)
    if mode == "symlink":
        os.symlink(target, link)
    else:  # 테스트·Windows용
        shutil.copyfile(target, link)


def stage(args: argparse.Namespace, rules: dict):
    dataset, image_root, out_dir = Path(args.dataset), Path(args.image_root), Path(args.out_dir)
    labels_sha = common.pin(dataset / "labels.csv", args.labels_sha, "변환기 labels.csv")
    val, train, coverage = select(read_rows(dataset), args.train_sample)
    chunks = []
    for split, rows in (("val", val), ("train", train)):
        for k, part in enumerate(split_rows(rows, args.chunk_size, args.chunks_per_split)):
            name = f"{split}-{k:03d}"
            folder = out_dir / "chunks" / name
            folder.mkdir(parents=True)
            items = {}
            for r in part:
                ln = link_name(r["source"], r["stem"], r["work_path"])
                if ln in items:
                    raise GuardError(INPUT_REJECTED, f"조각 안에서 링크 이름이 겹친다: {ln}")
                place(image_root / r["work_path"], folder / ln, args.link_mode)
                items[ln] = {k2: r[k2] for k2 in ("source", "stem", "split", "code", "work_path", "gt_box")}
                # 탐지기 실행 기록의 `inputs`(파일 이름 → SHA)와 대조할 대상 사진 SHA(434 리뷰 F3)
                items[ln]["sha256"] = common.pin(image_root / r["work_path"], None, "대상 사진")
            chunks.append({"name": name, "split": split, "dir": f"chunks/{name}", "items": items})
    doc = {"inputs": {"labels_csv": labels_sha, "image_root": image_root.as_posix()}, "train_sample": args.train_sample,
           "chunk_size": args.chunk_size, "chunks_per_split": args.chunks_per_split, "counts": {"val": len(val), "train": len(train)}, "box_coverage": coverage,
           "chunks": chunks}
    return doc, []


# ----------------------------------------------------------------------------- match


def iou(a, b) -> float:
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    union = (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter
    return inter / union if union > 0 else 0.0


def best_match(gt, dets: list[dict]) -> tuple[dict, float] | None:
    """IoU ≥ 0.5 중 IoU가 큰 것, 같으면 점수가 큰 것, 같으면 출력 순서가 앞선 것."""
    best = None
    for order, det in enumerate(dets):
        v = iou(gt, det["box"])
        if v < IOU_MIN:
            continue
        key = (v, det["score"], -order)
        if best is None or key > best[0]:
            best = (key, det, v)
    return (best[1], best[2]) if best else None


def size_bin(gt, size) -> str:
    frac = (gt[2] - gt[0]) * (gt[3] - gt[1]) / max(1, size[0] * size[1])
    return next(label for upper, label in SIZE_BINS if frac < upper)


def check_detector(name: str, det_path: Path, rec_path: Path, items: dict, lock_sha: str, lock_detector: dict) -> dict:
    """실행 기록이 커밋된 lock, 결정성 확인, 탐지 출력, 조각 입력과 이어지는지 본다. 하나라도 다르면 코드 4.

    lock 기본 매개변수를 실행 인자로 바꾼 실행(`overrides`)과, stage가 기록한 사진과 다른 bytes를 읽은 실행도 거부한다.
    """
    common.pin(det_path, None, f"{name} 탐지 출력")
    common.pin(rec_path, None, f"{name} 실행 기록")
    det_bytes = det_path.read_bytes()
    rec = json.loads(rec_path.read_text(encoding="utf-8"))
    problems = []
    if rec.get("env_lock_sha256") != lock_sha:
        problems.append(f"env_lock_sha256 {rec.get('env_lock_sha256')} ≠ 커밋된 lock {lock_sha}")
    if rec.get("determinism_validated") is not True:
        problems.append("determinism_validated가 true가 아니다")
    if rec.get("output_sha256") != sha256_bytes(det_bytes):
        problems.append("탐지 출력 SHA가 실행 기록과 다르다")
    if rec.get("overrides") != {}:
        problems.append(f"lock 매개변수를 바꾼 실행이다: {rec.get('overrides')}")
    if rec.get("params") != lock_detector:
        problems.append("실행 매개변수가 커밋된 lock의 detector와 다르다")
    rec_inputs = rec.get("inputs") or {}
    wrong = sorted(n for n, item in items.items() if n in rec_inputs and rec_inputs[n] != item.get("sha256"))
    if wrong:
        problems.append(f"탐지 입력 사진 SHA가 stage 기록과 다르다: {wrong[:3]}")
    dets = json.loads(det_bytes.decode("utf-8"))
    if set(rec.get("inputs") or {}) != set(items) or set(dets) != set(items):
        problems.append("탐지 입력이 조각 목록과 다르다")
    if problems:
        raise GuardError(INPUT_PIN_MISMATCH, f"{name}: " + "; ".join(problems))
    return dets


def run_order(name: str) -> tuple[int, str]:
    """묶음 안의 실행 순서. val 조각을 먼저 돌려, 중간에 끊겨도 팔 선택용 val 출력이 먼저 남게 한다(434 보충 리뷰 G4)."""
    return (0 if name.startswith("val-") else 1, name)


def assign(names: list[str], k: int) -> list[list[str]]:
    """조각을 (val 먼저, 이름순)으로 정렬해 K묶음에 돌아가며 나눈다(조각 i → 묶음 i mod K). 입력 순서와 무관하다."""
    if k <= 0:
        raise GuardError(INPUT_REJECTED, f"프로세스 수는 1 이상이다: {k}")
    ordered = sorted(names, key=run_order)
    return [ordered[i::k] for i in range(k) if ordered[i::k]]


def check_balance(groups: list[list[str]], chunks: dict) -> list[int]:
    """묶음별 장수. 최대·최소 차이가 가장 큰 조각 하나보다 크면 기동 전에 거부한다(G2). 끝나는 시각이 한 묶음에 몰리지 않게 한다."""
    sizes = [sum(len(chunks[n]["items"]) for n in g) for g in groups]
    biggest = max(len(chunks[n]["items"]) for g in groups for n in g)
    if max(sizes) - min(sizes) > biggest:
        raise GuardError(INPUT_REJECTED, f"묶음별 장수 차이 {max(sizes) - min(sizes)}가 조각 하나({biggest}장)보다 크다: {sizes}. "
                                         "stage --chunks-per-split을 K의 배수로 둔다")
    return sizes


def lock_reference(lock: str | Path = LOCK) -> tuple[str, str, dict]:
    """커밋된 lock의 SHA·커밋과, 작업 파일이 그와 같을 때만 읽은 lock 문서."""
    lock_sha, lock_commit = rules_mod.committed_sha(lock)
    common.pin(lock, lock_sha, "OWLv2 lock")
    return lock_sha, lock_commit, json.loads(Path(lock).read_text(encoding="utf-8"))


def detect(args: argparse.Namespace, rules: dict):
    """조각을 K묶음으로 동시에 탐지하고, 끝난 뒤 성공한 조각의 실행 기록을 모두 대조한다.

    자식은 저장소의 커밋된 lock(`LOCK`)만 쓴다. 그래서 다른 lock 경로는 받지 않는다(G8). `guard.gpu_launch` 아래에서만
    실행한다. 그 밖에서 드라이버만 죽이면 자식이 남는다.
    """
    if os.environ.get("CUDA_VISIBLE_DEVICES") != "0":
        raise GuardError(GPU_ENV_REJECTED, "CUDA_VISIBLE_DEVICES가 정확히 0이어야 한다")
    stage_path, out_dir = Path(args.stage), Path(args.out_dir)
    common.pin(stage_path, args.stage_sha, "stage.json")
    stage_doc = json.loads(stage_path.read_text(encoding="utf-8"))
    chunks = {c["name"]: c for c in stage_doc["chunks"]}
    lock_sha, lock_commit, lock = lock_reference()
    if lock["inference"].get("batch_size_fixed") is not True:  # 미고정이면 자식 기록의 결정성 확인이 false가 된다(G1)
        raise GuardError(INPUT_PIN_MISMATCH, "커밋된 OWLv2 lock의 batch_size_fixed가 true가 아니다. 탐지를 띄우지 않는다")
    names = list(chunks)
    if args.only:  # 실패한 조각만 다시 돈다(G3). 결과는 match --detect로 원 결과와 함께 넘긴다
        unknown = sorted(set(args.only) - set(chunks))
        if unknown or len(set(args.only)) != len(args.only):
            raise GuardError(INPUT_REJECTED, f"--only 조각이 stage에 없거나 겹친다: {unknown or args.only}")
        names = args.only
    groups = assign(names, args.processes)
    sizes = check_balance(groups, chunks)
    if not 1 <= args.processes <= args.cpus <= common.CPU_BUDGET:  # 공유 서버의 우리 몫을 넘지 않는다(C3)
        raise GuardError(INPUT_REJECTED, f"--processes {args.processes} ≤ --cpus {args.cpus} ≤ CPU 예산 {common.CPU_BUDGET}이어야 한다")
    threads = args.cpus // args.processes
    env = {**os.environ, **common.thread_env(threads)}
    out_dir.mkdir(parents=True)

    def command(name: str) -> list[str]:
        # 질의·임계값·배치는 주지 않는다. lock 기본값만 쓰고, 덮어쓴 실행은 아래 대조에서 거부된다
        return [args.python, "-m", args.detector_module, "run", "--snapshot", args.snapshot, "--overlay", args.overlay,
                "--inputs", str(stage_path.parent / chunks[name]["dir"]), "--out", str(out_dir / f"{name}.det.json"),
                "--record", str(out_dir / f"{name}.rec.json")]

    def run_group(group: list[str]) -> dict[str, int]:
        status = {}
        for name in group:
            with open(out_dir / f"{name}.log", "xb") as log:
                status[name] = subprocess.run(command(name), cwd=common.ML, env=env, stdout=log,
                                              stderr=subprocess.STDOUT).returncode
        return status

    with ThreadPoolExecutor(len(groups)) as ex:
        results = list(ex.map(run_group, groups))
    exits = {n: code for r in results for n, code in r.items()}
    failed = sorted(n for n, code in exits.items() if code != 0)
    chunk_files = {}
    for name in sorted(set(names) - set(failed)):  # 자식이 실패해도 성공한 조각은 대조하고 SHA를 남긴다(G3)
        det, rec = out_dir / f"{name}.det.json", out_dir / f"{name}.rec.json"
        check_detector(name, det, rec, chunks[name]["items"], lock_sha, lock["detector"])
        chunk_files[name] = {"detections": common.pin(det, None, "탐지 출력"), "record": common.pin(rec, None, "실행 기록")}
    doc = {"inputs": {"stage": args.stage_sha, "env_lock": lock_sha, "env_lock_commit": lock_commit},
           "processes": args.processes, "omp_num_threads": threads, "detector_module": args.detector_module,
           "only": args.only, "groups": groups, "group_images": sizes, "exit_codes": dict(sorted(exits.items())),
           "failed": failed, "chunks": chunk_files}
    if failed:
        raise common.Stop(f"탐지 자식 {len(failed)}개가 실패했다: {failed[:5]}. detect --only로 그 조각만 다시 돈다", doc,
                          common.CHILD_FAILED)
    return doc, []


def detect_outputs(entries: list[list[str]], stage_sha: str) -> dict[str, tuple[Path, Path]]:
    """detect 결과 여러 개(원 결과와 --only 보충 결과)의 조각 출력을 합친다. 각 결과와 조각 파일은 SHA로 잇는다."""
    given: dict[str, tuple[Path, Path]] = {}
    for path, expected in entries:
        common.pin(path, expected, "detect 결과")
        doc = json.loads(Path(path).read_text(encoding="utf-8"))
        if doc["inputs"]["stage"] != stage_sha:
            raise GuardError(INPUT_PIN_MISMATCH, f"detect 결과의 stage SHA가 다르다: {path}")
        base = Path(path).parent
        for name, shas in doc["chunks"].items():
            if name in given:
                raise GuardError(INPUT_REJECTED, f"조각 {name}이 detect 결과 두 곳에 있다")
            det, rec = base / f"{name}.det.json", base / f"{name}.rec.json"
            common.pin(det, shas["detections"], f"{name} 탐지 출력")
            common.pin(rec, shas["record"], f"{name} 실행 기록")
            given[name] = (det, rec)
    return given


def match(args: argparse.Namespace, rules: dict):
    stage_doc = json.loads(Path(args.stage).read_text(encoding="utf-8"))
    common.pin(args.stage, args.stage_sha, "stage.json")
    lock_sha, lock_commit, lock = lock_reference(args.lock)
    lock_detector = lock["detector"]
    if args.detect:  # detect 결과(원 결과와 --only 보충 결과)가 가리키는 조각 출력을 쓴다
        given = detect_outputs(args.detect, args.stage_sha)
    else:
        given = {c[0]: (Path(c[1]), Path(c[2])) for c in args.chunk}
    expected = [c["name"] for c in stage_doc["chunks"]]
    if sorted(given) != sorted(expected):
        raise GuardError(INPUT_REJECTED, f"조각 목록이 stage와 다르다: 빠짐 {sorted(set(expected) - set(given))}, "
                                         f"모름 {sorted(set(given) - set(expected))}")
    stats = {s: {"total": 0, "matched": 0, "by_source": defaultdict(lambda: [0, 0]), "by_size": defaultdict(lambda: [0, 0]),
                 "by_class": defaultdict(lambda: [0, 0]), "unmatched_reason": Counter()} for s in ("val", "train")}
    crops, records = [], {}
    for chunk in stage_doc["chunks"]:
        det_path, rec_path = given[chunk["name"]]
        dets = check_detector(chunk["name"], det_path, rec_path, chunk["items"], lock_sha, lock_detector)
        records[chunk["name"]] = {"detections": common.pin(det_path, None, "탐지 출력"),
                                  "record": common.pin(rec_path, None, "실행 기록")}
        for ln, item in sorted(chunk["items"].items()):
            st, gt, found = stats[item["split"]], item["gt_box"], dets[ln]
            hit = best_match(gt, found["dets"])
            st["total"] += 1
            for key, bucket in ((item["source"], "by_source"), (size_bin(gt, found["size"]), "by_size"),
                                (item["code"], "by_class")):
                st[bucket][key][0] += 1
                st[bucket][key][1] += hit is not None
            if hit is None:
                st["unmatched_reason"]["no_dets" if not found["dets"] else "iou_below"] += 1
                continue
            st["matched"] += 1
            det, v = hit
            crops.append({"source": item["source"], "stem": item["stem"], "split": item["split"], "code": item["code"],
                          "work_path": item["work_path"], "det_box": [int(x) for x in det["box"]], "iou": round(v, 6),
                          "score": det["score"]})
    report = {s: {"total": st["total"], "matched": st["matched"],
                  "by_source": {k: {"total": a, "matched": b} for k, (a, b) in sorted(st["by_source"].items())},
                  "by_size": {k: {"total": a, "matched": b} for k, (a, b) in sorted(st["by_size"].items())},
                  "by_class": {k: {"total": a, "matched": b} for k, (a, b) in sorted(st["by_class"].items())},
                  "unmatched_reason": dict(sorted(st["unmatched_reason"].items()))} for s, st in stats.items()}
    permille = int(rules_mod.require(rules, "stops", "S3", "min_match_permille"))
    train = report["train"]
    doc = {"inputs": {"stage": args.stage_sha, "env_lock": lock_sha, "env_lock_commit": lock_commit, "chunks": records},
           "iou_min": IOU_MIN, "min_match_permille": permille, "report": report}
    if train["total"] == 0 or 1000 * train["matched"] < permille * train["total"]:
        raise common.Stop(f"train 대응률 {train['matched']}/{train['total']}이 {permille}‰ 미만이다", doc)
    crops.sort(key=lambda c: (c["split"], c["source"], c["stem"]))
    data = "".join(json.dumps(c, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n" for c in crops)
    return doc, [(Path(args.out_dir) / CROPS_NAME, data.encode("utf-8"))]


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = parser.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("stage")
    s.add_argument("--dataset", required=True, help="split_v2_labels 출력 폴더")
    s.add_argument("--labels-sha", required=True, help="그 폴더 labels.csv의 기대 SHA256(변환기 결과의 outputs)")
    s.add_argument("--image-root", required=True)
    s.add_argument("--train-sample", type=int, default=140_000, help="Q-434-13 A")
    size = s.add_mutually_exclusive_group(required=True)
    size.add_argument("--chunk-size", type=int)
    size.add_argument("--chunks-per-split", type=int, help="분할(val·train)마다 이 수의 조각. detect의 K와 같게 둔다")
    s.add_argument("--out-dir", required=True)
    s.add_argument("--link-mode", choices=("symlink", "copy"), default="symlink")
    common.add_common_args(s)
    d = sub.add_parser("detect")
    d.add_argument("--stage", required=True)
    d.add_argument("--stage-sha", required=True)
    d.add_argument("--snapshot", required=True)
    d.add_argument("--overlay", required=True)
    d.add_argument("--processes", type=int, default=8, help="GPU0 동시 프로세스 수 K(Q-434-12 A)")
    d.add_argument("--cpus", type=int, default=DETECT_CPUS, help="자식 전체에 나눠 줄 CPU 스레드 합계")
    d.add_argument("--python", default=sys.executable)
    d.add_argument("--detector-module", default=DETECTOR_MODULE, help="테스트용. 실제 실행은 기본값만 쓴다")
    d.add_argument("--only", nargs="+", help="이 조각만 다시 돈다(실패 조각 보충)")
    d.add_argument("--out-dir", required=True)
    common.add_common_args(d)
    m = sub.add_parser("match")
    m.add_argument("--stage", required=True)
    m.add_argument("--stage-sha", required=True)
    src = m.add_mutually_exclusive_group(required=True)
    src.add_argument("--chunk", nargs=3, action="append", metavar=("NAME", "DETECTIONS", "RECORD"))
    src.add_argument("--detect", nargs=2, action="append", metavar=("DETECT_JSON", "SHA256"),
                     help="detect 결과와 그 SHA. 원 결과와 --only 보충 결과를 함께 준다")
    m.add_argument("--lock", default=str(LOCK))
    m.add_argument("--out-dir", required=True)
    common.add_common_args(m)
    args = parser.parse_args(argv)
    if args.cmd == "stage":
        if args.train_sample < 0 or any(v is not None and v <= 0 for v in (args.chunk_size, args.chunks_per_split)):
            raise GuardError(INPUT_REJECTED, "train-sample은 0 이상, chunk-size·chunks-per-split은 1 이상이다")
        out = Path(args.out_dir)
        if out.exists():
            raise GuardError(INPUT_REJECTED, f"출력 폴더가 이미 있다: {out}")
        doc = common.run(args, "S3-stage", [out / STAGE_NAME], [args.dataset, args.image_root], lambda r: stage(args, r))
        print({"counts": doc["counts"], "chunks": len(doc["chunks"])})
    elif args.cmd == "detect":
        out = Path(args.out_dir)
        if out.exists():
            raise GuardError(INPUT_REJECTED, f"출력 폴더가 이미 있다: {out}")
        doc = common.run(args, "S3-detect", [out / DETECT_NAME], [args.stage, args.snapshot, args.overlay, LOCK],
                         lambda r: detect(args, r))
        print({"groups": len(doc["groups"]), "chunks": len(doc["chunks"])})
    else:
        paths = [args.stage, args.lock, *[d[0] for d in (args.detect or [])], *[p for c in (args.chunk or []) for p in c[1:]]]
        out = Path(args.out_dir)
        doc = common.run(args, "S3-match", [out / MATCH_NAME, out / CROPS_NAME], paths, lambda r: match(args, r))
        print({s: (v["matched"], v["total"]) for s, v in doc["report"].items()})
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))
