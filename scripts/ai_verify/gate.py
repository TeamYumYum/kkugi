#!/usr/bin/env python3
"""PR 하나의 검증 결과를 모아 사람 확인이 필요한 이유를 낸다.

    python scripts/ai_verify/gate.py --body-file body.md --base origin/main --head HEAD \
        [--junit backend/build/test-results/test] [--mutants report.json] [--out gate.json]

이 명령은 승인이나 병합을 하지 않는다. `무인 후보`는 "맡겼다면 통과했을 PR"이라는 기록일 뿐이다.
사람의 판단과 비교할 기록이 충분히 쌓인 뒤에 맡길 범위를 정한다(README의 무인 승인 절).
종료 코드: 틀린 주장, 실패한 테스트, 놓친 결함 없음 0, 있음 1, 입력 오류 2.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import claims  # noqa: E402
import common  # noqa: E402
import mutants  # noqa: E402

MAX_LINES = 400  # 개발 흐름 4장의 권장 크기
BACKEND, BACKEND_TEST = mutants.MAIN, mutants.TEST
SELF = ("scripts/ai_verify/", ".claude/skills/ai-verify/", ".agents/skills/ai-verify/")
MISSED = (mutants.SURVIVED, mutants.NO_TEST)
UNDECIDED = (mutants.TIMEOUT, mutants.UNSURE)
WEAKENED = re.compile(r"^-.*(?:@Test|@ParameterizedTest|assert|verify\()|^\+.*@Disabled")


@dataclass(frozen=True)
class Facts:
    """판단에 쓰는 사실. 저장소와 실행 결과에서 읽은 값만 담는다."""

    tier: str
    lines: int
    paths: list[str]
    protected: int = 0
    weakened: int = 0  # 지우거나 끈 기존 테스트 검증 줄
    review: bool = False  # 이 PR에 커밋한 리뷰 파일이 있다
    form: list[str] = field(default_factory=list)  # 본문 형식 검사 실패
    findings: list = field(default_factory=list)
    junit: tuple[int, int] | None = None
    mutation: dict | None = None


def decide(f: Facts) -> list[str]:
    """사람이 봐야 하는 이유. 비어 있으면 무인 후보다. 확인하지 못한 것은 통과가 아니라 이유로 센다."""
    reasons = []
    if f.tier == "strict":
        reasons.append("엄격 판정이다")
    if f.protected:
        reasons.append(f"보호 경로 {f.protected}개를 바꿨다")
    if any(path.startswith(SELF) for path in f.paths):
        reasons.append("검증 도구 자체를 바꿨다")
    if f.lines > MAX_LINES:
        reasons.append(f"바뀐 줄이 {f.lines}줄로 {MAX_LINES}줄을 넘는다")
    if f.tier != "lite" and not f.review:
        reasons.append("커밋한 리뷰 파일이 없다")
    if f.weakened:
        reasons.append(f"기존 테스트의 검증 {f.weakened}줄을 지우거나 껐다")
    reasons += [f"[형식] {failure}" for failure in f.form]
    reasons += [f"[{finding.level}] {finding.message}" for finding in f.findings]
    # 이 도구가 결과를 읽을 줄 아는 것은 문서와 backend Java뿐이다. 나머지는 검증했는지 알 수 없다
    unknown = [p for p in f.paths if not p.endswith(".md") and not p.startswith((BACKEND, BACKEND_TEST))]
    if unknown:
        reasons.append(f"이 도구가 실행 결과를 확인하지 못하는 파일 {len(unknown)}개를 바꿨다 (`{unknown[0]}` 등)")
    if any(path.startswith((BACKEND, BACKEND_TEST)) for path in f.paths):
        if not f.junit or not f.junit[0]:
            reasons.append("테스트 실행 결과가 없다")
        elif f.junit[1]:
            reasons.append(f"테스트 {f.junit[0]}건 중 {f.junit[1]}건이 실패했다")
    if any(path.startswith(BACKEND) for path in f.paths):
        reasons += ["결함 주입을 돌리지 않았다"] if f.mutation is None else mutation_reasons(f.mutation)
    return reasons


def mutation_reasons(report: dict) -> list[str]:
    reasons = []
    statuses = [m["status"] for m in report["mutants"]]
    if missed := sum(status in MISSED for status in statuses):
        reasons.append(f"테스트가 넣은 결함 {missed}개를 놓쳤다")
    if undecided := sum(status in UNDECIDED for status in statuses):
        reasons.append(f"결함 {undecided}개는 시간 초과나 실행기 오류로 판단하지 못했다")
    if report["tested"] < report["candidates"]:
        reasons.append(f"결함 {report['candidates']}개 중 {report['tested']}개만 넣어 봤다")
    if not any(status != mutants.INVALID for status in statuses):
        reasons.append("실제로 넣은 결함이 없어 테스트 실효성을 확인하지 못했다")
    if report["blind"]:
        reasons.append(f"결함을 하나도 넣지 못한 파일이 {len(report['blind'])}개다")
    if report["removed"]:
        reasons.append(f"코드를 지우기만 한 곳은 결함 주입으로 확인하지 못한다 (파일 {len(report['removed'])}개)")
    return reasons


def evaluate(project: Path, body: str, base: str, head: str, junit: Path | None, mutation: dict | None) -> dict:
    lint = common.load_harness(project, "mr-lint/mr_lint.py", "ai_verify_mr_lint")
    merge_base = common.git(project, "merge-base", base, head).strip()
    sha = common.git(project, "rev-parse", head).strip()
    harness = lint.load_common(project / lint.DEFAULT_COMMON)
    changes = lint.changed(project, base, head)
    paths = [path for _, path in changes]
    if mutation is not None and (mutation["head"], mutation["base"]) != (sha, merge_base):
        raise common.VerifyError("결함 주입 결과가 이 커밋의 것이 아니다. 다시 돌린다")
    # 규칙을 고치는 PR이 자기 규칙으로 통과하지 못하게 보호 경로는 base의 설정으로 본다
    base_config = json.loads(common.git(project, "show", f"{merge_base}:harness.json"))
    judged = lint.rejudge(project, harness, paths)["tier"]
    form = lint.lint_body(body, judged)
    stat = common.git(project, "diff", "--numstat", "--no-renames", merge_base, head).splitlines()
    tests = common.git(project, "diff", "--unified=0", "--no-renames", merge_base, head, "--", BACKEND_TEST)
    facts = Facts(
        tier=form["tier"]["effective"] or "strict",
        lines=sum(int(n) for row in stat for n in row.split("\t")[:2] if n.isdigit()),
        paths=paths,
        protected=len(lint.protected_changes(harness, changes, base_config)),
        weakened=sum(bool(WEAKENED.match(line)) for line in tests.splitlines()),
        review=any(claims.REVIEW_FILE.match(path) for path in paths),
        # Jira를 쓰지 않으므로 업무 참조 줄은 요구하지 않는다
        form=[failure for failure in form["failures"] if not failure.startswith("`Closes`")],
        findings=claims.check(project, body, base, head, junit),
        junit=claims.junit_totals(junit) if junit else None,
        mutation=mutation,
    )
    reasons = decide(facts)
    failed = any(f.level == claims.FALSE for f in facts.findings) or bool(facts.junit and facts.junit[1])
    failed |= mutation is not None and any(m["status"] in MISSED for m in mutation["mutants"])
    return {"base": merge_base, "head": sha, "tier": facts.tier, "lines": facts.lines, "candidate": not reasons,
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
    except KeyError as exc:
        print(f"gate: 결함 주입 결과에 {exc} 항목이 없다. mutants.py로 다시 만든다", file=sys.stderr)
        return 2
    except (common.VerifyError, OSError, ValueError) as exc:
        print(f"gate: {exc}", file=sys.stderr)
        return 2
    if args.out:
        args.out.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(markdown(result), end="")
    return int(result["failed"])


if __name__ == "__main__":
    sys.exit(main())
