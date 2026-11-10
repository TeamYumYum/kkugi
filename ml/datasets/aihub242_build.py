"""AI Hub 242 신규 클래스 자료를 분할 v2에 더한다(S15P31E101-436 플랜 2.9·2.5·2.6).

    extract  zip에서 채택 폴더(`aihub242_mapping.csv`의 adopt 행)의 사진을 꺼낸다. 원본 지문(봉인 식)과 작업본
             (EXIF 정방향, 긴 변 1024, JPEG 90, union 빌드와 같음)을 만들고 `rows.jsonl`을 쓴다.
    build    242 묶음(같은 SHA·정방향 픽셀·dHash 거리 임계 이하)을 만든다. 클래스가 섞인 묶음, union 사진(분할 v2 전체)과
             근접한 묶음, D5 학습 가능 지문과 근접한 묶음은 뺀다. 남은 묶음은 `assign_new_classes`로 클래스별 80/10/10을
             배정하고, train 장수가 S7 하한 미만인 이름은 뺀다. 분할 v2 동결 manifest의 묶음을 그대로 두고 242 묶음을 더한
             후보 manifest를 쓴다. 차단기는 이 후보를 받는다.
    freeze   원장에서 build → 차단 1회차 → 2회차(제거 0) 사슬을 확인하고, v2 묶음이 하나도 빠지지 않았는지 본 뒤 동결 기록을 쓴다.
    compose  동결 manifest → 학습 데이터셋(`labels.csv`·`classes.json`·`stats.json`)과 사진 루트(`root/work1024/<코드>`
             심볼릭 링크)를 만든다. test 묶음은 쓰지 않는다. 형식은 `training.w09a.split_v2_labels` 출력과 같다.

zip 안 파일 이름은 UTF-8 표시가 없으면 CP949다. 사진 파일은 extract만 연다. build·freeze·compose는 지문과 목록만 본다.
"""

from __future__ import annotations

import argparse
import csv
import io
import json
import os
import sys
import unicodedata
import zipfile
from collections import Counter, defaultdict
from pathlib import Path, PurePosixPath

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))  # ml/ — guard 패키지
sys.path.insert(0, str(Path(__file__).resolve().parent))  # ml/datasets — `-m datasets.aihub242_build` 실행에서도 찾는다

import aihub_fingerprints as fpmod
from aihub_split_v2 import assign_new_classes

from guard import blocklist
from guard import rules as rules_mod
from guard.exit_codes import (
    BLOCK_RESIDUAL,
    INPUT_PIN_MISMATCH,
    INPUT_REJECTED,
    GuardError,
    run_cli,
)
from guard.fingerprint import fingerprint_image, hamming, pillow_version
from guard.ledger import Ledger
from guard.paths import reject_sealed
from guard.rules import sha256_bytes, sha256_file

JIRA = "S15P31E101-436"
SOURCE = "aihub242"
VERSION = "aihub242-v1"
SPLIT_VERSION = "aihub-union-split-v2+aihub242-v1"
MAPPING = Path(__file__).resolve().parent / "aihub242_mapping.csv"
WORK_LONG_SIDE = 1024  # aihub74_build·aihub_union_build와 같은 값
JPEG_QUALITY = 90
NEW_CODE = "N{:05d}"
FP_KEYS = ("sha256", "upright_rgb_sha256", "dhash")
LABEL_FIELDS = ("stem", "set_id", "code", "split", "raw_path", "work_path", "raw_w", "raw_h", "work_w", "work_h",
                "dish_xmin", "dish_ymin", "dish_xmax", "dish_ymax", "food_xmin", "food_ymin", "food_xmax", "food_ymax",
                "multi_food", "source")
KEPT_SPLITS = ("train", "val")


# ----------------------------------------------------------------------------- 공용


def nfc(text: str) -> str:
    return unicodedata.normalize("NFC", text)


