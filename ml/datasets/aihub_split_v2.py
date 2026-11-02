"""누수 없는 학습 분할 v2(`aihub-union-split-v2`)를 만들고 동결한다(S15P31E101-432 플랜 2.2~2.5).

기존 `split.json`은 바꾸지 않는다. 입력 SHA는 `--pins`의 값과 대조하고, 다르면 코드 4로 거부한다.
지문 파일은 원장의 `fp_recompute` 합본 행 출력이고 Pillow가 규칙 핀과 같아야 한다.

    build   묶음 계산 → 지문 오류·코드 충돌 제외 → 묶음 안 동일 사본 정리 → train 풀과 평가 풀 O 나누기
            → O 격리(예전 격리 ∪ 새 지문 근접) → O의 val·test 반분 → 깨끗한 공통 test의 진단·게이트 절반.
            출력은 차단기 입력 형식의 후보 manifest와 통계, 제외·W03 대기열·정리 멤버 목록이다.
    freeze  원장에서 `split_build` → 차단 1회차 → 2회차(제거 수 0) 사슬을 확인하고, 동결 대상에서 T20·T21 불변식과
            S1 중단 조건을 다시 본 뒤 동결 기록을 쓴다. 입력과 생성기는 `split_build` 행에서 가져온다.
            사람 승인 원문이 필요하다.

규칙(플랜 2.2·2.3, 7장 Q-432-1~11 결정):

- 노드는 (source, set_id)다. 74번은 세트 id, 71564번은 접시 id다. 간선은 원본 SHA 동일, 정방향 픽셀 동일,
  예전 `exact_groups.json`의 그룹이다. 근접 후보는 묶음을 합치지 않는다.
- 묶음 ID는 멤버 노드 중 최소 (source, set_id)를 `source|set_id`로 쓴 값이다.
- 구 train·val 멤버가 하나라도 있으면 v2 train이다. 멤버 전체가 구 test인 묶음만 평가 풀 O다.
- O 안의 근접 쌍은 묶음을 합치지 않고 배정 그룹으로만 묶어 같은 분할에 둔다(Q-432-5).
- 격리·충돌·오류 묶음은 v2 어디에도 넣지 않는다(Q-432-6·7·9).
- 예전 격리 행과 예전 동일 그룹의 멤버는 모두 `(source, stem)`으로 멤버에 대응해야 한다. 하나라도 없으면 거부한다.

`ml/`에서 `python datasets/aihub_split_v2.py`나 `python -m datasets.aihub_split_v2`로 실행한다.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))  # ml/ — guard 패키지
sys.path.insert(0, str(Path(__file__).resolve().parent))  # ml/datasets — `-m datasets.aihub_split_v2` 실행에서도 찾는다

import aihub_fingerprints as fpmod
from guard import blocklist
from guard import rules as rules_mod
from guard.exit_codes import (
    BLOCK_RESIDUAL,
    INPUT_PIN_MISMATCH,
    INPUT_REJECTED,
    GuardError,
    run_cli,
)
from guard.ledger import Ledger
from guard.paths import reject_sealed
from guard.rules import sha256_bytes, sha256_file

JIRA = "S15P31E101-432"
SPLIT_VERSION = "aihub-union-split-v2"
PIN_KEYS = ("fingerprints", "labels_csv", "split_json", "exact_groups", "quarantine")
EVAL_SPLITS = ("val", "test")
REPORT_CLASS_MIN = 15  # 클래스별 val·test 장수 보고 기준(중단 조건이 아니다, Q-432-1)
CLASS_DROP_MIN = 15  # 게이트 절반에서 클래스 하락 목록에 넣을 최소 장수
NEW_CLASS_RATIOS = (("train", 0.8), ("val", 0.1), ("test", 0.1))


def sha1_key(text: str) -> str:
    return hashlib.sha1(text.encode("utf-8")).hexdigest()


class UnionFind:
    def __init__(self) -> None:
        self.parent: dict = {}

    def find(self, x):
        self.parent.setdefault(x, x)
        while self.parent[x] != x:
            self.parent[x] = self.parent[self.parent[x]]
            x = self.parent[x]
        return x

    def union(self, a, b) -> None:
        ra, rb = self.find(a), self.find(b)
        if ra != rb:
            self.parent[max(ra, rb)] = min(ra, rb)


# ----------------------------------------------------------------------------- 입력


def check_pins(paths: dict, pins: dict) -> dict:
    """입력 파일 SHA를 고정값과 대조한다. 하나라도 다르면 코드 4."""
    missing = [k for k in PIN_KEYS if not pins.get(k)]
    if missing:
        raise GuardError(INPUT_REJECTED, f"입력 핀이 비어 있다: {missing}")
    actual = {}
    for key in PIN_KEYS:
        reject_sealed(paths[key])
        actual[key] = sha256_file(paths[key])
        if actual[key] != pins[key]:
            raise GuardError(INPUT_PIN_MISMATCH, f"{key} SHA {actual[key]}가 고정값 {pins[key]}와 다르다")
    return actual


def load_members(paths: dict, pins: dict) -> list[dict]:
    """labels.csv 행에 새 지문을 붙인 멤버 목록. `(source, stem)` 순이다."""
    rows = fpmod.load_label_rows(Path(paths["labels_csv"]).parent, pins["labels_csv"], pins["split_json"])
    fps = {(r["source"], r["stem"]): r for r in fpmod.read_jsonl(paths["fingerprints"])}
    if len(fps) != len(rows) or any((r["source"], r["stem"]) not in fps for r in rows):
        raise GuardError(INPUT_REJECTED, "지문 행과 labels.csv 행이 일대일로 대응하지 않는다")
    members = []
    for r in rows:
        f = fps[(r["source"], r["stem"])]
        if (f["set_id"], f["split"], f["code"]) != (r["set_id"], r["split"], r["code"]):
            raise GuardError(INPUT_REJECTED, f"지문 행의 set_id·split·code가 labels.csv와 다르다: {r['stem']}")
        members.append({"source": r["source"], "stem": blocklist.normalize_stem(r["stem"]), "unit_id": r["set_id"],
                        "code": r["code"], "old_split": r["split"], "raw_path": fpmod.to_posix(r["raw_path"]),
                        "work_path": fpmod.to_posix(r["work_path"]), "sha256": f["sha256"],
                        "upright_rgb_sha256": f["upright_rgb_sha256"], "dhash": f["dhash"], "error": f["error"]})
    return members


def quarantined_keys(path) -> set[tuple[str, str]]:
    """예전 격리 행의 (source, stem). stem은 멤버와 같은 규칙(NFC, 확장자 금지)으로 맞춘다."""
    keys = set()
    for r in fpmod.read_jsonl(path):
        if r.get("review_state") == "quarantined":
            keys.add((r["source"], blocklist.normalize_stem(r["stem"], "격리 stem")))
    return keys


def check_fingerprint_origin(ledger: Ledger, pins: dict, rules: dict) -> dict:
    """지문 파일이 같은 labels·split으로 계산한 `fp_recompute` 합본 출력이고 Pillow가 규칙 핀과 같은지 본다. 아니면 코드 4."""
    pin = rules_mod.require(rules, "fingerprint", "pillow_pin")
    rows = [r for r in ledger.rows() if r["stage"] == "fp_recompute" and r.get("exit_code") == 0
            and r.get("output_sha") == pins["fingerprints"]
            and str(r.get("output_path", "")).endswith("union_fingerprints_seal_v1.jsonl")]
    if not rows:
        raise GuardError(INPUT_PIN_MISMATCH, "원장에 이 지문 파일을 쓴 fp_recompute 합본 행이 없다")
    inputs = rows[-1].get("inputs") or {}
    if inputs.get("pillow") != pin:
        raise GuardError(INPUT_PIN_MISMATCH, f"지문을 계산한 Pillow {inputs.get('pillow')}가 규칙 핀 {pin}과 다르다")
    if (inputs.get("labels_csv"), inputs.get("split_json")) != (pins["labels_csv"], pins["split_json"]):
        raise GuardError(INPUT_PIN_MISMATCH, "지문을 계산한 labels.csv·split.json SHA가 지금 핀과 다르다")
    return rows[-1]


# ----------------------------------------------------------------------------- 묶음과 배정


def group_nodes(members: list[dict], exact_groups: list[dict]) -> list[list[tuple[str, str]]]:
    """예전 동일 그룹을 노드 목록으로 바꾼다. 멤버는 `diff`와 같이 (source, stem)으로 찾고, set_id가 다르거나
    멤버에 없는 노드가 있으면 코드 2로 거부한다. 간선이 조용히 빠지면 같은 사진이 분할 사이로 갈라진다."""
    unit = {(m["source"], m["stem"]): m["unit_id"] for m in members}
    out, missing = [], []
    for g in exact_groups:
        nodes = []
        for x in g["members"]:
            key = (x["source"], blocklist.normalize_stem(x["stem"], "그룹 stem"))
            if unit.get(key) != x["set_id"]:
                missing.append(key)
                continue
            nodes.append((x["source"], x["set_id"]))
        out.append(nodes)
    if missing:
        raise GuardError(INPUT_REJECTED, f"예전 동일 그룹 멤버 {len(missing)}개가 labels.csv 멤버와 맞지 않는다: {missing[:3]}")
    return out


def make_bundles(members: list[dict], exact_groups: list[dict]) -> dict[str, list[int]]:
    """확정 간선으로 노드를 이어 묶음 ID → 멤버 번호 목록을 만든다."""
    uf = UnionFind()
    for m in members:
        uf.find((m["source"], m["unit_id"]))
    for key in ("sha256", "upright_rgb_sha256"):
        first: dict = {}
        for m in members:
            if m[key]:
                node = (m["source"], m["unit_id"])
                if m[key] in first:
                    uf.union(first[m[key]], node)
                else:
                    first[m[key]] = node
    for nodes in group_nodes(members, exact_groups):
        for node in nodes[1:]:
            uf.union(nodes[0], node)
    bundles: dict = defaultdict(list)
    for i, m in enumerate(members):
        root = uf.find((m["source"], m["unit_id"]))  # 루트는 최소 노드다(UnionFind.union)
        bundles["|".join(root)].append(i)
    return dict(bundles)


def dedupe(members: list[dict], idx: list[int]) -> tuple[list[int], list[tuple[int, int]]]:
    """묶음 안에서 원본 SHA나 정방향 픽셀 SHA가 같은 멤버는 stem이 가장 작은 한 장만 남긴다."""
    keep, dropped, seen = [], [], {}
    for i in sorted(idx, key=lambda i: (members[i]["stem"], members[i]["source"])):
        m = members[i]
        first = seen.get(("s", m["sha256"])) if m["sha256"] else None
        if first is None and m["upright_rgb_sha256"]:
            first = seen.get(("p", m["upright_rgb_sha256"]))
        if first is not None:
            dropped.append((i, first))
            continue
        keep.append(i)
        seen[("s", m["sha256"])] = i
        if m["upright_rgb_sha256"]:
            seen.setdefault(("p", m["upright_rgb_sha256"]), i)
    return keep, dropped


def assign_halves(groups: dict[str, list[str]], group_class: dict[str, str], prefix: str, names: tuple[str, str]) -> dict:
    """클래스별로 `sha1(prefix + 그룹 키)` 순으로 늘어놓아 짝수 순번은 names[0], 홀수 순번은 names[1]이다."""
    by_class: dict = defaultdict(list)
    for key in groups:
        by_class[group_class[key]].append(key)
    out = {}
    for keys in by_class.values():
        for n, key in enumerate(sorted(keys, key=lambda k: (sha1_key(prefix + k), k))):
            out[key] = names[n % 2]
    return out


def assign_new_classes(bundles: list[tuple[str, str, int]]) -> tuple[dict[str, str], dict]:
    """구 배정이 없는 신규 클래스 묶음(묶음 ID, 클래스, 장수)을 클래스별 80/10/10으로 나눈다(플랜 2.3의 7).

    묶음 수 기준으로 자르고, 장수 기준 비율과 목표의 차이를 편차로 돌려준다.
    """
    by_class: dict = defaultdict(list)
    for bid, code, n in bundles:
        by_class[code].append((bid, n))
    split, deviation = {}, {}
    for code, items in sorted(by_class.items()):
        items.sort(key=lambda x: (sha1_key(x[0]), x[0]))
        n = len(items)
        cuts = [int(n * NEW_CLASS_RATIOS[0][1] + 0.5)]
        cuts.append(cuts[0] + int(n * NEW_CLASS_RATIOS[1][1] + 0.5))
        images = Counter()
        for k, (bid, size) in enumerate(items):
            name = "train" if k < cuts[0] else "val" if k < cuts[1] else "test"
            split[bid] = name
            images[name] += size
        total = sum(images.values()) or 1
        deviation[code] = {name: round(images[name] / total - target, 4) for name, target in NEW_CLASS_RATIOS}
    return split, deviation


def build(members: list[dict], exact_groups: list[dict], quarantine: set[tuple[str, str]], rules: dict) -> dict:
    """후보 manifest와 부산물을 만든다. 파일은 쓰지 않는다."""
    max_d = int(rules_mod.require(rules, "fingerprint", "dhash_max_distance"))
    chunks = rules_mod.require(rules, "fingerprint", "dhash_index_chunks")
    unmatched = quarantine - {(m["source"], m["stem"]) for m in members}
    if unmatched:
        raise GuardError(INPUT_REJECTED, f"예전 격리 {len(unmatched)}장이 labels.csv 멤버와 맞지 않는다(키 표기 확인): "
                                         f"{sorted(unmatched)[:3]}")
    bundles = make_bundles(members, exact_groups)
    excluded: dict[str, set[str]] = defaultdict(set)
    w03, dropped_rows = [], []
    kept: dict[str, list[int]] = {}
    for bid, idx in sorted(bundles.items()):
        if any(members[i]["error"] for i in idx):
            excluded[bid].add("fingerprint_error")
        codes = {members[i]["code"] for i in idx}
        if len(codes) > 1:
            excluded[bid].add("code_conflict")
            w03.append({"bundle_id": bid, "codes": sorted(codes),
                        "members": [{"source": members[i]["source"], "stem": members[i]["stem"], "code": members[i]["code"]}
                                    for i in sorted(idx, key=lambda i: members[i]["stem"])]})
        if bid in excluded:
            continue
        keep, dropped = dedupe(members, idx)
        kept[bid] = keep
        dropped_rows += [{"bundle_id": bid, "source": members[i]["source"], "stem": members[i]["stem"],
                          "reason": f"duplicate_of:{members[j]['stem']}"} for i, j in dropped]

    # 평가 풀 O: 멤버 전체가 구 test인 묶음. 판정은 정리 전 멤버 전체로 한다.
    pool_o = {bid for bid in kept if all(members[i]["old_split"] == "test" for i in bundles[bid])}
    o_ids = [(i, int(members[i]["dhash"], 16)) for bid in sorted(pool_o) for i in bundles[bid]]
    o_set = {i for i, _ in o_ids}
    outside = [(i, int(m["dhash"], 16)) for i, m in enumerate(members) if i not in o_set and m["dhash"]]
    bundle_of = {i: bid for bid, idx in bundles.items() for i in idx}
    near_out = fpmod.near_pairs(o_ids, outside, max_d, chunks)
    for bid in sorted(pool_o):
        if any((members[i]["source"], members[i]["stem"]) in quarantine for i in bundles[bid]):
            excluded[bid].add("old_quarantine")
    for i, _ in near_out:
        excluded[bundle_of[i]].add("near_outside_eval_pool")
    pool_o = {bid for bid in pool_o if bid not in excluded}

    # O 안의 근접 쌍으로 배정 그룹을 만든다(묶음은 합치지 않는다).
    uf = UnionFind()
    for bid in pool_o:
        uf.find(bid)
    o_live = [(i, h) for i, h in o_ids if bundle_of[i] in pool_o]
    for i, j in fpmod.near_pairs(o_live, o_live, max_d, chunks):
        uf.union(bundle_of[i], bundle_of[j])
    groups: dict = defaultdict(list)
    for bid in sorted(pool_o):
        groups[uf.find(bid)].append(bid)
    code_of = {bid: members[kept[bid][0]]["code"] for bid in kept}
    group_class = {key: code_of[key] for key in groups}
    split_of_group = assign_halves(groups, group_class, "", EVAL_SPLITS)
    test_74 = {key: bids for key, bids in groups.items() if split_of_group[key] == "test"
               and any(members[i]["source"] == "aihub74" for b in bids for i in kept[b])}
    half_of_group = assign_halves(test_74, group_class, "half|", ("diagnosis", "gate"))

    out_bundles = []
    for bid in sorted(kept):
        if bid in excluded:
            continue
        doc = {"bundle_id": bid, "code": code_of[bid], "split": "train"}
        if bid in pool_o:
            key = uf.find(bid)
            doc["split"] = split_of_group[key]
            if key in half_of_group and any(members[i]["source"] == "aihub74" for i in kept[bid]):
                doc["eval_half"] = half_of_group[key]
        doc["members"] = [{k: members[i][k] for k in ("stem", "source", "unit_id", "code", "raw_path", "work_path",
                                                      "sha256", "upright_rgb_sha256", "dhash")} for i in kept[bid]]
        out_bundles.append(doc)
    excluded_rows = [{"bundle_id": bid, "reasons": sorted(rs), "eval_pool": all(
        members[i]["old_split"] == "test" for i in bundles[bid]),
        "members": sorted(members[i]["stem"] for i in bundles[bid])} for bid, rs in sorted(excluded.items())]
    return {"bundles": out_bundles, "excluded": excluded_rows, "w03": w03, "dropped": dropped_rows,
            "near_outside_pairs": len(near_out), "eval_groups": len(groups), "members": members,
            "quarantine_matched": len(quarantine), "exact_groups_applied": len(exact_groups),
            "exact_group_nodes": sum(len(g["members"]) for g in exact_groups)}


def stats(result: dict) -> dict:
    members = result["members"]
    in_manifest = {(m["source"], m["stem"]): b for b in result["bundles"] for m in b["members"]}
    splits = {s: {"bundles": 0, "images": Counter()} for s in ("train", "val", "test")}
    per_class: dict = defaultdict(Counter)
    halves = Counter()
    gate_class = Counter()
    for b in result["bundles"]:
        splits[b["split"]]["bundles"] += 1
        for m in b["members"]:
            splits[b["split"]]["images"][m["source"]] += 1
            per_class[m["code"]][b["split"]] += 1
            if b["split"] == "test" and m["source"] == "aihub74" and "eval_half" in b:
                halves[b["eval_half"]] += 1
                if b["eval_half"] == "gate":
                    gate_class[m["code"]] += 1
    old_test = [(m["source"], m["stem"]) for m in members if m["old_split"] == "test"]
    out_of_eval = [k for k in old_test if k not in in_manifest or in_manifest[k]["split"] not in EVAL_SPLITS]
    reasons = Counter(r for e in result["excluded"] for r in e["reasons"])
    existing = {m["code"] for m in members if m["source"] == "aihub74"}
    return {
        "split_version": SPLIT_VERSION,
        "splits": {s: {"bundles": v["bundles"], "images": sum(v["images"].values()), "by_source": dict(sorted(v["images"].items()))}
                   for s, v in splits.items()},
        "excluded_bundles_by_reason": dict(sorted(reasons.items())),
        "excluded_images": sum(len(e["members"]) for e in result["excluded"]),
        "w03_queue_bundles": len(result["w03"]),
        "dropped_duplicates": len(result["dropped"]),
        "near_outside_eval_pairs": result["near_outside_pairs"],
        "eval_assignment_groups": result["eval_groups"],
        "old_quarantine_matched": result["quarantine_matched"],
        "old_exact_groups_applied": result["exact_groups_applied"],
        "old_exact_group_nodes": result["exact_group_nodes"],
        "old_test_images": len(old_test),
        "old_test_not_in_v2_eval": len(out_of_eval),
        "old_test_not_in_v2_eval_expected_from_old_evidence": 8533,
        "clean_common_test": {"diagnosis": halves["diagnosis"], "gate": halves["gate"],
                              "existing_classes": len(existing),
                              "existing_classes_in_gate": sum(1 for c in existing if gate_class[c]),
                              "existing_classes_drop_list_eligible": sum(1 for c in existing if gate_class[c] >= CLASS_DROP_MIN)},
        "classes": len(per_class),
        "classes_val_or_test_below_report_min": sum(
            1 for c in per_class.values() if c["val"] < REPORT_CLASS_MIN or c["test"] < REPORT_CLASS_MIN),
        "report_class_min": REPORT_CLASS_MIN,
        "per_class": {c: {s: v[s] for s in ("train", "val", "test")} for c, v in sorted(per_class.items())},
    }


def jsonl_bytes(rows: list[dict]) -> bytes:
    return b"".join(fpmod.encode_row(r) for r in rows)


def code_info() -> dict:
    return fpmod.code_info(__file__)


def run_build(paths: dict, pins: dict, out_dir, rules: dict, rules_sha: str, ledger: Ledger, run_id: str) -> dict:
    out_dir = Path(out_dir)
    reject_sealed(out_dir)
    names = ("split_v2_candidate.json", "split_v2_stats.json", "excluded_bundles.jsonl", "w03_review_queue.jsonl",
             "dropped_members.jsonl")
    for name in names:
        if (out_dir / name).exists():
            raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {out_dir / name}")
    actual = check_pins(paths, pins)
    check_fingerprint_origin(ledger, actual, rules)
    members = load_members(paths, pins)
    exact = json.loads(Path(paths["exact_groups"]).read_text(encoding="utf-8"))
    result = build(members, exact, quarantined_keys(paths["quarantine"]), rules)
    manifest = blocklist.canonical({"bundles": result["bundles"]})
    doc = stats(result)
    doc.update(inputs=actual, rules_sha256=rules_sha, generator=code_info(), manifest_sha256=sha256_bytes(manifest))
    stats_bytes = (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")
    outputs = [(out_dir / names[0], manifest), (out_dir / names[1], stats_bytes),
               (out_dir / names[2], jsonl_bytes(result["excluded"])), (out_dir / names[3], jsonl_bytes(result["w03"])),
               (out_dir / names[4], jsonl_bytes(result["dropped"]))]
    # 동결은 이 행의 inputs(핀과 생성기)를 동결 기록에 옮긴다.
    blocklist.write_outputs(outputs, ledger, {
        "run_id": run_id, "jira": JIRA, "stage": "split_build", "rules_sha": rules_sha,
        "inputs": {**actual, "generator": doc["generator"]},
        "manifest_sha": doc["manifest_sha256"], "output_path": fpmod.to_posix(str(out_dir / names[0])),
        "output_sha": sha256_bytes(stats_bytes), "code_commit": doc["generator"]["commit"], "exit_code": 0,
        "note": json.dumps({**{s: v["images"] for s, v in doc["splits"].items()},
                            "old_quarantine_matched": doc["old_quarantine_matched"],
                            "old_exact_groups_applied": doc["old_exact_groups_applied"]})})
    return doc


# ----------------------------------------------------------------------------- 동결


def s1_check(bundles: list[dict], rules: dict) -> dict:
    """S1 중단 조건(Q-432-1 A): v2 val 총량과 깨끗한 공통 test 두 절반의 하한. 미달이면 코드 2로 멈춘다."""
    min_val = int(rules_mod.require(rules, "stops", "S1", "min_val_images"))
    min_half = int(rules_mod.require(rules, "stops", "S1", "min_clean_half_images"))
    val = sum(len(b["members"]) for b in bundles if b["split"] == "val")
    halves = Counter()
    for b in bundles:
        if b["split"] == "test" and "eval_half" in b:
            halves[b["eval_half"]] += sum(1 for m in b["members"] if m["source"] == "aihub74")
    got = {"val_images": val, "diagnosis_images": halves["diagnosis"], "gate_images": halves["gate"]}
    short = [k for k, v in got.items() if v < (min_val if k == "val_images" else min_half)]
    if short:
        raise GuardError(INPUT_REJECTED, f"S1 중단: 하한 미달 {short} {got} (val {min_val}, 절반 {min_half})")
    return got


def build_chain(rows: list[dict], manifest_sha: str, block_sha: str, rules_sha: str) -> dict:
    """원장에서 `split_build`(후보) → `block_check` 1회차(후보 → 동결 대상) → 2회차(동결 대상, 제거 0) 사슬을 찾아
    그 `split_build` 행을 돌려준다. 손으로 만든 manifest는 1회차 입력이 생성기 출력이 아니라서 걸린다."""
    ok = [r for r in rows if r.get("exit_code") == 0 and r.get("rules_sha") == rules_sha]
    second = [r for r in ok if r["stage"] == "block_check" and r.get("manifest_sha") == manifest_sha
              and r.get("block_result_sha") == block_sha and r.get("removed_count") == 0]
    if not second:
        raise GuardError(INPUT_PIN_MISMATCH, "원장에 이 manifest의 통과한 차단 검사 행이 없다")
    builds = {r["manifest_sha"]: r for r in ok if r["stage"] == "split_build" and r.get("manifest_sha")}
    first = [r for r in ok if r["stage"] == "block_check" and r.get("filtered_manifest_sha") == manifest_sha
             and r.get("manifest_sha") in builds]
    if not first:
        raise GuardError(INPUT_PIN_MISMATCH, "이 manifest는 split_build 후보를 차단기 1회차에 넣어 나온 결과가 아니다")
    return builds[first[-1]["manifest_sha"]]


def check_invariants(bundles: list[dict], label_rows: list[dict]) -> None:
    """동결 대상에서 T20·T21을 다시 본다. v2 val·test 멤버는 모두 구 test이고, 평가 멤버의 원본 SHA는 train에 없다."""
    old = {(r["source"], blocklist.normalize_stem(r["stem"])): r["split"] for r in label_rows}
    train_sha = {m["sha256"] for b in bundles if b["split"] == "train" for m in b["members"]}
    for b in bundles:
        for m in b["members"]:
            key = (m["source"], m["stem"])
            if key not in old:
                raise GuardError(INPUT_REJECTED, f"동결 대상 멤버가 labels.csv에 없다: {key}")
            if b["split"] in EVAL_SPLITS and (old[key] != "test" or m["sha256"] in train_sha):
                raise GuardError(INPUT_REJECTED, f"평가 묶음 {b['bundle_id']}에 구 {old[key]} 사진이나 train과 같은 사진이 있다")


def freeze(manifest_path, block_result_path, out_record, dataset, rules: dict, rules_sha: str, ledger: Ledger,
           approval_text: str, approval_ref: str, run_id: str) -> dict:
    """원장 사슬, 2회차 결과(제거 수 0), 불변식, S1을 확인하고 동결 기록을 쓴다. `gpu_launch.check_frozen`과 같은 키를 쓴다."""
    reject_sealed(manifest_path, block_result_path, out_record, ledger.path)
    if not (approval_text or "").strip() or not (approval_ref or "").strip():
        raise GuardError(INPUT_REJECTED, "동결에는 사람 승인 원문과 그 위치가 필요하다")
    if Path(out_record).exists():
        raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {out_record}")
    manifest_sha = sha256_file(manifest_path)
    block_sha = sha256_file(block_result_path)
    result = json.loads(Path(block_result_path).read_text(encoding="utf-8"))
    if result.get("manifest_sha256") != manifest_sha or result.get("filtered_manifest_sha256") != manifest_sha:
        raise GuardError(INPUT_PIN_MISMATCH, "차단 결과가 이 manifest의 2회차 검사가 아니다")
    if result.get("rules_sha256") != rules_sha:
        raise GuardError(INPUT_PIN_MISMATCH, f"차단 결과의 규칙 SHA가 현재 규칙 {rules_sha}와 다르다. 다시 검사한다")
    if result.get("removed_count") != 0 or result.get("residual") != 0:
        raise GuardError(BLOCK_RESIDUAL, f"2회차 제거 수가 0이 아니다: {result.get('removed_count')}")
    built = build_chain(ledger.rows(), manifest_sha, block_sha, rules_sha)
    inputs = built.get("inputs") or {}
    pins = {k: inputs.get(k) for k in PIN_KEYS}
    bundles = blocklist.validate_bundles(json.loads(Path(manifest_path).read_text(encoding="utf-8")))
    check_invariants(bundles, fpmod.load_label_rows(Path(dataset), pins["labels_csv"], pins["split_json"]))
    counts = s1_check(bundles, rules)
    record = {"split_version": SPLIT_VERSION, "manifest_sha256": manifest_sha, "block_result_sha256": block_sha,
              "rules_sha256": rules_sha, "generator": inputs.get("generator"), "inputs": pins, "counts": counts,
              "bundles": len(bundles), "images": sum(len(b["members"]) for b in bundles),
              "approval_ref": approval_ref}
    data = (json.dumps(record, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")
    blocklist.write_outputs([(Path(out_record), data)], ledger, {
        "run_id": run_id, "jira": JIRA, "stage": "split_freeze", "rules_sha": rules_sha, "manifest_sha": manifest_sha,
        "block_result_sha": block_sha, "output_path": fpmod.to_posix(str(out_record)), "output_sha": sha256_bytes(data),
        "approval_text": approval_text, "approval_ref": approval_ref, "exit_code": 0})
    return record


def read_pins(path) -> dict:
    reject_sealed(path)
    try:
        return json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise GuardError(INPUT_REJECTED, f"입력 핀 파일을 읽지 못했다: {e}") from e


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    parser.add_argument("--ledger", required=True)
    parser.add_argument("--run-id", required=True)
    sub = parser.add_subparsers(dest="cmd", required=True)
    b = sub.add_parser("build")
    b.add_argument("--pins", required=True, help=f"입력 SHA JSON. 키: {', '.join(PIN_KEYS)}")
    b.add_argument("--fingerprints", required=True, help="union_fingerprints_seal_v1.jsonl")
    b.add_argument("--dataset", required=True, help="aihub-union-build-v1 경로(labels.csv·split.json)")
    b.add_argument("--exact-groups", required=True)
    b.add_argument("--quarantine", required=True)
    b.add_argument("--out", required=True)
    f = sub.add_parser("freeze")
    f.add_argument("--manifest", required=True, help="차단기 1회차가 쓴 제거 뒤 manifest")
    f.add_argument("--block-result", required=True, help="그 manifest의 차단기 2회차 결과")
    f.add_argument("--dataset", required=True, help="aihub-union-build-v1 경로. split_build 핀과 대조하고 불변식을 본다")
    f.add_argument("--out", required=True, help="동결 기록 JSON")
    f.add_argument("--approval-text-file", required=True, help="사람 승인 원문(UTF-8 파일, 한글 인자 깨짐 방지)")
    f.add_argument("--approval-ref", required=True)
    args = parser.parse_args(argv)
    ledger = Ledger(args.ledger)
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    if args.cmd == "build":
        pins = read_pins(args.pins)
        paths = {"fingerprints": args.fingerprints, "labels_csv": str(Path(args.dataset) / "labels.csv"),
                 "split_json": str(Path(args.dataset) / "split.json"), "exact_groups": args.exact_groups,
                 "quarantine": args.quarantine}
        doc = run_build(paths, pins, args.out, info["rules"], info["rules_sha"], ledger, args.run_id)
        print(json.dumps({k: doc[k] for k in ("splits", "excluded_bundles_by_reason", "old_test_not_in_v2_eval",
                                              "clean_common_test", "manifest_sha256")}, ensure_ascii=False))
    else:
        text = Path(args.approval_text_file).read_text(encoding="utf-8").strip()
        record = freeze(args.manifest, args.block_result, args.out, args.dataset, info["rules"], info["rules_sha"], ledger,
                        text, args.approval_ref, args.run_id)
        print(json.dumps({k: record[k] for k in ("manifest_sha256", "block_result_sha256", "counts")}, ensure_ascii=False))


if __name__ == "__main__":
    sys.exit(run_cli(main))
