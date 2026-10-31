"""개발 자료 지문 계산과 개발 26사진 재계산 대조(S15P31E101-428 플랜 2.7, 결정 Q-428-8).

`compute`는 10-21 수집과 10-27 수집 같은 개발 자료 폴더의 지문을 `fingerprint.py`로 계산한다. 폴더 최상위에 사진이
없으면 `images/` 하위 폴더를 본다. 수집 이름과 장수가 규칙 `dev_block.collections`와 다르면 코드 4로 멈춘다(0장 포함).
개발 자료라 열람이 허용된다. 봉인 경로는 거부한다. 출력은 git 밖(`plans/S15P31E101-428/dev_block_fingerprints_v1.json`)에 둔다.

`verify-dev26`은 10-21 수집 폴더를 다시 계산해 `dev26_fingerprints.json`의 `dev26` 항목과 SHA256·픽셀 SHA·dHash가
모두 같은지 본다. 봉인 당시 dHash 식과 같은지 확인하는 대체 검증이다. 하나라도 다르면 종료 코드 4다.

    python -m guard.dev_fingerprints compute --collection welstory_20261021=<폴더> --collection welstory_20261027=<폴더> \
        --out plans/S15P31E101-428/dev_block_fingerprints_v1.json
    python -m guard.dev_fingerprints verify-dev26 --images <welstory_20261021/images> \
        --dev26 plans/vision-data-evidence-plan/dev26_fingerprints.json [--expected-sha <SHA256>]
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError, run_cli
from guard.fingerprint import fingerprint_image, list_images, pillow_version
from guard.paths import reject_sealed
from guard.rules import sha256_bytes, sha256_file

DEV26_SHA = "48bee73a643ff86bdfd2be89f696dfd65dad79bd38de695c2c9b4554dd580e33"


def collection_images(directory: str | Path) -> list[Path]:
    """수집 폴더의 사진 목록. 최상위에 사진이 없고 `images/` 하위 폴더가 있으면 그 안을 본다."""
    images = list_images(directory)
    if not images and (Path(directory) / "images").is_dir():
        images = list_images(Path(directory) / "images")
    return images


def compute(collections: list[tuple[str, Path]], out_path: str | Path, rules: dict) -> dict:
    """규칙 `dev_block.collections`의 이름·장수와 정확히 맞을 때만 계산한다. 이름이나 장수가 다르면 코드 4(U12)."""
    reject_sealed(out_path)
    if Path(out_path).exists():
        raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {out_path}")
    expected = {c["name"]: int(c["images"]) for c in rules_mod.require(rules, "dev_block", "collections")}
    names = [name for name, _ in collections]
    if sorted(names) != sorted(expected) or len(set(names)) != len(names):
        raise GuardError(INPUT_PIN_MISMATCH, f"수집 이름 {sorted(names)}가 규칙 값 {sorted(expected)}와 다르다")
    listed = [(name, collection_images(directory)) for name, directory in collections]
    for name, images in listed:
        if len(images) != expected[name]:
            raise GuardError(INPUT_PIN_MISMATCH, f"{name} 사진 {len(images)}장이 규칙 값 {expected[name]}장과 다르다")
    summary, unique = [], {}
    for name, images in listed:
        fps = [fingerprint_image(p) for p in images]
        for fp in fps:
            unique[(fp["sha256"], fp["upright_rgb_sha256"], fp["dhash"])] = fp
        summary.append({"name": name, "images": len(fps), "unique_sha256": len({f["sha256"] for f in fps})})
    doc = {
        "version": "dev-block-fingerprints-v1",
        "pillow": pillow_version(),
        "collections": summary,
        "count": len(unique),
        "fingerprints": [unique[k] for k in sorted(unique)],
    }
    data = (json.dumps(doc, ensure_ascii=False, indent=1) + "\n").encode("utf-8")
    Path(out_path).parent.mkdir(parents=True, exist_ok=True)
    with open(out_path, "xb") as f:
        f.write(data)
    return {"output_sha256": sha256_bytes(data), "collections": summary, "count": len(unique)}


def verify_dev26(images_dir: str | Path, dev26_path: str | Path, expected_sha: str = DEV26_SHA) -> dict:
    reject_sealed(images_dir, dev26_path)
    actual_sha = sha256_file(dev26_path)
    if actual_sha != expected_sha:
        raise GuardError(INPUT_PIN_MISMATCH, f"dev26 지문 파일 SHA {actual_sha}가 기대값 {expected_sha}와 다르다")
    recorded = [f for f in json.loads(Path(dev26_path).read_text(encoding="utf-8"))["fingerprints"] if f.get("dev26")]
    by_sha = {fp["sha256"]: fp for fp in (fingerprint_image(p) for p in collection_images(images_dir))}
    mismatches = []
    for f in recorded:
        got = by_sha.get(f["sha256"])
        if got is None:
            mismatches.append({"id": f["id"], "reason": "같은 SHA256 사진이 폴더에 없다"})
        elif got["upright_rgb_sha256"] != f["px"] or got["dhash"] != f["dhash"]:
            mismatches.append({"id": f["id"], "reason": "픽셀 SHA 또는 dHash가 다르다",
                               "dhash": [f["dhash"], got["dhash"]]})
    result = {"checked": len(recorded), "mismatches": mismatches, "pillow": pillow_version()}
    if mismatches:
        print(json.dumps(result, ensure_ascii=False), file=sys.stderr)
        raise GuardError(INPUT_PIN_MISMATCH, f"개발 26사진 재계산 불일치 {len(mismatches)}건")
    return result


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="개발 자료 지문")
    sub = parser.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("compute")
    c.add_argument("--collection", action="append", required=True, help="이름=폴더")
    c.add_argument("--out", required=True)
    c.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    v = sub.add_parser("verify-dev26")
    v.add_argument("--images", required=True)
    v.add_argument("--dev26", required=True)
    v.add_argument("--expected-sha", default=DEV26_SHA)
    args = parser.parse_args(argv)
    if args.cmd == "compute":
        pairs = []
        for item in args.collection:
            name, sep, directory = item.partition("=")
            if not sep or not name or not directory:
                raise GuardError(INPUT_REJECTED, f"--collection은 이름=폴더 형식이다: {item}")
            pairs.append((name, Path(directory)))
        info = rules_mod.check(args.rules)
        print(json.dumps(compute(pairs, args.out, info["rules"]), ensure_ascii=False))
    else:
        print(json.dumps(verify_dev26(args.images, args.dev26, args.expected_sha), ensure_ascii=False))


if __name__ == "__main__":
    sys.exit(run_cli(main))
