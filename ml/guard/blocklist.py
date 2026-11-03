"""학습 후보 차단기(S15P31E101-428 플랜 2.5). 사진 파일은 열지 않고 지문만 비교한다.

입력은 학습 후보 manifest, 개발 차단 지문, D6 지문 추출본, 알려진 근접 목록(resolution 파일과 crosscheck 두 파일)이다.
차단 입력의 SHA는 모두 규칙 파일 값과 대조한다(다르면 코드 4, 슬롯이 비었으면 코드 2). 판정은 동일 SHA256, 정방향 픽셀 동일,
dHash 거리 임계 이하, 알려진 근접 stem이다. 걸린 멤버가 있는 묶음 전체를 제거하고, 제거 뒤 남은 후보를 색인 없이 전수로
다시 검사한다. 1건 이상 남으면 코드 5이고 출력을 만들지 않는다.

출력은 둘이다. 차단 결과(`--out`)와 걸린 묶음을 뺀 manifest(`--out-manifest`)다. 원장 행에는 입력 manifest SHA와
제거 뒤 manifest SHA, 차단기 코드 커밋을 함께 적는다. 학습은 제거 뒤 manifest로만 하고, GPU 실행기는 그 manifest를 다시 넣어
제거 수 0으로 통과한 행만 인정한다(U1). 원장 사슬이 끊겼거나 원장 추가가 실패하면 출력을 남기지 않는다(U9).

후보 manifest 형식(JSON):
    {"bundles": [{"bundle_id": "...", "members": [{"stem": "원천 ID", "sha256": "...", "upright_rgb_sha256": "..." | null,
                                                   "dhash": "16hex"}]}]}

`stem`은 원천 파일 이름에서 확장자를 뺀 이름이다. 차단기는 NFC로 맞추고, 확장자(.jpg·.jpeg·.png·.json)나 `|`·`/`·`\\`가
있거나 앞뒤 공백이 있으면 코드 2로 거부한다(U4).

알려진 근접(보수안, 플랜 2.5): 사용자가 "겹치지 않음"으로 판정한 153묶음(`d6_review_resolution_20261030.json`)은
봉인 대조 산출물 `d6_crosscheck.json`·`d6b_crosscheck.json`의 `D1` 계열 근접 기록으로 만들었다. 차단기는 두 파일의
`hits[].ref`(`stem|split`)에서 stem을 모아, stem이 같은 멤버가 있는 묶음을 지문 거리와 무관하게 사유 `known_near`로 뺀다.
resolution 항목 ID `A-<16hex>`(D6 사진 SHA256 앞 16자리)에 해당하는 D6 지문에 걸리는 묶음에도 같은 사유를 붙인다.
crosscheck 파일의 D6 쪽 필드(`d6_image`)는 쓰지 않는다. 결과와 원장에는 stem이 일치한 멤버 수(`known_near_matched`)를 남긴다.

    python -m guard.blocklist --manifest <후보.json> --dev <dev_block.json> --d6 <d6_fingerprints.json> \\
        --known-near <d6_review_resolution.json> --crosscheck <d6_crosscheck.json> --crosscheck <d6b_crosscheck.json> \\
        --out <결과.json> --out-manifest <제거 뒤 manifest.json> [--rules ...] [--ledger ...] [--run-id ...]
"""

from __future__ import annotations

import argparse
import json
import sys
import unicodedata
from collections import defaultdict
from contextlib import nullcontext
from dataclasses import dataclass, field
from pathlib import Path
from typing import Iterable

from guard import rules as rules_mod
from guard.exit_codes import BLOCK_RESIDUAL, INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError, run_cli
from guard.ledger import Ledger, code_commit
from guard.paths import reject_sealed
from guard.rules import sha256_bytes

HEX = frozenset("0123456789abcdef")
STEM_FORBIDDEN_SUFFIXES = (".jpg", ".jpeg", ".png", ".json")
STEM_FORBIDDEN_CHARS = frozenset("|/\\")