def load_mapping(path: Path = MAPPING) -> dict[str, str]:
    """채택(adopt) 폴더 → 대상 이름. 결정은 adopt·reject만 받는다."""
    out = {}
    with open(path, encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            if r["decision"] not in ("adopt", "reject"):
                raise GuardError(INPUT_REJECTED, f"매핑 결정은 adopt·reject다: {r}")
            folder = nfc(r["folder"])
            if folder in out:
                raise GuardError(INPUT_REJECTED, f"매핑 폴더 중복: {folder}")
            if r["decision"] == "adopt":
                out[folder] = nfc(r["name"])
    if not out:
        raise GuardError(INPUT_REJECTED, "채택 폴더가 없다")
    return out


def assign_codes(names, existing_codes, existing_names) -> dict[str, str]:
    """신규 이름에 `N00001`부터 가나다순(유니코드 NFC 순)으로 코드를 붙인다(Q-436-7 A, T13).

    기존 클래스 이름과 같은 신규 이름, 기존 코드와 겹치는 코드는 거부한다.
    """
    names = sorted({nfc(n) for n in names})
    clash = sorted(set(names) & {nfc(n) for n in existing_names})
    if clash:
        raise GuardError(INPUT_REJECTED, f"기존 클래스 이름과 같은 신규 이름이다(별칭으로 처리한다): {clash}")
    codes = {n: NEW_CODE.format(i + 1) for i, n in enumerate(names)}
    overlap = sorted(set(codes.values()) & set(existing_codes))
    if overlap:
        raise GuardError(INPUT_REJECTED, f"신규 코드가 기존 코드와 겹친다: {overlap}")
    return codes


def zip_name(info: zipfile.ZipInfo) -> str:
    """UTF-8 표시(비트 11)가 없으면 Python은 cp437로 읽는다. 242는 CP949로 저장되어 있어 다시 디코드한다."""
    name = info.filename
    if not info.flag_bits & 0x800:
        name = name.encode("cp437").decode("cp949")
    return nfc(name)


def read_jsonl(path) -> list[dict]:
    with open(path, encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def check_pillow(rules: dict) -> None:
    pin = rules_mod.require(rules, "fingerprint", "pillow_pin")
    if pillow_version() != pin:
        raise GuardError(INPUT_REJECTED, f"Pillow {pillow_version()}가 규칙 핀 {pin}과 다르다. 지문이 봉인 식과 달라진다")


def pin(path, expected: str | None, what: str) -> str:
    reject_sealed(path)
    if not Path(path).is_file():
        raise GuardError(INPUT_REJECTED, f"{what} 파일이 없다: {path}")
    actual = sha256_file(path)
    if expected is not None and actual != expected:
        raise GuardError(INPUT_PIN_MISMATCH, f"{what} SHA {actual}가 기대값 {expected}와 다르다: {path}")
    return actual


def no_outputs(paths) -> None:
    for p in paths:
        if Path(p).exists():
            raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {p}")


def json_bytes(doc) -> bytes:
    return (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")


# ----------------------------------------------------------------------------- extract


def list_jobs(zips: list[Path], adopt: dict[str, str]) -> list[tuple[str, str, str, str]]:
    """(zip 경로, zip 안 원래 이름, 폴더, stem). 채택 폴더의 jpg만, stem 순. stem이 겹치면 거부한다."""
    jobs, seen = [], {}
    for z in sorted(zips):
        with zipfile.ZipFile(z) as zf:
            for info in zf.infolist():
                name = zip_name(info)
                path = PurePosixPath(name)
                if info.is_dir() or path.suffix.lower() not in (".jpg", ".jpeg") or len(path.parts) != 2:
                    continue
                folder = path.parts[0]
                if folder not in adopt:
                    continue
                stem = blocklist.normalize_stem(path.stem, "242 stem")
                if stem in seen:
                    raise GuardError(INPUT_REJECTED, f"242 stem 중복: {stem} ({seen[stem]}, {z.name})")
                seen[stem] = z.name
                jobs.append((str(z), info.filename, folder, stem))
    return sorted(jobs, key=lambda j: j[3])


_ZIPS: dict[str, zipfile.ZipFile] = {}


def extract_one(job: tuple[str, str, str, str, str, str]) -> dict:
    """원본을 `raw/<폴더>/`에 쓰고, 원본 지문과 작업본을 만든다. 실패는 `error`에 남긴다(묶음 제외는 build가 한다)."""
    from PIL import Image, ImageOps

    zpath, inner, folder, stem, code, out = job
    out = Path(out)
    raw_rel = f"raw/{folder}/{stem}{PurePosixPath(inner).suffix.lower()}"
    work_rel = f"work1024/{code}/{stem}.jpg"
    row = {"source": SOURCE, "stem": stem, "folder": folder, "code": code, "zip": Path(zpath).name,
           "raw_path": raw_rel, "work_path": work_rel, "raw_w": None, "raw_h": None, "work_w": None, "work_h": None,
           "sha256": None, "upright_rgb_sha256": None, "dhash": None, "error": None}
    try:
        zf = _ZIPS.get(zpath) or _ZIPS.setdefault(zpath, zipfile.ZipFile(zpath))
        raw = out / raw_rel
        raw.parent.mkdir(parents=True, exist_ok=True)
        raw.write_bytes(zf.read(inner))
        row.update(fingerprint_image(raw))
        dst = out / work_rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        with Image.open(raw) as im:
            row["raw_w"], row["raw_h"] = im.size
            im.draft("RGB", (WORK_LONG_SIDE, WORK_LONG_SIDE))
            im = ImageOps.exif_transpose(im).convert("RGB")
            im.thumbnail((WORK_LONG_SIDE, WORK_LONG_SIDE), Image.Resampling.LANCZOS)
            tmp = dst.with_name(dst.name + ".part")
            im.save(tmp, "JPEG", quality=JPEG_QUALITY, optimize=True)
            os.replace(tmp, dst)
            row["work_w"], row["work_h"] = im.size
    except Exception as e:  # noqa: BLE001 - 손상 사진 한 장이 전체를 멈추지 않게 한다
        row["error"] = f"{type(e).__name__}: {e}"[:300]
    return row


def run_extract(zips_dir, out_dir, rules: dict, rules_sha: str, ledger: Ledger | None, run_id: str,
                workers: int = 8, mapping: Path = MAPPING, existing_classes=None) -> dict:
    from multiprocessing import get_context

    check_pillow(rules)
    out_dir = Path(out_dir)
    reject_sealed(zips_dir, out_dir)
    if out_dir.exists() and any(out_dir.iterdir()):
        raise GuardError(INPUT_REJECTED, f"출력 폴더가 비어 있지 않다: {out_dir}")
    if not 1 <= workers <= 16:
        raise GuardError(INPUT_REJECTED, f"workers는 1~16이다(공유 서버 CPU 상한): {workers}")
    adopt = load_mapping(mapping)
    classes = json.loads(Path(existing_classes).read_text(encoding="utf-8")) if existing_classes else {}
    codes = assign_codes(set(adopt.values()), set(classes), [c.get("name", "") for c in classes.values()])
    zips = sorted(Path(zips_dir).glob("*.zip"))
    jobs = [(z, inner, folder, stem, codes[adopt[folder]], str(out_dir)) for z, inner, folder, stem in list_jobs(zips, adopt)]
    missing = sorted(set(adopt) - {j[2] for j in jobs})
    if missing:
        raise GuardError(INPUT_REJECTED, f"zip에 없는 채택 폴더: {missing}")
    out_dir.mkdir(parents=True, exist_ok=True)
    with get_context("spawn").Pool(workers) as pool:
        rows = pool.map(extract_one, jobs, chunksize=64)
    rows.sort(key=lambda r: r["stem"])
    data = b"".join(fpmod.encode_row(r) for r in rows)
    doc = {"version": VERSION, "jira": JIRA, "rows": len(rows), "errors": sum(1 for r in rows if r["error"]),
           "codes": {n: c for n, c in sorted(codes.items())},
           "per_folder": dict(sorted(Counter(r["folder"] for r in rows).items())),
           "mapping_sha256": sha256_file(mapping), "existing_classes_sha256": sha256_file(existing_classes) if existing_classes else None,
           "zips": {z.name: sha256_file(z) for z in zips}, "pillow": pillow_version(), "rows_sha256": sha256_bytes(data),
           "generator": fpmod.code_info(__file__)}
    blocklist.write_outputs([(out_dir / "rows.jsonl", data), (out_dir / "extract.json", json_bytes(doc))], ledger, {
        "run_id": run_id, "jira": JIRA, "stage": "aihub242_extract", "rules_sha": rules_sha,
        "output_path": fpmod.to_posix(str(out_dir / "rows.jsonl")), "output_sha": doc["rows_sha256"],
        "code_commit": doc["generator"]["commit"], "exit_code": 0,
        "note": json.dumps({"rows": doc["rows"], "errors": doc["errors"]})})
    return doc


# ----------------------------------------------------------------------------- build


class UnionFind:
    def __init__(self, n: int):
        self.p = list(range(n))

    def find(self, x: int) -> int:
        while self.p[x] != x:
            self.p[x] = self.p[self.p[x]]
            x = self.p[x]
        return x

    def union(self, a: int, b: int) -> None:
        ra, rb = self.find(a), self.find(b)
        if ra != rb:
            self.p[max(ra, rb)] = min(ra, rb)


def is_near(a: dict, b: dict, max_d: int) -> bool:
    return (a["sha256"] == b["sha256"] or (a.get("upright_rgb_sha256") is not None
                                          and a.get("upright_rgb_sha256") == b.get("upright_rgb_sha256"))
            or hamming(a["dhash"], b["dhash"]) <= max_d)


class NearIndex:
    """지문 목록의 색인. 거리 d 이하는 d + 1개 이상의 구간 중 하나가 반드시 같으므로(비둘기집) 빠짐없이 찾는다."""

    def __init__(self, fps: list[dict], max_d: int, chunks):
        self.fps, self.max_d = fps, max_d
        self.chunks = blocklist.validate_chunks(chunks, max_d)
        self.by_key: dict = defaultdict(set)
        for i, fp in enumerate(fps):
            for key in blocklist.chunk_keys(int(fp["dhash"], 16), self.chunks):
                self.by_key[key].add(i)
            self.by_key[("sha", fp["sha256"])].add(i)
            if fp.get("upright_rgb_sha256"):
                self.by_key[("px", fp["upright_rgb_sha256"])].add(i)

    def query(self, fp: dict) -> list[int]:
        found: set[int] = set()
        for key in blocklist.chunk_keys(int(fp["dhash"], 16), self.chunks):
            found |= self.by_key.get(key, set())
        found |= self.by_key.get(("sha", fp["sha256"]), set())
        if fp.get("upright_rgb_sha256"):
            found |= self.by_key.get(("px", fp["upright_rgb_sha256"]), set())
        return sorted(i for i in found if is_near(fp, self.fps[i], self.max_d))


def build(rows: list[dict], v2_bundles: list[dict], union_fps, d5_fps: list[dict], rules: dict) -> dict:
    """후보 묶음과 제외 기록을 만든다. 파일은 쓰지 않는다. `union_fps`는 한 번만 훑는 반복자다."""
    max_d = int(rules_mod.require(rules, "fingerprint", "dhash_max_distance"))
    chunks = rules_mod.require(rules, "fingerprint", "dhash_index_chunks")
    min_train = int(rules_mod.require(rules, "stops", "S7", "min_images_per_name"))
    excluded: dict[str, set[str]] = defaultdict(set)
    detail: dict[str, list] = defaultdict(list)
    ok = [r for r in rows if not r["error"]]
    errors = sorted(r["stem"] for r in rows if r["error"])

    # 242 안의 근접 묶음(같은 사진의 재게시·크기 변형을 한 묶음으로)
    index = NearIndex(ok, max_d, chunks)
    uf = UnionFind(len(ok))
    for i, r in enumerate(ok):
        for j in index.query(r):
            uf.union(i, j)
    groups: dict[int, list[int]] = defaultdict(list)
    for i in range(len(ok)):
        groups[uf.find(i)].append(i)
    bundles = {}
    member_bundle = {}
    for idx in groups.values():
        idx.sort(key=lambda i: ok[i]["stem"])
        bid = f"{SOURCE}|{ok[idx[0]]['stem']}"
        bundles[bid] = idx
        for i in idx:
            member_bundle[i] = bid
        if len({ok[i]["code"] for i in idx}) > 1:
            excluded[bid].add("mixed_class")

    # union 사진(분할 v2의 train·val·test 전체)과 근접하면 같은 사진이 두 클래스나 평가 분할에 걸칠 수 있어 뺀다(보수안)
    union_n = 0
    for fp in union_fps:
        union_n += 1
        if fp.get("dhash") is None or fp.get("sha256") is None:
            continue
        for i in index.query(fp):
            bid = member_bundle[i]
            excluded[bid].add("near_union")
            detail[bid].append({"reason": "near_union", "stem": ok[i]["stem"], "union_source": fp.get("source"),
                                "union_stem": fp.get("stem"), "union_split": fp.get("split")})
    for fp in d5_fps:
        for i in index.query(fp):
            bid = member_bundle[i]
            excluded[bid].add("near_d5")
            detail[bid].append({"reason": "near_d5", "stem": ok[i]["stem"], "d5_stem": fp.get("stem")})

    kept = {bid: idx for bid, idx in bundles.items() if bid not in excluded}
    split, deviation = assign_new_classes([(bid, ok[idx[0]]["code"], len(idx)) for bid, idx in sorted(kept.items())])
    per_code: dict[str, Counter] = defaultdict(Counter)
    for bid, idx in kept.items():
        per_code[ok[idx[0]]["code"]][split[bid]] += len(idx)
    below = sorted(c for c, n in per_code.items() if n["train"] < min_train)
    for bid, idx in kept.items():
        if ok[idx[0]]["code"] in below:
            excluded[bid].add("s7_below_min")

    v2_ids = {b["bundle_id"] for b in v2_bundles}
    new_bundles = []
    for bid, idx in sorted(bundles.items()):
        if bid in excluded:
            continue
        if bid in v2_ids:
            raise GuardError(INPUT_REJECTED, f"242 묶음 ID가 v2 묶음과 겹친다: {bid}")
        members = [{"stem": ok[i]["stem"], "source": SOURCE, "code": ok[i]["code"], "unit_id": bid,
                    "raw_path": ok[i]["raw_path"], "work_path": ok[i]["work_path"], **{k: ok[i][k] for k in FP_KEYS}}
                   for i in idx]
        new_bundles.append({"bundle_id": bid, "code": ok[idx[0]]["code"], "split": split[bid], "members": members})
    excl_rows = [{"bundle_id": bid, "reasons": sorted(excluded[bid]), "members": [ok[i]["stem"] for i in bundles[bid]],
                  "code": ok[bundles[bid][0]]["code"], "detail": detail.get(bid, [])[:20]} for bid in sorted(excluded)]
    return {"bundles": list(v2_bundles) + new_bundles, "new_bundles": new_bundles, "excluded": excl_rows,
            "errors": errors, "deviation": deviation, "below_min": below, "union_scanned": union_n,
            "d5_scanned": len(d5_fps), "min_train": min_train}


def new_stats(new_bundles: list[dict]) -> dict:
    per: dict[str, Counter] = defaultdict(Counter)
    for b in new_bundles:
        per[b["code"]][b["split"]] += len(b["members"])
        per[b["code"]]["bundles"] += 1
    return {c: dict(sorted(n.items())) for c, n in sorted(per.items())}


def load_v2(v2_freeze, v2_freeze_sha: str, v2_manifest) -> tuple[dict, list[dict]]:
    """분할 v2 동결 기록과 manifest를 SHA 사슬로 대조해 읽는다(T10)."""
    pin(v2_freeze, v2_freeze_sha, "분할 v2 동결 기록")
    record = json.loads(Path(v2_freeze).read_text(encoding="utf-8"))
    pin(v2_manifest, record["manifest_sha256"], "분할 v2 동결 manifest")
    return record, json.loads(Path(v2_manifest).read_text(encoding="utf-8"))["bundles"]


def iter_jsonl(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.strip():
                yield json.loads(line)


BUILD_NAMES = ("candidate.json", "aihub242_build.json", "excluded_bundles.jsonl")


def run_build(paths: dict, shas: dict, out_dir, rules: dict, rules_sha: str, ledger: Ledger | None, run_id: str) -> dict:
    """`paths`: rows, v2_freeze, v2_manifest, union_fingerprints, d5(없으면 None). `shas`: rows, v2_freeze."""
    out_dir = Path(out_dir)
    reject_sealed(out_dir, *[p for p in paths.values() if p])
    no_outputs(out_dir / n for n in BUILD_NAMES)
    inputs = {"rows": pin(paths["rows"], shas["rows"], "242 rows.jsonl"),
              "v2_freeze": pin(paths["v2_freeze"], shas["v2_freeze"], "분할 v2 동결 기록")}
    record, v2_bundles = load_v2(paths["v2_freeze"], shas["v2_freeze"], paths["v2_manifest"])
    inputs["v2_manifest"] = record["manifest_sha256"]
    inputs["union_fingerprints"] = pin(paths["union_fingerprints"], record["inputs"]["fingerprints"], "union 지문")
    inputs["v2_labels_csv"] = record["inputs"]["labels_csv"]
    d5 = []
    if paths.get("d5"):
        inputs["d5"] = pin(paths["d5"], None, "D5 학습 가능 지문")
        d5 = json.loads(Path(paths["d5"]).read_text(encoding="utf-8"))["fingerprints"]
    result = build(read_jsonl(paths["rows"]), v2_bundles, iter_jsonl(paths["union_fingerprints"]), d5, rules)
    manifest = blocklist.canonical({"bundles": result["bundles"]})
    reasons = Counter(r for e in result["excluded"] for r in e["reasons"])
    doc = {"version": VERSION, "jira": JIRA, "inputs": inputs, "rules_sha256": rules_sha, "generator": fpmod.code_info(__file__),
           "manifest_sha256": sha256_bytes(manifest), "v2_bundles": len(v2_bundles), "new_bundles": len(result["new_bundles"]),
           "new_classes": new_stats(result["new_bundles"]), "deviation": result["deviation"], "below_min": result["below_min"],
           "s7_min_images_per_name": result["min_train"], "fingerprint_errors": result["errors"],
           "excluded_bundles": len(result["excluded"]), "excluded_images": sum(len(e["members"]) for e in result["excluded"]),
           "excluded_reasons": dict(sorted(reasons.items())), "union_scanned": result["union_scanned"],
           "d5_scanned": result["d5_scanned"], "d5_note": None if d5 else "D5 학습 가능 지문 없음(촬영 0건)"}
    excl = b"".join(fpmod.encode_row(e) for e in result["excluded"])
    blocklist.write_outputs([(out_dir / BUILD_NAMES[0], manifest), (out_dir / BUILD_NAMES[1], json_bytes(doc)),
                             (out_dir / BUILD_NAMES[2], excl)], ledger, {
        "run_id": run_id, "jira": JIRA, "stage": "aihub242_build", "rules_sha": rules_sha,
        "inputs": {**inputs, "generator": doc["generator"]}, "manifest_sha": doc["manifest_sha256"],
        "output_path": fpmod.to_posix(str(out_dir / BUILD_NAMES[0])), "output_sha": sha256_bytes(json_bytes(doc)),
        "code_commit": doc["generator"]["commit"], "exit_code": 0,
        "note": json.dumps({"new_classes": doc["new_classes"], "excluded_reasons": doc["excluded_reasons"]})})
    return doc


# ----------------------------------------------------------------------------- freeze


def build_chain(rows: list[dict], manifest_sha: str, block_sha: str, rules_sha: str) -> dict:
    """`aihub242_build`(후보) → 차단 1회차(후보 → 동결 대상) → 2회차(동결 대상, 제거 0) 사슬에서 build 행을 돌려준다."""
    ok = [r for r in rows if r.get("exit_code") == 0 and r.get("rules_sha") == rules_sha]
    second = [r for r in ok if r["stage"] == "block_check" and r.get("manifest_sha") == manifest_sha
              and r.get("block_result_sha") == block_sha and r.get("removed_count") == 0]
    if not second:
        raise GuardError(INPUT_PIN_MISMATCH, "원장에 이 manifest의 통과한 차단 검사 행(제거 0)이 없다")
    builds = {r["manifest_sha"]: r for r in ok if r["stage"] == "aihub242_build" and r.get("manifest_sha")}
    first = [r for r in ok if r["stage"] == "block_check" and r.get("filtered_manifest_sha") == manifest_sha
             and r.get("manifest_sha") in builds]
    if not first:
        raise GuardError(INPUT_PIN_MISMATCH, "이 manifest는 aihub242_build 후보를 차단기 1회차에 넣어 나온 결과가 아니다")
    return builds[first[-1]["manifest_sha"]]


def freeze(manifest_path, block_result_path, out_record, v2_freeze, rules: dict, rules_sha: str, ledger: Ledger,
           approval_text: str, approval_ref: str, run_id: str) -> dict:
    """사슬, 2회차 제거 0, v2 묶음 보존(T10), S7 하한을 확인하고 동결 기록을 쓴다. `gpu_launch.check_frozen`과 같은 키다."""
    reject_sealed(manifest_path, block_result_path, out_record, v2_freeze, ledger.path)
    if not (approval_text or "").strip() or not (approval_ref or "").strip():
        raise GuardError(INPUT_REJECTED, "동결에는 사람 승인 원문과 그 위치가 필요하다")
    no_outputs([out_record])
    manifest_sha, block_sha = sha256_file(manifest_path), sha256_file(block_result_path)
    result = json.loads(Path(block_result_path).read_text(encoding="utf-8"))
    if result.get("manifest_sha256") != manifest_sha or result.get("filtered_manifest_sha256") != manifest_sha:
        raise GuardError(INPUT_PIN_MISMATCH, "차단 결과가 이 manifest의 2회차 검사가 아니다")
    if result.get("rules_sha256") != rules_sha:
        raise GuardError(INPUT_PIN_MISMATCH, f"차단 결과의 규칙 SHA가 현재 규칙 {rules_sha}와 다르다. 다시 검사한다")
    if result.get("removed_count") != 0 or result.get("residual") != 0:
        raise GuardError(BLOCK_RESIDUAL, f"2회차 제거 수가 0이 아니다: {result.get('removed_count')}")
    built = build_chain(ledger.rows(), manifest_sha, block_sha, rules_sha)
    inputs = dict(built.get("inputs") or {})
    generator = inputs.pop("generator", None)
    if sha256_file(v2_freeze) != inputs.get("v2_freeze"):
        raise GuardError(INPUT_PIN_MISMATCH, "분할 v2 동결 기록이 build 입력과 다르다")
    v2 = json.loads(Path(v2_freeze).read_text(encoding="utf-8"))
    bundles = blocklist.validate_bundles(json.loads(Path(manifest_path).read_text(encoding="utf-8")))
    old = [b for b in bundles if not b["bundle_id"].startswith(f"{SOURCE}|")]
    new = [b for b in bundles if b["bundle_id"].startswith(f"{SOURCE}|")]
    if len(old) != v2["bundles"] or sum(len(b["members"]) for b in old) != v2["images"]:
        raise GuardError(BLOCK_RESIDUAL, f"분할 v2 묶음이 차단에서 빠졌다({len(old)}/{v2['bundles']}). v2를 다시 확인한다")
    stats = new_stats(new)
    min_train = int(rules_mod.require(rules, "stops", "S7", "min_images_per_name"))
    below = sorted(c for c, n in stats.items() if n.get("train", 0) < min_train)
    if below:
        raise GuardError(INPUT_REJECTED, f"S7 하한({min_train}장) 미만 신규 클래스가 동결 대상에 있다: {below}")
    record = {"split_version": SPLIT_VERSION, "manifest_sha256": manifest_sha, "block_result_sha256": block_sha,
              "rules_sha256": rules_sha, "generator": generator, "inputs": inputs, "v2_split_version": v2["split_version"],
              "new_classes": stats, "bundles": len(bundles), "images": sum(len(b["members"]) for b in bundles),
              "approval_ref": approval_ref}
    data = json_bytes(record)
    blocklist.write_outputs([(Path(out_record), data)], ledger, {
        "run_id": run_id, "jira": JIRA, "stage": "split_freeze", "rules_sha": rules_sha, "manifest_sha": manifest_sha,
        "block_result_sha": block_sha, "output_path": fpmod.to_posix(str(out_record)), "output_sha": sha256_bytes(data),
        "approval_text": approval_text, "approval_ref": approval_ref, "exit_code": 0})
    return record


# ----------------------------------------------------------------------------- compose


def compose_files(record: dict, bundles: list[dict], union_labels: Path, rows_242: list[dict], union_classes: dict,
                  union_stats: dict, freeze_sha: str, names: dict[str, str]) -> tuple[dict, list[tuple[str, bytes]]]:
    """(결과 문서, [(파일 이름, bytes)]). test 묶음은 쓰지 않는다. 출력 bytes는 입력 행 순서와 무관하다(T14)."""
    wanted: dict[tuple[str, str], tuple[str, str, str, str]] = {}
    skipped = Counter()
    for b in bundles:
        if b["split"] not in ("train", "val", "test"):
            raise GuardError(INPUT_REJECTED, f"manifest 묶음의 분할을 모른다: {b['bundle_id']} {b['split']!r}")
        if b["split"] not in KEPT_SPLITS:
            skipped[b["split"]] += len(b["members"])
            continue
        for m in b["members"]:
            wanted[(m["source"], m["stem"])] = (b["split"], b["bundle_id"], m["work_path"], m["code"])
    out_rows = []
    with open(union_labels, encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        fields = list(reader.fieldnames or [])
        for lab in reader:
            hit = wanted.get((lab["source"], lab["stem"]))
            if hit is None:
                continue
            split, bid, work_path, code = hit
            if lab["work_path"] != work_path or lab["code"] != code:
                raise GuardError(INPUT_PIN_MISMATCH, f"union labels.csv 행이 manifest와 다르다: {lab['source']} {lab['stem']}")
            out_rows.append({**lab, "split": split, "bundle_id": bid})
    if fields[:len(LABEL_FIELDS)] != list(LABEL_FIELDS):
        raise GuardError(INPUT_REJECTED, f"union labels.csv 열이 예상과 다르다: {fields}")
    for r in rows_242:
        hit = wanted.get((SOURCE, r["stem"]))
        if hit is None:
            continue
        split, bid, work_path, code = hit
        if r["work_path"] != work_path or r["code"] != code:
            raise GuardError(INPUT_PIN_MISMATCH, f"242 rows 행이 manifest와 다르다: {r['stem']}")
        out_rows.append({"stem": r["stem"], "set_id": bid, "code": code, "split": split, "raw_path": r["raw_path"],
                         "work_path": work_path, "raw_w": r["raw_w"], "raw_h": r["raw_h"], "work_w": r["work_w"],
                         "work_h": r["work_h"], "multi_food": 0, "source": SOURCE, "bundle_id": bid})
    if len(out_rows) != len(wanted):
        found = {(r["source"], r["stem"]) for r in out_rows}
        missing = sorted(k for k in wanted if k not in found)
        raise GuardError(INPUT_REJECTED, f"labels.csv·rows에 없는 manifest 멤버 {len(missing)}개: {missing[:3]}")
    out_rows.sort(key=lambda r: (r["source"], r["stem"]))
    buf = io.StringIO()
    w = csv.DictWriter(buf, fieldnames=fields + (["bundle_id"] if "bundle_id" not in fields else []), lineterminator="\n",
                       restval="")
    w.writeheader()
    w.writerows(out_rows)

    new_codes = sorted(record["new_classes"])
    by_code = {c: n for n, c in names.items()}
    unknown = sorted(set(new_codes) - set(by_code))
    if unknown:
        raise GuardError(INPUT_PIN_MISMATCH, f"동결 신규 클래스 {unknown}가 추출 코드에 없다")
    # S7 하한 미달·차단으로 동결에서 빠진 이름은 classes.json에 넣지 않고 j 이관 목록에 남긴다(플랜 2.6, 리뷰 F4)
    to_j = sorted(by_code[c] for c in set(by_code) - set(new_codes))
    classes = dict(union_classes)
    for c in new_codes:
        if c in classes:
            raise GuardError(INPUT_REJECTED, f"신규 코드가 기존 classes.json에 있다: {c}")
        classes[c] = {"name": by_code[c], "serving_g": None, "nutrition": None, "source": SOURCE}
    if list(classes)[:len(union_classes)] != list(union_classes):
        raise GuardError(INPUT_REJECTED, "기존 클래스 순서가 바뀌었다")
    counts = {s: dict(sorted(Counter(r["source"] for r in out_rows if r["split"] == s).items())) for s in KEPT_SPLITS}
    stats = dict(union_stats)
    stats.update({"dataset_version": f"{record['split_version']}+{union_stats.get('dataset_version')}",
                  "split_version": record["split_version"], "freeze_record_sha256": freeze_sha,
                  "split_v2_counts": counts, "split_v2_excluded_test_images": sum(skipped.values()),
                  "new_classes": {c: {"name": by_code[c], **record["new_classes"][c]} for c in new_codes}})
    if not stats.get("preprocessing", {}).get("exif_transpose"):
        raise GuardError(INPUT_REJECTED, "union 전처리가 exif_transpose가 아니다. 242 작업본과 정책이 다르다")
    files = [("labels.csv", buf.getvalue().encode("utf-8")),
             ("classes.json", (json.dumps(classes, ensure_ascii=False, indent=1) + "\n").encode("utf-8")),
             ("stats.json", json_bytes(stats))]
    doc = {"inputs": {"freeze_record": freeze_sha, "manifest": record["manifest_sha256"]}, "counts": counts,
           "excluded_test_images": dict(sorted(skipped.items())), "rows": len(out_rows), "new_codes": new_codes,
           "to_j": to_j}
    return doc, files


def link_root(root: Path, union_dir: Path, aihub242_dir: Path, union_codes, new_codes) -> None:
    """`root/work1024/<코드>`를 union 또는 242 작업본 폴더로 가리키는 심볼릭 링크를 만든다. 사진은 복사하지 않는다."""
    work = root / "work1024"
    work.mkdir(parents=True, exist_ok=False)
    for c in union_codes:
        src = union_dir / "work1024" / c
        if src.is_dir():
            os.symlink(src.resolve(), work / c, target_is_directory=True)
    for c in new_codes:
        os.symlink((aihub242_dir / "work1024" / c).resolve(), work / c, target_is_directory=True)


def run_compose(freeze_path, freeze_sha: str, manifest_path, union_dir, aihub242_dir, out_dir, rules_sha: str,
                ledger: Ledger | None, run_id: str) -> dict:
    out_dir, union_dir, aihub242_dir = Path(out_dir), Path(union_dir), Path(aihub242_dir)
    reject_sealed(freeze_path, manifest_path, union_dir, aihub242_dir, out_dir)
    names_out = ("labels.csv", "classes.json", "stats.json", "compose.json")
    no_outputs([out_dir / n for n in names_out] + [out_dir / "root"])
    pin(freeze_path, freeze_sha, "242 동결 기록")
    record = json.loads(Path(freeze_path).read_text(encoding="utf-8"))
    pin(manifest_path, record["manifest_sha256"], "242 동결 manifest")
    pin(union_dir / "labels.csv", record["inputs"]["v2_labels_csv"], "union labels.csv")
    pin(aihub242_dir / "rows.jsonl", record["inputs"]["rows"], "242 rows.jsonl")
    extract = json.loads((aihub242_dir / "extract.json").read_text(encoding="utf-8"))
    if extract.get("rows_sha256") != record["inputs"]["rows"]:  # 이름의 출처도 동결된 rows와 같은 추출이어야 한다(리뷰 F5)
        raise GuardError(INPUT_PIN_MISMATCH, "extract.json이 동결 기록의 rows.jsonl과 같은 추출이 아니다")
    bundles = json.loads(Path(manifest_path).read_text(encoding="utf-8"))["bundles"]
    union_classes = json.loads((union_dir / "classes.json").read_text(encoding="utf-8"))
    union_stats = json.loads((union_dir / "stats.json").read_text(encoding="utf-8"))
    doc, files = compose_files(record, bundles, union_dir / "labels.csv", read_jsonl(aihub242_dir / "rows.jsonl"),
                               union_classes, union_stats, freeze_sha, extract["codes"])
    doc.update(union_dir=union_dir.as_posix(), aihub242_dir=aihub242_dir.as_posix(), image_root=(out_dir / "root").as_posix(),
               files={n: sha256_bytes(d) for n, d in files})
    link_root(out_dir / "root", union_dir, aihub242_dir, list(union_classes), doc["new_codes"])
    blocklist.write_outputs([(out_dir / n, d) for n, d in files] + [(out_dir / "compose.json", json_bytes(doc))], ledger, {
        "run_id": run_id, "jira": JIRA, "stage": "aihub242_compose", "rules_sha": rules_sha,
        "manifest_sha": record["manifest_sha256"], "output_path": fpmod.to_posix(str(out_dir / "labels.csv")),
        "output_sha": doc["files"]["labels.csv"], "exit_code": 0, "note": json.dumps(doc["counts"])})
    return doc


# ----------------------------------------------------------------------------- CLI


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    parser.add_argument("--ledger", required=True)
    parser.add_argument("--run-id", required=True)
    sub = parser.add_subparsers(dest="cmd", required=True)
    e = sub.add_parser("extract")
    e.add_argument("--zips-dir", required=True)
    e.add_argument("--existing-classes", required=True, help="union classes.json(신규 이름·코드 겹침 검사)")
    e.add_argument("--out", required=True)
    e.add_argument("--workers", type=int, default=8)
    b = sub.add_parser("build")
    b.add_argument("--rows", required=True)
    b.add_argument("--rows-sha", required=True)
    b.add_argument("--v2-freeze", required=True)
    b.add_argument("--v2-freeze-sha", required=True)
    b.add_argument("--v2-manifest", required=True)
    b.add_argument("--union-fingerprints", required=True)
    b.add_argument("--d5", help="D5 학습 가능 지문(d5_trainable_fingerprints.json). 없으면 생략")
    b.add_argument("--out", required=True)
    f = sub.add_parser("freeze")
    f.add_argument("--manifest", required=True, help="차단기 1회차가 쓴 제거 뒤 manifest")
    f.add_argument("--block-result", required=True, help="그 manifest의 차단기 2회차 결과")
    f.add_argument("--v2-freeze", required=True)
    f.add_argument("--out", required=True)
    f.add_argument("--approval-text-file", required=True, help="사람 승인 원문(UTF-8 파일)")
    f.add_argument("--approval-ref", required=True)
    c = sub.add_parser("compose")
    c.add_argument("--freeze", required=True)
    c.add_argument("--freeze-sha", required=True)
    c.add_argument("--manifest", required=True)
    c.add_argument("--union-dir", required=True)
    c.add_argument("--aihub242-dir", required=True)
    c.add_argument("--out", required=True)
    args = parser.parse_args(argv)
    ledger = Ledger(args.ledger)
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    rules, rules_sha = info["rules"], info["rules_sha"]
    if args.cmd == "extract":
        doc = run_extract(args.zips_dir, args.out, rules, rules_sha, ledger, args.run_id, args.workers,
                          existing_classes=args.existing_classes)
        print(json.dumps({k: doc[k] for k in ("rows", "errors", "codes", "per_folder")}, ensure_ascii=False))
    elif args.cmd == "build":
        doc = run_build({"rows": args.rows, "v2_freeze": args.v2_freeze, "v2_manifest": args.v2_manifest,
                         "union_fingerprints": args.union_fingerprints, "d5": args.d5},
                        {"rows": args.rows_sha, "v2_freeze": args.v2_freeze_sha}, args.out, rules, rules_sha, ledger, args.run_id)
        print(json.dumps({k: doc[k] for k in ("new_classes", "excluded_reasons", "excluded_images", "below_min",
                                              "manifest_sha256")}, ensure_ascii=False))
    elif args.cmd == "freeze":
        text = Path(args.approval_text_file).read_text(encoding="utf-8")
        rec = freeze(args.manifest, args.block_result, args.out, args.v2_freeze, rules, rules_sha, ledger, text,
                     args.approval_ref, args.run_id)
        print(json.dumps({k: rec[k] for k in ("manifest_sha256", "block_result_sha256", "new_classes", "images")},
                         ensure_ascii=False))
    else:
        doc = run_compose(args.freeze, args.freeze_sha, args.manifest, args.union_dir, args.aihub242_dir, args.out,
                          rules_sha, ledger, args.run_id)
        print(json.dumps({k: doc[k] for k in ("rows", "counts", "new_codes", "files")}, ensure_ascii=False))


if __name__ == "__main__":
    sys.exit(run_cli(main))
