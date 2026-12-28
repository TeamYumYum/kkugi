#!/usr/bin/env python3
"""PR 본문의 주장을 저장소 사실과 대조한다.

`mr_lint.py`는 본문의 형식만 본다. 칸이 채워져 있으면 `미실시`나 틀린 수치도 통과한다.
이 검사는 본문에 적힌 테스트·파일·커밋·리뷰 수·테스트 건수·변경 범위가 실제와 같은지 본다.

    python scripts/ai_verify/claims.py --body-file body.md --base <rev> --head <rev> \
        [--junit backend/build/test-results/test] [--json]

종료 코드: 틀린 주장 없음 0, 있음 1, 입력·git 오류 2. `확인 불가`는 실패로 세지 않는다.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from dataclasses import asdict, dataclass
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

FALSE, UNKNOWN = "틀림", "확인 불가"
CODE = re.compile(r"`([^`\n]+)`")
TEST_CLASS = re.compile(r"^\*?([A-Z][A-Za-z0-9]*[a-z0-9](?:Test|Tests|IT))(?:[.#](\w+))?$")
PY_TEST = re.compile(r"^test_\w+$")
SHA = re.compile(r"^(?=[0-9a-f]*\d)(?=[0-9a-f]*[a-f])[0-9a-f]{7,40}$")
FILE_PATH = re.compile(r"^(?!.*\.\.\.)[\w.@-]+(?:/[\w.@-]+)+\.(?:java|kt|kts|py|ts|tsx|js|json|md|ya?ml|sql|gradle|sh)$")
IGNORED_PATHS = ("plans/",)  # 커밋하지 않는 파일
TEST_COUNT = re.compile(r"(?:`test`|전체 테스트)(?:에서|는|가)?\s*(?:[\d,]+건\s*(?:->|→)\s*)?([\d,]+)건")
REVIEW_COUNT = re.compile(
    r"리뷰 발견:\s*(\d+)\s*\(채택 (\d+) · 기각 (\d+) · 후속 (\d+) · 판단 필요 (\d+)\)"
)
REVIEW_FILE = re.compile(r"^docs/reviews/[^/]+\.md$")
NOT_DONE = re.compile(r"^(?:미실시|미수행|하지 않음|안 함)")
CONTRACT_SAME = re.compile(r"`?contracts/openapi\.json`?[은는이가]? 바뀌지 않")
# (영향 범위 항목, 그 항목이 필요한 변경 경로)
IMPACT = (
    ("API 계약", re.compile(r"^contracts/.+\.json$")),
    ("DB Schema", re.compile(r"/db/migration/")),
    ("CI/CD", re.compile(r"^(?:\.gitlab-ci\.yml|\.github/workflows/)")),
)


@dataclass(frozen=True)
class Finding:
    rule: str
    level: str
    message: str


class Snapshot:
    """head 시점의 저장소. 작업 트리가 아니라 커밋을 읽어 지금 체크아웃과 상관없이 같은 답을 낸다."""

    def __init__(self, project: Path, base: str, head: str):
        self.project, self.head = project, head
        self.base = common.git(project, "merge-base", base, head).strip()
        self.files = common.git(project, "ls-tree", "-r", "--name-only", head).splitlines()
        self.old_files = common.git(project, "ls-tree", "-r", "--name-only", self.base).splitlines()
        self.changed = common.git(
            project, "diff", "--name-only", "--no-renames", self.base, head
        ).splitlines()

    def read(self, path: str) -> str:
        return common.git(self.project, "show", f"{self.head}:{path}")

    def requires_review_file(self) -> bool:
        """최종 리뷰 파일을 커밋하는 규칙이 base에 이미 있었는가. 규칙이 생기기 전의 PR을 틀렸다고 하지 않는다."""
        return "docs/reviews/" in common.git(self.project, "show", f"{self.base}:AGENTS.md", check=False)

    def has_path(self, path: str) -> bool:
        return any(f == path or f.endswith("/" + path) for f in (*self.files, *self.old_files))

    def test_files(self, name: str) -> list[str]:
        return [f for f in self.files if re.search(rf"(?:^|/){re.escape(name)}\.(?:java|kt|tsx?)$", f)]

    def is_commit(self, sha: str) -> bool:
        return bool(common.git(self.project, "rev-parse", "--verify", "-q", sha + "^{commit}", check=False))

    def has_python_test(self, name: str) -> bool:
        out = common.git(self.project, "grep", "-l", f"def {name}(", self.head, "--", "*.py", check=False)
        return bool(out.strip())


def check_references(body: str, snap: Snapshot) -> list[Finding]:
    out = []
    # 인용문은 다른 브랜치나 GitLab 기록을 가리키는 옮긴 글이라 이 PR의 주장으로 보지 않는다
    body = "\n".join(line for line in body.splitlines() if not line.lstrip().startswith(">"))
    for token in dict.fromkeys(t.strip() for t in CODE.findall(body)):
        if match := TEST_CLASS.match(token):
            name, method = match.groups()
            files = snap.test_files(name)
            if token.startswith("*"):  # `*RecordBadgeAwardMysqlIT` 같은 Gradle 필터
                files = files or [f for f in snap.files if f.endswith(f"{name}.java")]
            if not files:
                out.append(Finding("test-exists", FALSE, f"본문의 테스트 `{name}`이 head에 없다"))
            elif method and not any(re.search(rf"\b{re.escape(method)}\s*\(", snap.read(f)) for f in files):
                out.append(Finding("test-exists", FALSE, f"`{name}`에 메서드 `{method}`가 없다"))
        elif PY_TEST.match(token):
            if not snap.has_python_test(token):
                out.append(Finding("test-exists", FALSE, f"본문의 테스트 `{token}`이 head에 없다"))
        elif SHA.match(token):
            if not snap.is_commit(token):  # squash 전 커밋은 사라질 수 있어 틀렸다고 단정하지 않는다
                out.append(Finding("commit-exists", UNKNOWN, f"커밋 `{token}`을 찾을 수 없다"))
        elif FILE_PATH.match(token) and not token.startswith(IGNORED_PATHS):
            if not snap.has_path(token):
                out.append(Finding("path-exists", FALSE, f"본문의 파일 `{token}`이 head와 base에 없다"))
    return out


def check_review(sections: dict, tier: str | None, snap: Snapshot, lint, collect) -> list[Finding]:
    lines = sections.get("리뷰 결과", [])
    out = []
    reviews = [f for f in snap.changed if REVIEW_FILE.match(f) and f in snap.files]
    if tier == "strict":
        if not reviews and snap.requires_review_file():
            out.append(Finding("review-exists", FALSE, "엄격 판정인데 이 PR에 커밋한 `docs/reviews/` 파일이 없다"))
        undone = [r[0] for r in lint.table_rows(lines) if len(r) > 1 and NOT_DONE.match(r[1])]
        if undone:
            out.append(Finding("review-done", FALSE, f"엄격 판정인데 리뷰 측정 칸이 미실시다: {', '.join(undone)}"))
    if (match := REVIEW_COUNT.search("\n".join(lines))) and len(reviews) == 1:
        claimed = tuple(int(n) for n in match.groups())
        summary, errors = collect.summarize_review(snap.read(reviews[0]))
        if summary is None or errors:
            out.append(Finding("review-count", UNKNOWN, f"`{reviews[0]}`의 처리 표를 읽지 못했다"))
        else:
            actual = tuple(summary[k] for k in ("findings", "adopted", "rejected", "followup", "pending"))
            if claimed != actual:
                out.append(Finding("review-count", FALSE, f"리뷰 수가 본문 {claimed}, 리뷰 파일 {actual}로 다르다"))
    return out


def junit_count(directory: Path) -> int | None:
    reports = sorted(directory.glob("TEST-*.xml"))
    return sum(int(ET.parse(r).getroot().get("tests", 0)) for r in reports) if reports else None


def check_test_count(body: str, junit: Path | None) -> list[Finding]:
    match = TEST_COUNT.search(body)
    if not match:
        return []
    claimed = int(match.group(1).replace(",", ""))
    actual = junit_count(junit) if junit else None
    if actual is None:
        return [Finding("test-count", UNKNOWN, f"테스트 {claimed}건 주장을 대조할 JUnit 결과가 없다")]
    if claimed != actual:
        return [Finding("test-count", FALSE, f"테스트가 본문 {claimed}건, 실제 {actual}건으로 다르다")]
    return []


def check_scope(body: str, sections: dict, snap: Snapshot) -> list[Finding]:
    out = []
    if CONTRACT_SAME.search(body) and "contracts/openapi.json" in snap.changed:
        out.append(Finding("scope", FALSE, "계약이 바뀌지 않았다고 적었지만 `contracts/openapi.json`이 바뀌었다"))
    impact = sections.get("영향 범위", [])
    for label, pattern in IMPACT:
        touched = [f for f in snap.changed if pattern.search(f)]
        row = next((line for line in impact if label in line and re.match(r"^\s*[-*+]\s+\[", line)), None)
        if touched and row and re.match(r"^\s*[-*+]\s+\[ \]", row):
            out.append(Finding("scope", FALSE, f"`{touched[0]}`을 바꿨는데 영향 범위 '{label}'에 체크가 없다"))
    return out


def check(project: Path, body: str, base: str, head: str, junit: Path | None = None) -> list[Finding]:
    lint = common.load_harness(project, "mr-lint/mr_lint.py", "ai_verify_mr_lint")
    collect = common.load_harness(project, "metrics/collect.py", "ai_verify_collect")
    snap = Snapshot(project, base, head)
    lines = lint.unfenced(lint.content_lines(body))
    text, sections = "\n".join(lines), lint.split_sections(lines)
    paths = [path for _, path in lint.changed(project, base, head)]
    harness = lint.load_common(project / lint.DEFAULT_COMMON)
    tiers = [lint.parse_tier(sections.get("판정", [])), lint.rejudge(project, harness, paths)["tier"]]
    tier = max((t for t in tiers if t), key=lint.TIERS.index, default=None)
    return [
        *check_references(text, snap),
        *check_review(sections, tier, snap, lint, collect),
        *check_test_count(text, junit),
        *check_scope(text, sections, snap),
    ]


def main(argv: list[str] | None = None) -> int:
    common.setup_streams()
    parser = argparse.ArgumentParser(description="PR 본문의 주장을 저장소 사실과 대조한다")
    parser.add_argument("--body-file", required=True, type=Path)
    parser.add_argument("--base", default="origin/main")
    parser.add_argument("--head", default="HEAD")
    parser.add_argument("--junit", type=Path, help="JUnit XML 디렉터리. 없으면 건수는 확인 불가")
    parser.add_argument("--json", action="store_true")
    args = parser.parse_args(argv)
    try:
        body = args.body_file.read_text(encoding="utf-8")
        found = check(common.repo_root(Path.cwd()), body, args.base, args.head, args.junit)
    except (common.VerifyError, OSError) as exc:
        print(f"claims: {exc}", file=sys.stderr)
        return 2
    if args.json:
        print(json.dumps([asdict(f) for f in found], ensure_ascii=False, indent=2))
    else:
        for f in found:
            print(f"- [{f.level}] {f.rule}: {f.message}")
        print(f"틀린 주장 {sum(f.level == FALSE for f in found)}건, 확인 불가 {sum(f.level == UNKNOWN for f in found)}건")
    return int(any(f.level == FALSE for f in found))


if __name__ == "__main__":
    sys.exit(main())