def make_chunks(n: int) -> tuple[tuple[int, int], ...]:
    """64비트를 n개 구간으로 고르게 나눈다. 거리 d 이하를 빠짐없이 찾으려면 n ≥ d + 1이어야 한다(비둘기집)."""
    sizes = [64 // n + (1 if i < 64 % n else 0) for i in range(n)]
    return tuple((sum(sizes[:i]), sizes[i]) for i in range(n))


def validate_chunks(chunks, max_distance: int) -> tuple[tuple[int, int], ...]:
    """색인 구간이 64비트를 빈틈없이 나누고, 구간 수가 거리 임계 + 1 이상인지 본다(U11). 아니면 코드 2."""
    try:
        parsed = tuple((int(start), int(bits)) for start, bits in chunks)
    except (TypeError, ValueError) as e:
        raise GuardError(INPUT_REJECTED, f"dhash_index_chunks 형식이 아니다: {chunks!r}") from e
    pos = 0
    for start, bits in parsed:
        if start != pos or bits <= 0:
            raise GuardError(INPUT_REJECTED, f"dhash_index_chunks가 64비트를 빈틈없이 나누지 않는다: {chunks!r}")
        pos += bits
    if pos != 64 or len(parsed) < max_distance + 1:
        raise GuardError(INPUT_REJECTED, f"dHash 거리 {max_distance}에는 64비트를 나눈 구간이 {max_distance + 1}개 이상 필요하다: {chunks!r}")
    return parsed


def normalize_stem(stem, what: str = "stem") -> str:
    """원천 ID 형식(확장자 없음, 구분자 없음, 앞뒤 공백 없음)을 검사하고 NFC로 돌려준다(U4)."""
    if not isinstance(stem, str) or not stem:
        raise GuardError(INPUT_REJECTED, f"{what}이 없다: {stem!r}")
    norm = unicodedata.normalize("NFC", stem)
    if (STEM_FORBIDDEN_CHARS & set(norm) or norm.lower().endswith(STEM_FORBIDDEN_SUFFIXES) or norm != norm.strip()):
        raise GuardError(INPUT_REJECTED, f"{what} 형식이 아니다(확장자·구분자·앞뒤 공백 금지): {stem!r}")
    return norm


@dataclass(frozen=True)
class Fp:
    sha256: str
    upright_rgb_sha256: str | None
    dhash: int
    source: str  # dev | d6


@dataclass
class BlockSet:
    fps: list[Fp]
    known_near_prefixes: frozenset[str] = frozenset()
    max_distance: int = 4
    known_near_stems: frozenset[str] = frozenset()
    chunks: tuple[tuple[int, int], ...] = ()
    _index: dict = field(default_factory=dict, repr=False)
    _by_sha: dict = field(default_factory=dict, repr=False)
    _by_px: dict = field(default_factory=dict, repr=False)

    def __post_init__(self) -> None:
        self.chunks = validate_chunks(self.chunks or make_chunks(self.max_distance + 1), self.max_distance)
        index: dict = defaultdict(set)
        for i, fp in enumerate(self.fps):
            for key in chunk_keys(fp.dhash, self.chunks):
                index[key].add(i)
            self._by_sha.setdefault(fp.sha256, set()).add(i)
            if fp.upright_rgb_sha256:
                self._by_px.setdefault(fp.upright_rgb_sha256, set()).add(i)
        self._index = dict(index)

    def candidates(self, member: dict) -> set[int]:
        """색인 후보. 거리 d 이하는 d + 1개 이상의 구간 중 하나가 반드시 같으므로(비둘기집) 빠짐없이 찾는다."""
        found: set[int] = set()
        for key in chunk_keys(int(member["dhash"], 16), self.chunks):
            found |= self._index.get(key, set())
        found |= self._by_sha.get(member["sha256"], set())
        if member.get("upright_rgb_sha256"):
            found |= self._by_px.get(member["upright_rgb_sha256"], set())
        return found

    def reasons(self, member: dict, ids: Iterable[int]) -> set[str]:
        out = {"known_near"} if member["stem"] in self.known_near_stems else set()
        h = int(member["dhash"], 16)
        for i in ids:
            fp = self.fps[i]
            if hit(member, fp, h, self.max_distance):
                out.add(fp.source)
                if fp.source == "d6" and fp.sha256[:16] in self.known_near_prefixes:
                    out.add("known_near")
        return out


def chunk_keys(h: int, chunks) -> list[tuple[int, int]]:
    return [(k, (h >> shift) & ((1 << bits) - 1)) for k, (shift, bits) in enumerate(chunks)]


def hit(member: dict, fp: Fp, h: int, max_distance: int) -> bool:
    px = member.get("upright_rgb_sha256")
    return (member["sha256"] == fp.sha256 or (px is not None and px == fp.upright_rgb_sha256)
            or (h ^ fp.dhash).bit_count() <= max_distance)


def find_hits(bundles: list[dict], blocks: BlockSet) -> dict[str, set[str]]:
    """색인으로 걸린 묶음과 사유를 찾는다."""
    removed: dict[str, set[str]] = {}
    for bundle in bundles:
        for member in bundle["members"]:
            reasons = blocks.reasons(member, blocks.candidates(member))
            if reasons:
                removed.setdefault(bundle["bundle_id"], set()).update(reasons)
    return removed


def recheck(bundles: list[dict], blocks: BlockSet) -> int:
    """색인 없이 전수 비교로 남은 충돌 수를 센다. 제거 단계와 다른 경로로 검사하기 위해서다."""
    residual = 0
    for bundle in bundles:
        for member in bundle["members"]:
            h = int(member["dhash"], 16)
            residual += sum(1 for fp in blocks.fps if hit(member, fp, h, blocks.max_distance))
            residual += member["stem"] in blocks.known_near_stems
    return residual


def apply_block(bundles: list[dict], blocks: BlockSet) -> tuple[dict, list[dict]]:
    """걸린 묶음 전체를 빼고 재검사한다. 잔여가 있으면 코드 5. (결과, 남은 묶음)을 돌려준다."""
    removed = find_hits(bundles, blocks)
    kept = [b for b in bundles if b["bundle_id"] not in removed]
    residual = recheck(kept, blocks)
    if residual:
        raise GuardError(BLOCK_RESIDUAL, f"제거 뒤 재검사에서 충돌 {residual}건이 남았다")
    matched = sum(1 for b in bundles for m in b["members"] if m["stem"] in blocks.known_near_stems)
    return {
        "removed_count": len(removed),
        "removed_bundles": [{"bundle_id": k, "reasons": sorted(v)} for k, v in sorted(removed.items())],
        "kept_bundles": len(kept),
        "known_near_matched": matched,
        "residual": 0,
    }, kept


def validate_bundles(manifest: dict) -> list[dict]:
    """후보 manifest를 검사하고, stem을 NFC로 맞춘 묶음 목록을 돌려준다."""
    bundles = manifest.get("bundles") if isinstance(manifest, dict) else None
    if not isinstance(bundles, list):
        raise GuardError(INPUT_REJECTED, "후보 manifest에 bundles 목록이 없다")
    seen, out = set(), []
    for b in bundles:
        if not isinstance(b, dict) or not isinstance(b.get("bundle_id"), str) or not isinstance(b.get("members"), list) or not b["members"]:
            raise GuardError(INPUT_REJECTED, "묶음마다 bundle_id와 비어 있지 않은 members가 있어야 한다")
        if b["bundle_id"] in seen:
            raise GuardError(INPUT_REJECTED, f"묶음 ID 중복: {b['bundle_id']}")
        seen.add(b["bundle_id"])
        members = []
        for m in b["members"]:
            _check_fp_fields(m, allow_null_px=True)
            members.append({**m, "stem": normalize_stem(m.get("stem"), "후보 멤버 stem")})
        out.append({**b, "members": members})
    return out


def _check_fp_fields(m: dict, allow_null_px: bool) -> None:
    ok = (isinstance(m, dict) and _hex(m.get("sha256"), 64) and _hex(m.get("dhash"), 16)
          and (_hex(m.get("upright_rgb_sha256"), 64) or (allow_null_px and m.get("upright_rgb_sha256") is None)))
    if not ok:
        raise GuardError(INPUT_REJECTED, f"지문 형식이 맞지 않는다: {m!r}"[:200])


def _hex(value, n: int) -> bool:
    return isinstance(value, str) and len(value) == n and set(value) <= HEX


def load_pinned(path: str | Path, expected_sha: str, what: str) -> dict:
    reject_sealed(path)
    data = Path(path).read_bytes()
    actual = sha256_bytes(data)
    if actual != expected_sha:
        raise GuardError(INPUT_PIN_MISMATCH, f"{what} SHA {actual}가 규칙 값 {expected_sha}와 다르다")
    try:
        return json.loads(data.decode("utf-8"))
    except ValueError as e:
        raise GuardError(INPUT_REJECTED, f"{what}를 읽지 못했다: {e}") from e


def fingerprints_of(doc: dict, source: str) -> list[Fp]:
    items = doc.get("fingerprints") if isinstance(doc, dict) else None
    if not isinstance(items, list):
        raise GuardError(INPUT_REJECTED, f"{source} 지문 파일에 fingerprints 목록이 없다")
    out = []
    for m in items:
        _check_fp_fields(m, allow_null_px=False)
        out.append(Fp(m["sha256"], m["upright_rgb_sha256"], int(m["dhash"], 16), source))
    return out


def known_near_prefixes(doc: dict) -> frozenset[str]:
    items = (doc.get("aihub") or {}).get("items") if isinstance(doc, dict) else None
    if not isinstance(items, dict):
        raise GuardError(INPUT_REJECTED, "알려진 근접 목록에 aihub.items가 없다")
    prefixes = set()
    for key in items:
        if not (isinstance(key, str) and key.startswith("A-") and _hex(key[2:], 16)):
            raise GuardError(INPUT_REJECTED, f"알려진 근접 항목 ID 형식이 아니다: {key!r}")
        prefixes.add(key[2:])
    return frozenset(prefixes)


def known_near_stems(docs: list[dict], prefix: str) -> frozenset[str]:
    """crosscheck 파일들의 `prefix` 데이터셋 근접 기록에서 AI Hub stem을 NFC로 모은다."""
    stems = set()
    for doc in docs:
        hits = doc.get("hits") if isinstance(doc, dict) else None
        if not isinstance(hits, list):
            raise GuardError(INPUT_REJECTED, "crosscheck 파일에 hits 목록이 없다")
        for h in hits:
            if not isinstance(h, dict) or not isinstance(h.get("dataset"), str) or not isinstance(h.get("ref"), str):
                raise GuardError(INPUT_REJECTED, "crosscheck hits 행에 dataset이나 ref가 없다")
            if h["dataset"].startswith(prefix):
                stems.add(normalize_stem(h["ref"].split("|", 1)[0], "crosscheck ref stem"))
    return frozenset(stems)


def load_blocks(rules: dict, dev_path, d6_path, known_near_path, crosscheck_paths) -> tuple[BlockSet, dict]:
    """규칙 파일의 SHA로 차단 입력을 고정해 읽는다. crosscheck 파일은 규칙에 적힌 순서대로 받는다."""
    dev = load_pinned(dev_path, rules_mod.require(rules, "dev_block", "list_sha256"), "개발 차단 지문")
    d6 = load_pinned(d6_path, rules_mod.require(rules, "d6", "extract_sha256"), "D6 지문 추출본")
    near = load_pinned(known_near_path, rules_mod.require(rules, "known_near", "sha256"), "알려진 근접 목록")
    pins = rules_mod.require(rules, "known_near", "crosscheck_files")
    crosscheck_paths = list(crosscheck_paths or [])
    if len(crosscheck_paths) != len(pins):
        raise GuardError(INPUT_REJECTED, f"crosscheck 파일은 정확히 {len(pins)}개다: {len(crosscheck_paths)}")
    cross = [load_pinned(p, pin["sha256"], f"crosscheck {pin['path']}") for p, pin in zip(crosscheck_paths, pins)]
    stems = known_near_stems(cross, rules_mod.require(rules, "known_near", "ref_dataset_prefix"))
    max_distance = int(rules_mod.require(rules, "fingerprint", "dhash_max_distance"))
    chunks = validate_chunks(rules_mod.require(rules, "fingerprint", "dhash_index_chunks"), max_distance)
    blocks = BlockSet(fingerprints_of(dev, "dev") + fingerprints_of(d6, "d6"), known_near_prefixes(near),
                      max_distance, stems, chunks)
    inputs = {"dev_block": rules["dev_block"]["list_sha256"], "d6_extract": rules["d6"]["extract_sha256"],
              "known_near": rules["known_near"]["sha256"], "crosscheck": [pin["sha256"] for pin in pins],
              "known_near_stems": len(stems)}
    return blocks, inputs


def canonical(doc) -> bytes:
    return (json.dumps(doc, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n").encode("utf-8")


def write_outputs(outputs: list[tuple[Path, bytes]], ledger: Ledger | None, row: dict | None) -> None:
    """원장 잠금 안에서 사슬을 먼저 검사한 뒤 출력과 원장 행을 쓴다. 추가가 실패하면 쓴 출력을 지운다(U9)."""
    written: list[Path] = []
    try:
        with (ledger.transaction() if ledger is not None else nullcontext()) as tx:
            for path, data in outputs:
                Path(path).parent.mkdir(parents=True, exist_ok=True)
                with open(path, "xb") as f:
                    f.write(data)
                written.append(Path(path))
            if tx is not None and row is not None:
                tx.append(row)
    except BaseException:
        for path in written:
            path.unlink(missing_ok=True)
        raise


def run(manifest_path, dev_path, d6_path, known_near_path, crosscheck_paths, out_path, out_manifest_path, rules: dict,
        rules_sha: str, ledger: Ledger | None = None, run_id: str = "block-check") -> dict:
    """차단 결과(`out_path`)와 제거 뒤 manifest(`out_manifest_path`)를 쓴다. 학습은 제거 뒤 manifest로만 한다(U1)."""
    crosscheck_paths = list(crosscheck_paths or [])
    reject_sealed(manifest_path, dev_path, d6_path, known_near_path, *crosscheck_paths, out_path, out_manifest_path)
    # 차단기 코드 커밋은 추적용이다. 판정 전에 한 번 읽어 성공·오류 행에 같은 값을 쓰고, GPU 실행기의 인정 조건에는
    # 쓰지 않는다(S15P31E101-480 Q-480-3 B, 리뷰 U3).
    commit = code_commit()
    for p in (out_path, out_manifest_path):
        if Path(p).exists():
            raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {p}")
    manifest_bytes = Path(manifest_path).read_bytes()
    manifest_sha = sha256_bytes(manifest_bytes)
    try:
        bundles = validate_bundles(json.loads(manifest_bytes.decode("utf-8")))
    except ValueError as e:
        raise GuardError(INPUT_REJECTED, f"후보 manifest를 읽지 못했다: {e}") from e
    blocks, inputs = load_blocks(rules, dev_path, d6_path, known_near_path, crosscheck_paths)
    try:
        result, kept = apply_block(bundles, blocks)
    except GuardError as e:
        if ledger is not None:
            ledger.append({"run_id": run_id, "stage": "block_check", "manifest_sha": manifest_sha, "rules_sha": rules_sha,
                           "code_commit": commit, "inputs": inputs, "exit_code": e.code, "note": str(e)})
        raise
    filtered = canonical({"bundles": kept})
    filtered_sha = sha256_bytes(filtered)
    doc = {"version": "block-result-v2", "manifest_sha256": manifest_sha, "filtered_manifest_sha256": filtered_sha,
           "rules_sha256": rules_sha, "inputs": inputs, **result}
    data = (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")
    row = {"run_id": run_id, "stage": "block_check", "manifest_sha": manifest_sha, "rules_sha": rules_sha,
           "code_commit": commit, "inputs": inputs, "block_result_sha": sha256_bytes(data),
           "removed_count": result["removed_count"], "filtered_manifest_sha": filtered_sha, "known_near_matched": result["known_near_matched"],
           "output_path": str(out_path), "exit_code": 0}
    write_outputs([(Path(out_path), data), (Path(out_manifest_path), filtered)], ledger, row)
    return doc


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="학습 후보 차단기")
    parser.add_argument("--manifest", required=True)
    parser.add_argument("--dev", required=True)
    parser.add_argument("--d6", required=True)
    parser.add_argument("--known-near", required=True)
    parser.add_argument("--crosscheck", action="append", required=True, help="규칙의 crosscheck_files 순서대로 두 번")
    parser.add_argument("--out", required=True, help="차단 결과 JSON")
    parser.add_argument("--out-manifest", required=True, help="걸린 묶음을 뺀 manifest")
    parser.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    parser.add_argument("--ledger")
    parser.add_argument("--run-id", default="block-check")
    args = parser.parse_args(argv)
    ledger = Ledger(args.ledger) if args.ledger else None
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    doc = run(args.manifest, args.dev, args.d6, args.known_near, args.crosscheck, args.out, args.out_manifest,
              info["rules"], info["rules_sha"], ledger, args.run_id)
    print(json.dumps({k: doc[k] for k in ("removed_count", "kept_bundles", "known_near_matched", "residual",
                                          "filtered_manifest_sha256")}))


if __name__ == "__main__":
    sys.exit(run_cli(main))
