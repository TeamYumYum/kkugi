"""AI Hub 통합 데이터셋의 지문을 봉인 식으로 다시 계산하고 예전 값과 비교한다(S15P31E101-432 플랜 2.1).

예전 `union_fingerprints.jsonl`은 작업본(work1024)으로 계산했고 정방향 픽셀 SHA가 없다. D6 추출본과 개발 차단 목록은
원본을 봉인 식으로 계산했다. 그래서 같은 기준으로 비교하려고 원본(`raw_path`)을 `guard.fingerprint`로 다시 계산한다.

    compute  labels.csv·split.json의 SHA를 대조하고, 조각별로 계산해 원장에 적은 뒤 하나로 합친다.
             조각 파일과 원장 행이 같으면 재개 때 건너뛴다. 원장에 없는 조각 파일이나 입력·조각 경계가 다른
             원장 행이 있으면 거부한다(코드 8). 원본이 없거나 읽을 권한이 없으면 멈춘다(코드 2).
             그 밖의 오류 행이 0.1%를 넘으면 합치지 않는다.
    diff     예전·새 지문의 차이 보고(행 대응, dHash 변화, 동일 사진 그룹, AI Hub 안 근접, D6·개발 대조)를 쓴다.

출력 행은 `source, stem, set_id, split, code, sha256, upright_rgb_sha256, dhash, error`이고 `(source, stem)` 순이다.
`ml/`의 `guard`를 쓰므로 `ml/`을 import 경로에 올린다. 사진은 이 스크립트가 원본만 연다. D6 쪽은 추출본만 읽는다.
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import shlex
import subprocess
import sys
import time
from collections import Counter, defaultdict
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))  # ml/ — guard 패키지

from guard import blocklist
from guard import rules as rules_mod
from guard.exit_codes import (
    INPUT_PIN_MISMATCH,
    INPUT_REJECTED,
    RESUME_REJECTED,
    GuardError,
    run_cli,
)
from guard.fingerprint import fingerprint_image, hamming, pillow_version
from guard.ledger import Ledger, now
from guard.paths import reject_sealed
from guard.rules import sha256_bytes, sha256_file

JIRA = "S15P31E101-432"
FIELDS = ("source", "stem", "set_id", "split", "code", "sha256", "upright_rgb_sha256", "dhash", "error")
DEFAULT_SHARDS = 64
MAX_ERROR_RATIO = 0.001  # 손상 파일 등 오류 행의 상한. 넘으면 경로 문제로 보고 합치지 않는다
FATAL_ERRORS = (FileNotFoundError, PermissionError, NotADirectoryError, IsADirectoryError)
# 예전·새 dHash 해밍 거리 분포의 구간(플랜 2.1 차이 보고 2번)
DIST_BUCKETS = ((0, 0, "0"), (1, 2, "1-2"), (3, 4, "3-4"), (5, 8, "5-8"), (9, 64, "9+"))


def encode_row(row: dict) -> bytes:
    return json.dumps(row, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8") + b"\n"


def to_posix(path: str) -> str:
    return path.replace("\\", "/")


def code_info(script) -> dict:
    """원장·동결 기록에 남길 스크립트 SHA와 실행 커밋."""
    script = Path(script).resolve()
    try:
        commit = subprocess.run(["git", "-C", str(script.parent), "rev-parse", "HEAD"], check=True,
                                capture_output=True, text=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        commit = None
    return {"script": f"ml/datasets/{script.name}", "sha256": sha256_file(script), "commit": commit}


# ----------------------------------------------------------------------------- compute


def load_label_rows(dataset: Path, labels_sha: str, split_sha: str) -> list[dict]:
    """labels.csv·split.json의 SHA를 대조하고, labels의 분할이 split.json과 같은지 본 뒤 `(source, stem)` 순 행을 돌려준다."""
    labels, split = dataset / "labels.csv", dataset / "split.json"
    reject_sealed(labels, split)
    for path, expected in ((labels, labels_sha), (split, split_sha)):
        actual = sha256_file(path)
        if actual != expected:
            raise GuardError(INPUT_PIN_MISMATCH, f"{path.name} SHA {actual}가 기대값 {expected}와 다르다")
    split_map = json.loads(split.read_text(encoding="utf-8"))
    with labels.open(encoding="utf-8", newline="") as f:
        rows = list(csv.DictReader(f))
    for r in rows:
        if split_map.get(r["set_id"]) != r["split"]:
            raise GuardError(INPUT_REJECTED, f"labels.csv의 분할이 split.json과 다르다: {r['stem']}")
    rows.sort(key=lambda r: (r["source"], r["stem"]))
    keys = [(r["source"], r["stem"]) for r in rows]
    if len(set(keys)) != len(keys):
        raise GuardError(INPUT_REJECTED, "labels.csv에 같은 (source, stem)이 두 번 있다")
    return rows


def fingerprint_row(job: tuple[str, dict]) -> dict:
    """원본 한 장의 지문. 실패하면 지문을 비우고 `error`에 이유를 남긴다.

    파일 없음·권한 오류·봉인 경로는 사진이 아니라 실행 문제라 `fatal`에 남기고, 부모가 코드 2로 멈춘다.
    GuardError는 작업 프로세스에서 부모로 피클되지 않으므로 여기서 올리지 않는다.
    """
    dataset, r = job
    out = {"source": r["source"], "stem": r["stem"], "set_id": r["set_id"], "split": r["split"], "code": r["code"],
           "sha256": None, "upright_rgb_sha256": None, "dhash": None, "error": None}
    try:
        out.update(fingerprint_image(Path(dataset) / r["raw_path"]))
    except (GuardError, *FATAL_ERRORS) as e:
        out["fatal"] = f"{type(e).__name__}: {e}"[:300]
    except Exception as e:  # noqa: BLE001  손상 파일, EXIF NaN 등. 묶음 제외는 분할 생성기가 한다(Q-432-9).
        out["error"] = f"{type(e).__name__}: {e}"[:300]
    return out


def shard_bounds(n: int, shards: int) -> list[tuple[int, int]]:
    step = -(-n // shards) if n else 0
    return [(i * step, min(n, (i + 1) * step)) for i in range(shards) if i * step < n] or [(0, 0)]


def shard_note(k: int, n: int, lo: int, hi: int) -> str:
    return f"shard {k}/{n} rows {lo}-{hi} "


def compute(dataset, labels_sha: str, split_sha: str, out_dir, rules: dict, rules_sha: str, ledger: Ledger,
            run_id: str, shards: int = DEFAULT_SHARDS, workers: int = 1, only_shard: int | None = None,
            command: str | None = None, max_error_ratio: float = MAX_ERROR_RATIO) -> dict:
    """조각별로 계산해 `out_dir/shards/`에 쓰고, 모든 조각이 원장에 있으면 `union_fingerprints_seal_v1.jsonl`로 합친다."""
    dataset, out_dir = Path(dataset), Path(out_dir)
    command = command or shlex.join(sys.argv)
    commit = code_info(__file__)["commit"]
    reject_sealed(dataset, out_dir, ledger.path)
    pin = rules_mod.require(rules, "fingerprint", "pillow_pin")
    if pillow_version() != pin:
        raise GuardError(INPUT_REJECTED, f"Pillow {pillow_version()}가 규칙 핀 {pin}과 다르다(Q-432-3)")
    rows = load_label_rows(dataset, labels_sha, split_sha)
    bounds = shard_bounds(len(rows), shards)
    inputs = {"labels_csv": labels_sha, "split_json": split_sha, "pillow": pillow_version(), "rows": len(rows),
              "shards": len(bounds), "fingerprint_py": sha256_file(Path(__file__).resolve().parents[1] / "guard" / "fingerprint.py")}
    final = out_dir / "union_fingerprints_seal_v1.jsonl"
    if final.exists():
        raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {final}")
    shard_dir = out_dir / "shards"
    notes = {to_posix(str(shard_dir / f"shard-{k:04d}.jsonl")): shard_note(k, len(bounds), lo, hi)
             for k, (lo, hi) in enumerate(bounds)}
    done = {}
    for r in ledger.find(run_id=run_id, stage="fp_recompute", exit_code=0):
        # 같은 실행 ID의 조각은 입력(labels·split SHA, 행 수, 조각 수, Pillow)과 행 범위가 지금과 같아야 이어 쓴다.
        note = notes.get(r.get("output_path"))
        if r.get("inputs") != inputs or note is None or not str(r.get("note", "")).startswith(note):
            raise GuardError(RESUME_REJECTED, f"원장의 {r.get('output_path')} 행이 지금 입력·조각 경계와 다르다. "
                                              "새 실행 ID와 새 출력 폴더로 다시 계산한다")
        done[r["output_path"]] = r["output_sha"]
    for k, (lo, hi) in enumerate(bounds):
        if only_shard is not None and k != only_shard:
            continue
        path = shard_dir / f"shard-{k:04d}.jsonl"
        if path.exists():
            if done.get(to_posix(str(path))) != sha256_file(path):
                raise GuardError(RESUME_REJECTED, f"원장에 없는 조각 파일이거나 SHA가 다르다: {path}. 지우지 말고 원인을 본다")
            continue
        started, started_at = time.time(), now()
        jobs = [(str(dataset), r) for r in rows[lo:hi]]
        if workers > 1:
            with ProcessPoolExecutor(workers) as pool:
                result = list(pool.map(fingerprint_row, jobs, chunksize=64))
        else:
            result = [fingerprint_row(j) for j in jobs]
        fatal = [r for r in result if r.get("fatal")]
        if fatal:
            raise GuardError(INPUT_REJECTED, f"원본을 열 수 없다({len(fatal)}장, 첫 행 {fatal[0]['stem']}: "
                                             f"{fatal[0]['fatal']}). --dataset과 raw_path를 확인한다")
        data = b"".join(encode_row(r) for r in result)
        blocklist.write_outputs([(path, data)], ledger, {
            "run_id": run_id, "jira": JIRA, "stage": "fp_recompute", "rules_sha": rules_sha, "inputs": inputs,
            "output_path": to_posix(str(path)), "output_sha": sha256_bytes(data), "exit_code": 0,
            "code_commit": commit, "command": command, "started_at": started_at, "ended_at": now(),
            "note": shard_note(k, len(bounds), lo, hi) + f"errors {sum(1 for r in result if r['error'])} "
                    f"seconds {round(time.time() - started)}"})
        done[to_posix(str(path))] = sha256_bytes(data)
    paths = [shard_dir / f"shard-{k:04d}.jsonl" for k in range(len(bounds))]
    if not all(done.get(to_posix(str(p))) for p in paths):
        return {"status": "partial", "shards_done": sum(1 for p in paths if done.get(to_posix(str(p))))}
    started_at = now()
    data = b"".join(p.read_bytes() for p in paths)
    for p in paths:
        if sha256_file(p) != done[to_posix(str(p))]:
            raise GuardError(RESUME_REJECTED, f"조각 파일이 원장 기록 뒤에 바뀌었다: {p}")
    merged = [json.loads(line) for line in data.splitlines()]
    if [(r["source"], r["stem"]) for r in merged] != [(r["source"], r["stem"]) for r in rows]:
        raise GuardError(RESUME_REJECTED, f"조각을 합친 행 {len(merged)}개가 labels.csv 행 {len(rows)}개와 수나 순서가 다르다")
    errors = sum(1 for r in merged if r["error"])
    if errors > len(rows) * max_error_ratio:
        raise GuardError(INPUT_REJECTED, f"오류 행 {errors}개가 상한 {max_error_ratio:.1%}를 넘는다. 원인을 보고 다시 계산한다")
    meta = {"version": "union-fingerprints-seal-v1", "algorithm": rules["fingerprint"]["algorithm"], "inputs": inputs,
            "rows": len(rows), "errors": errors, "sha256": sha256_bytes(data)}
    meta_bytes = (json.dumps(meta, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")
    blocklist.write_outputs([(final, data), (final.with_suffix(".meta.json"), meta_bytes)], ledger, {
        "run_id": run_id, "jira": JIRA, "stage": "fp_recompute", "rules_sha": rules_sha, "inputs": inputs,
        "output_path": to_posix(str(final)), "output_sha": sha256_bytes(data), "exit_code": 0,
        "code_commit": commit, "command": command, "started_at": started_at, "ended_at": now(),
        "note": f"merged rows {len(rows)} errors {errors}"})
    return {"status": "done", **meta}


# ----------------------------------------------------------------------------- diff


def read_jsonl(path) -> list:
    reject_sealed(path)
    with open(path, encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def bucket(d: int) -> str:
    return next(name for lo, hi, name in DIST_BUCKETS if lo <= d <= hi)


def near_pairs(left: list[tuple[int, int]], right: list[tuple[int, int]], max_distance: int, chunks) -> set[tuple[int, int]]:
    """(id, dhash) 두 목록 사이 거리 `max_distance` 이하 쌍. 작은 쪽(left)에 색인을 만든다."""
    chunks = blocklist.validate_chunks(chunks, max_distance)
    index: dict = defaultdict(list)
    for i, h in left:
        for key in blocklist.chunk_keys(h, chunks):
            index[key].append((i, h))
    out = set()
    for j, h in right:
        for key in blocklist.chunk_keys(h, chunks):
            for i, hi in index.get(key, ()):
                if i != j and (h ^ hi).bit_count() <= max_distance:
                    out.add((i, j))
    return out


def identical_groups(rows: list[dict]) -> list[set[int]]:
    """원본 SHA 또는 정방향 픽셀 SHA가 같은 행을 이은 그룹(2행 이상)."""
    parent = list(range(len(rows)))

    def find(x: int) -> int:
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    for key in ("sha256", "upright_rgb_sha256"):
        first: dict = {}
        for i, r in enumerate(rows):
            if r.get(key):
                if r[key] in first:
                    parent[find(i)] = find(first[r[key]])
                else:
                    first[r[key]] = i
    groups: dict = defaultdict(set)
    for i in range(len(rows)):
        groups[find(i)].add(i)
    return [g for g in groups.values() if len(g) > 1]


def diff(old_path, new_path, exact_groups_path, old_pairs_path, rules: dict, dev_path, d6_path, known_near_path,
         crosscheck_paths) -> dict:
    """플랜 2.1 차이 보고 다섯 항목. 예전 파일은 labels.csv 행 순서의 6열 목록이다."""
    old = read_jsonl(old_path)
    new = read_jsonl(new_path)
    old_key = [(r[0], r[1]) for r in old]
    old_by = {k: r for k, r in zip(old_key, old)}
    new_by = {(r["source"], r["stem"]): r for r in new}
    ok = [r for r in new if not r["error"]]
    # 1. 행 대응
    rows = {"old": len(old), "new": len(new), "only_old": len(set(old_by) - set(new_by)),
            "only_new": len(set(new_by) - set(old_by)), "new_errors": len(new) - len(ok),
            "old_errors": sum(1 for r in old if r[4] == "ERROR")}
    # 2. dHash 변화
    dist = Counter()
    for k, r in new_by.items():
        o = old_by.get(k)
        if o and o[4] != "ERROR" and not r["error"]:
            dist[bucket(hamming(o[5], r["dhash"]))] += 1
    # 3. 동일 사진 그룹: 분할 간 그룹 대조
    groups = identical_groups(ok)
    member_group = {(ok[i]["source"], ok[i]["stem"]): n for n, g in enumerate(groups) for i in g}
    cross_ids = {n for n, g in enumerate(groups) if len({ok[i]["split"] for i in g}) > 1}
    old_groups = json.loads(Path(exact_groups_path).read_text(encoding="utf-8"))
    kept = gone = 0
    for g in old_groups:
        ids = {member_group.get((m["source"], m["stem"])) for m in g["members"]}
        if len(ids) == 1 and None not in ids:
            kept += 1
        else:
            gone += 1
    covered = {member_group.get((m["source"], m["stem"])) for g in old_groups for m in g["members"]}
    exact = {"old_groups": len(old_groups), "old_groups_same_in_new": kept, "old_groups_not_in_new": gone,
             "new_cross_split_groups": len(cross_ids),
             "new_cross_split_groups_not_in_old": len(cross_ids - covered),
             "new_within_split_groups": len(groups) - len(cross_ids),
             "new_within_split_duplicate_rows": sum(len(g) - 1 for n, g in enumerate(groups) if n not in cross_ids)}
    # 4. AI Hub 안 근접: 구 train·val ↔ 구 test
    max_d = int(rules_mod.require(rules, "fingerprint", "dhash_max_distance"))
    chunks = rules_mod.require(rules, "fingerprint", "dhash_index_chunks")
    test = [(i, int(r["dhash"], 16)) for i, r in enumerate(ok) if r["split"] == "test"]
    ref = [(i, int(r["dhash"], 16)) for i, r in enumerate(ok) if r["split"] != "test"]
    new_pairs = {(ok[i]["source"], ok[i]["stem"], ok[j]["source"], ok[j]["stem"]) for i, j in near_pairs(test, ref, max_d, chunks)}
    old_pairs = set()
    for p in json.loads(Path(old_pairs_path).read_text(encoding="utf-8")):
        t, f = old_key[p["test_row"]], old_key[p["reference_row"]]
        old_pairs.add((*t, *f))
    near = {"old_pairs": len(old_pairs), "new_pairs": len(new_pairs), "both": len(old_pairs & new_pairs),
            "only_old": len(old_pairs - new_pairs), "only_new": len(new_pairs - old_pairs),
            "new_test_images": len({(p[0], p[1]) for p in new_pairs})}
    # 5. D6·개발 대조(추출본만 읽는다)
    blocks, inputs = blocklist.load_blocks(rules, dev_path, d6_path, known_near_path, crosscheck_paths)
    reasons = Counter()
    hit_d6 = set()
    for r in ok:
        member = {**r, "stem": blocklist.normalize_stem(r["stem"])}
        rs = blocks.reasons(member, blocks.candidates(member))
        for x in rs:
            reasons[x] += 1
        if "d6" in rs:
            hit_d6.add(member["stem"])
    known_far = sum(1 for s in blocks.known_near_stems if s not in hit_d6)
    d6 = {"members_by_reason": dict(sorted(reasons.items())), "known_near_stems": len(blocks.known_near_stems),
          "known_near_stems_beyond_distance": known_far, "inputs": inputs}
    return {"version": "fingerprint-diff-v1",
            "inputs": {"old": sha256_file(old_path), "new": sha256_file(new_path),
                       "exact_groups": sha256_file(exact_groups_path), "old_pairs": sha256_file(old_pairs_path)},
            "rows": rows, "dhash_distance": {name: dist.get(name, 0) for *_, name in DIST_BUCKETS},
            "exact_groups": exact, "aihub_near": near, "d6_dev": d6}


def run_diff(args, rules: dict, rules_sha: str, ledger: Ledger | None) -> dict:
    reject_sealed(args.old, args.new, args.exact_groups, args.old_pairs, args.out)
    if Path(args.out).exists():
        raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {args.out}")
    doc = diff(args.old, args.new, args.exact_groups, args.old_pairs, rules, args.dev, args.d6, args.known_near, args.crosscheck)
    data = (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")
    blocklist.write_outputs([(Path(args.out), data)], ledger, None if ledger is None else {
        "run_id": args.run_id, "jira": JIRA, "stage": "fp_diff", "rules_sha": rules_sha, "inputs": doc["inputs"],
        "output_path": to_posix(str(args.out)), "output_sha": sha256_bytes(data), "exit_code": 0,
        "note": json.dumps({"rows": doc["rows"], "near": doc["aihub_near"]}, ensure_ascii=False)})
    return doc


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    parser.add_argument("--ledger", required=True)
    parser.add_argument("--run-id", required=True)
    sub = parser.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("compute")
    c.add_argument("--dataset", required=True, help="aihub-union-build-v1 경로")
    c.add_argument("--labels-sha", required=True)
    c.add_argument("--split-sha", required=True)
    c.add_argument("--out", required=True)
    c.add_argument("--shards", type=int, default=DEFAULT_SHARDS)
    c.add_argument("--workers", type=int, default=os.cpu_count() or 1)
    c.add_argument("--shard", type=int, help="이 조각만 계산한다")
    d = sub.add_parser("diff")
    d.add_argument("--old", required=True, help="예전 union_fingerprints.jsonl")
    d.add_argument("--new", required=True)
    d.add_argument("--exact-groups", required=True)
    d.add_argument("--old-pairs", required=True, help="예전 dhash_radius4_pairs.json")
    d.add_argument("--dev", required=True)
    d.add_argument("--d6", required=True)
    d.add_argument("--known-near", required=True)
    d.add_argument("--crosscheck", action="append", required=True)
    d.add_argument("--out", required=True)
    args = parser.parse_args(argv)
    ledger = Ledger(args.ledger)
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    if args.cmd == "compute":
        result = compute(args.dataset, args.labels_sha, args.split_sha, args.out, info["rules"], info["rules_sha"], ledger,
                         args.run_id, args.shards, args.workers, args.shard)
        print(json.dumps({k: v for k, v in result.items() if k != "inputs"}, ensure_ascii=False))
    else:
        doc = run_diff(args, info["rules"], info["rules_sha"], ledger)
        print(json.dumps({k: doc[k] for k in ("rows", "dhash_distance", "aihub_near")}, ensure_ascii=False))


if __name__ == "__main__":
    sys.exit(run_cli(main))
