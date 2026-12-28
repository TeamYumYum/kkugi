#!/usr/bin/env python3
"""PR 하나의 검증 결과를 모아 사람 확인이 필요한 이유를 낸다.

    python scripts/ai_verify/gate.py --body-file body.md --base origin/main --head HEAD \
        [--junit backend/build/test-results/test] [--mutants report.json] [--out gate.json]

이 명령은 승인이나 병합을 하지 않는다. `무인 후보`는 "맡겼다면 통과했을 PR"이라는 기록일 뿐이다.
사람의 판단과 비교할 기록이 충분히 쌓인 뒤에 맡길 범위를 정한다(README의 무인 승인 절).
종료 코드: 틀린 주장이나 놓친 결함 없음 0, 있음 1, 입력 오류 2.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import claims  # noqa: E402
import common  # noqa: E402
import mutants  # noqa: E402

MAX_LINES = 400  # 개발 흐름 4장의 권장 크기
BACKEND = "backend/src/main/java/"
MISSED = (mutants.SURVIVED, mutants.NO_TEST)


def decide(tier: str, protected: int, lines: int, findings: list, mutation: dict | None, backend_changed: bool,
           junit: bool) -> list[str]:
    """사람이 봐야 하는 이유. 비어 있으면 무인 후보다. 확인하지 못한 것은 통과가 아니라 이유로 센다."""
    reasons = []
    if tier == "strict":
        reasons.append("엄격 판정이다")
    if protected:
        reasons.append(f"보호 경로 {protected}개를 바꿨다")
    if lines > MAX_LINES:
        reasons.append(f"바뀐 줄이 {lines}줄로 {MAX_LINES}줄을 넘는다")
    reasons += [f"[{f.level}] {f.message}" for f in findings]
    if backend_changed and not junit:
        reasons.append("테스트 실행 결과가 없다")
    if backend_changed and mutation is None:
        reasons.append("결함 주입을 돌리지 않았다")
    if mutation is not None:
        missed = sum(m["status"] in MISSED for m in mutation["mutants"])
        if missed:
            reasons.append(f"테스트가 넣은 결함 {missed}개를 놓쳤다")
        if late := sum(m["status"] == mutants.TIMEOUT for m in mutation["mutants"]):
            reasons.append(f"결함 {late}개는 시간 초과로 판단하지 못했다")
        if mutation["tested"] < mutation["candidates"]:
            reasons.append(f"결함 {mutation['candidates']}개 중 {mutation['tested']}개만 넣어 봤다")
        if not mutation["tested"]:
            reasons.append("결함을 넣을 수 있는 줄이 없어 테스트 실효성을 확인하지 못했다")
    return reasons


def evaluate(project: Path, body: str, base: str, head: str, junit: Path | None, mutation: dict | None) -> dict:
    lint = common.load_harness(project, "mr-lint/mr_lint.py", "ai_verify_mr_lint")
    harness = lint.load_common(project / lint.DEFAULT_COMMON)
    changes = lint.changed(project, base, head)
    paths = [path for _, path in changes]
    merge_base = common.git(project, "merge-base", base, head).strip()
    sha = common.git(project, "rev-parse", head).strip()
    if mutation is not None and (mutation["head"], mutation["base"]) != (sha, merge_base):
        raise common.VerifyError("결함 주입 결과가 이 커밋의 것이 아니다. 다시 돌린다")
    # 규칙을 고치는 PR이 자기 규칙으로 통과하지 못하게 보호 경로는 base의 설정으로 본다
    base_config = json.loads(common.git(project, "show", f"{merge_base}:harness.json"))
    protected = lint.protected_changes(harness, changes, base_config)
    judged = lint.rejudge(project, harness, paths)["tier"]
    written = lint.parse_tier(lint.split_sections(lint.unfenced(lint.content_lines(body))).get("판정", []))
    tier = max((t for t in (judged, written) if t), key=lint.TIERS.index)
    stat = common.git(project, "diff", "--numstat", "--no-renames", merge_base, head).splitlines()
    lines = sum(int(n) for row in stat for n in row.split("\t")[:2] if n.isdigit())
    findings = claims.check(project, body, base, head, junit)
    has_junit = junit is not None and claims.junit_count(junit) is not None
    reasons = decide(tier, len(protected), lines, findings, mutation, any(p.startswith(BACKEND) for p in paths), has_junit)
    failed = any(f.level == claims.FALSE for f in findings)
    failed |= mutation is not None and any(m["status"] in MISSED for m in mutation["mutants"])
    return {"base": merge_base, "head": sha, "tier": tier, "lines": lines, "candidate": not reasons,
            "failed": failed, "reasons": reasons}


def markdown(result: dict) -> str:
    title = "무인 후보 (기록용이며 승인이 아니다)" if result["candidate"] else "사람 확인 필요"
    return "\n".join([f"- 자동 검증: {title}", f"- 대상: `{result['head'][:8]}`, 판정 {result['tier']}, {result['lines']}줄",
                      *(f"  - {reason}" for reason in result["reasons"])]) + "\n"


def main(argv: list[str] | None = None) -> int:
    common.setup_streams()
    parser = argparse.ArgumentParser(description="PR 검증 결과를 모아 사람 확인이 필요한 이유를 낸다")
    parser.add_argument("--body-file", required=True, type=Path)
    parser.add_argument("--base", default="origin/main")
    parser.add_argument("--head", default="HEAD")
    parser.add_argument("--junit", type=Path)
    parser.add_argument("--mutants", type=Path, help="mutants.py --out 결과")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args(argv)
    try:
        mutation = json.loads(args.mutants.read_text(encoding="utf-8")) if args.mutants else None
        result = evaluate(common.repo_root(Path.cwd()), args.body_file.read_text(encoding="utf-8"),
                          args.base, args.head, args.junit, mutation)
    except (common.VerifyError, OSError, ValueError) as exc:
        print(f"gate: {exc}", file=sys.stderr)
        return 2
    if args.out:
        args.out.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(markdown(result), end="")
    return int(result["failed"])


if __name__ == "__main__":
    sys.exit(main())
