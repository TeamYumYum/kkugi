#!/usr/bin/env python3
"""YAML 계획으로 Jira 업무 항목(에픽·스토리·작업·버그)을 미리보기·생성·연결한다.

기본 실행은 미리보기이며 ``--apply`` 를 명시한 경우에만 Jira를 변경한다.
유형·제목·본문·필드 규칙은 ``convention/jira-convention.md`` 를 따르고, 사용법은 ``scripts/jira/README.md`` 에 있다.
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import re
import sys
import tempfile
import uuid
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlencode
from urllib.request import Request, urlopen

import yaml

ROOT = Path(__file__).resolve().parents[2]
TEMP_PLAN_ROOT = ROOT / ".jira" / "tmp"
REQUIRED_ENV = ("JIRA_BASE_URL", "JIRA_PROJECT_KEY", "JIRA_EMAIL", "JIRA_API_TOKEN")

# convention/jira-convention.md 2장. ID는 프로젝트에 고정된 값이며 실행 시 createmeta로 다시 확인한다
ISSUE_TYPES: dict[str, dict[str, Any]] = {
    "에픽": {"id": "10000", "aliases": {"에픽", "epic"}},
    "스토리": {"id": "10001", "aliases": {"스토리", "story"}},
    "작업": {"id": "10002", "aliases": {"작업", "task"}},
    "버그": {"id": "10004", "aliases": {"버그", "bug"}},
}
PRIORITIES = ("Highest", "High", "Medium", "Low")  # 7장. Lowest는 쓰지 않고 기본값 Low를 방치하지 않는다
STORY_POINTS = (1, 2, 3, 5, 8)  # 6장
POINTED_TYPES = ("작업", "버그")  # 6장. 에픽과 스토리는 포인트 없이 연결된 작업의 합으로 본다
# 3장. Git 컨벤션 3장 Scope 표의 순서(contracts 제외)이고, chore는 저장소를 바꾸지 않는 항목에 쓰는 Jira 전용 라벨이다
SURFACE_LABELS = ("android", "wear", "backend", "web", "ai", "ml", "infra", "docs", "tools", "chore")
SURFACE_LABEL_PATTERN = re.compile(r"^\[([^\]]*)\] \S")
# 3장. 스토리는 요구사항 ID의 도메인(REQ-<도메인>-)을 대문자로 쓴 라벨 하나로 시작한다. HOME은 공통 요구사항의 홈 화면이다
DOMAIN_LABELS = ("MEMBER", "MEAL", "WORKOUT", "COACH", "GROWTH", "ADMIN", "HOME")
LABELS = ("spike", "followup")  # 8장
STORY_POINTS_FIELD = "customfield_10031"  # 5장
STORY_POINTS_FIELD_NAMES = ("story points", "스토리 포인트", "story point estimate")
SPRINT_FIELD = "customfield_10020"  # 5장. 담당자가 있는 에픽 밖 항목은 만들 때 진행 중인 스프린트에 넣는다

# 4장. 표의 순서대로 본문을 만들고, 유형마다 필수·선택 절만 허용한다
SECTION_ORDER = (
    "배경", "목적", "범위", "범위 밖", "선행 조건",
    "재현 절차", "기대 결과", "실제 결과", "환경",
    "완료 조건", "판정 예상", "리뷰", "관련",
)
SECTION_RULES: dict[str, dict[str, tuple[str, ...]]] = {
    "에픽": {"required": ("목적", "범위", "범위 밖", "완료 조건", "리뷰"), "optional": ("배경", "관련")},
    "스토리": {"required": ("배경", "목적", "범위", "범위 밖", "완료 조건"),
             "optional": ("선행 조건", "관련")},
    "작업": {"required": ("배경", "목적", "범위", "완료 조건", "판정 예상"),
           "optional": ("범위 밖", "선행 조건", "관련")},
    "버그": {"required": ("재현 절차", "기대 결과", "실제 결과", "환경", "완료 조건"),
           "optional": ("범위 밖", "판정 예상", "관련")},
}
AUTOMATION_SECTION = "자동화 ID"  # 레이블을 쓸 수 없으므로(8장) 본문 마지막 문단으로 재시도를 식별한다
AUTOMATION_ID_PATTERN = re.compile(r"^jira-auto-[0-9a-f]{32}$")
JIRA_KEY_PATTERN = re.compile(r"^[A-Z][A-Z0-9_]*-[1-9][0-9]*$")
ACCOUNT_ID_PATTERN = re.compile(r"^[0-9A-Za-z:_-]{16,}$")
# 5장. 선행 항목은 is blocked by, 그 밖의 관련 항목은 relates to
LINK_KINDS: dict[str, dict[str, str]] = {
    "blocked_by": {"name": "blocks", "inward": "is blocked by"},
    "relates_to": {"name": "relates", "inward": "relates to"},
}
ITEM_KEYS = {
    "id", "type", "summary", "parent", "priority", "story_points", "assignee", "labels",
    "blocked_by", "relates_to", "body", "jira_key", "automation_id",
}


class PlanError(ValueError):
    """계획을 안전하게 쓸 수 없을 때 낸다. 메시지는 사용자에게 그대로 보인다."""


@dataclass(frozen=True)
class JiraConfig:
    base_url: str
    project_key: str
    email: str
    api_token: str = field(repr=False)


# ---------------------------------------------------------------------------
# 설정
# ---------------------------------------------------------------------------

def load_dotenv(path: Path) -> None:
    """KEY=VALUE 파일을 읽어 아직 없는 환경 변수만 채운다. 이미 있는 값은 덮어쓰지 않는다."""
    if not path.exists():
        return
    for number, raw_line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if "=" not in line:
            raise PlanError(f"{path}:{number}: KEY=VALUE 형식이 아닙니다.")
        key, value = line.split("=", 1)
        os.environ.setdefault(key.strip(), value.strip().strip("'\""))


def load_config() -> JiraConfig:
    missing = [key for key in REQUIRED_ENV if not os.environ.get(key)]
    if missing:
        raise PlanError(f"필수 환경 변수가 없습니다: {', '.join(missing)} (.env.example 참고)")
    base_url = os.environ["JIRA_BASE_URL"].rstrip("/")
    if not base_url.startswith("https://"):
        raise PlanError("JIRA_BASE_URL은 https:// 주소여야 합니다.")
    return JiraConfig(
        base_url=base_url,
        project_key=os.environ["JIRA_PROJECT_KEY"].strip(),
        email=os.environ["JIRA_EMAIL"].strip(),
        api_token=os.environ["JIRA_API_TOKEN"],
    )


# ---------------------------------------------------------------------------
# 계획 파일
# ---------------------------------------------------------------------------

def load_plan(path: Path) -> dict[str, Any]:
    if not path.exists():
        raise PlanError(f"계획 파일을 찾을 수 없습니다: {path}")
    try:
        data = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    except yaml.YAMLError as error:
        raise PlanError(f"계획 파일을 YAML로 읽지 못했습니다: {path}: {error}") from error
    if not isinstance(data, dict) or not isinstance(data.get("items"), list):
        raise PlanError("최상위 items 목록이 필요합니다.")
    validate_items(data["items"])
    return data


def canonical_type(value: Any) -> str | None:
    if not isinstance(value, str):
        return None
    text = value.strip().casefold()
    for name, spec in ISSUE_TYPES.items():
        if text in spec["aliases"]:
            return name
    return None


def canonical_priority(value: Any) -> str | None:
    if not isinstance(value, str):
        return None
    for name in PRIORITIES:
        if value.strip().casefold() == name.casefold():
            return name
    return None


def _nonempty_str(value: Any) -> bool:
    return isinstance(value, str) and bool(value.strip())


def _str_list(value: Any) -> bool:
    return isinstance(value, list) and bool(value) and all(_nonempty_str(item) for item in value)


def validate_items(items: list[Any]) -> None:
    """컨벤션 위반을 미리보기 단계에서 막는다. type과 priority는 표준 표기로 고쳐 쓴다."""
    ids: list[str] = []
    for index, item in enumerate(items, 1):
        if not isinstance(item, dict):
            raise PlanError(f"items[{index}]는 객체여야 합니다.")
        item_id = item.get("id")
        if not _nonempty_str(item_id) or item_id in ids:
            raise PlanError(f"items[{index}].id는 고유한 문자열이어야 합니다.")
        ids.append(item_id)
    items_by_id = {item["id"]: item for item in items}

    declared: set[str] = set()
    automation_ids: list[str] = []
    for item in items:
        label = f"items[{item['id']}]"
        unknown = sorted(set(item) - ITEM_KEYS)
        if unknown:
            raise PlanError(f"{label}: 알 수 없는 필드가 있습니다: {', '.join(unknown)}")

        type_name = canonical_type(item.get("type"))
        if not type_name:
            raise PlanError(f"{label}.type은 에픽, 스토리, 작업, 버그 중 하나여야 합니다.")
        item["type"] = type_name

        summary = item.get("summary")
        if not _nonempty_str(summary):
            raise PlanError(f"{label}.summary는 비어 있지 않은 문자열이어야 합니다.")
        item["summary"] = summary.strip()
        if item["summary"].endswith("."):
            raise PlanError(f"{label}.summary 끝에 마침표를 붙이지 않습니다(컨벤션 3장).")
        validate_surface_label(label, type_name, item["summary"])

        parent = item.get("parent")
        if type_name == "에픽":
            if parent:
                raise PlanError(f"{label}: 에픽에는 parent를 쓰지 않습니다.")
        elif type_name in ("스토리", "작업") and not parent:
            raise PlanError(f"{label}: {type_name}에는 상위 에픽(parent)이 필수입니다(컨벤션 2장).")
        if parent is not None:
            if not _nonempty_str(parent):
                raise PlanError(f"{label}.parent는 문자열이어야 합니다.")
            if parent in items_by_id:
                if parent not in declared:
                    raise PlanError(f"{label}.parent가 가리키는 에픽은 먼저 선언해야 합니다: {parent}")
                if items_by_id[parent]["type"] != "에픽":
                    raise PlanError(f"{label}.parent가 가리키는 로컬 항목은 에픽이어야 합니다: {parent}")
            elif not JIRA_KEY_PATTERN.fullmatch(parent):
                raise PlanError(f"{label}.parent는 에픽 키 또는 이 파일의 에픽 id여야 합니다: {parent}")

        priority = canonical_priority(item.get("priority"))
        if not priority:
            raise PlanError(
                f"{label}.priority는 {', '.join(PRIORITIES)} 중 하나여야 합니다"
                "(컨벤션 7장: Lowest와 기본값 방치 금지)."
            )
        item["priority"] = priority

        story_points = item.get("story_points")
        if type_name not in POINTED_TYPES:
            if story_points is not None:
                raise PlanError(f"{label}: {type_name}에는 story_points를 넣지 않습니다(컨벤션 6장).")
        elif isinstance(story_points, bool) or story_points not in STORY_POINTS:
            raise PlanError(
                f"{label}.story_points는 {', '.join(map(str, STORY_POINTS))} 중 하나여야 합니다(컨벤션 6장)."
            )

        assignee = item.get("assignee")
        if assignee is not None and not _nonempty_str(assignee):
            raise PlanError(f"{label}.assignee는 me, accountId 또는 이메일이어야 합니다.")

        labels = item.get("labels")
        if labels is not None:
            if not isinstance(labels, list) or not all(isinstance(value, str) for value in labels):
                raise PlanError(f"{label}.labels는 문자열 목록이어야 합니다.")
            bad = [value for value in labels if value not in LABELS]
            if bad or len(set(labels)) != len(labels):
                raise PlanError(f"{label}.labels는 {', '.join(LABELS)}만 쓸 수 있습니다(컨벤션 8장).")

        for kind in LINK_KINDS:
            refs = item.get(kind)
            if refs is None:
                continue
            if not _str_list(refs):
                raise PlanError(f"{label}.{kind}는 비어 있지 않은 문자열 목록이어야 합니다.")
            for ref in refs:
                if ref == item["id"]:
                    raise PlanError(f"{label}.{kind}가 자기 자신을 가리킵니다.")
                if ref not in items_by_id and not JIRA_KEY_PATTERN.fullmatch(ref):
                    raise PlanError(f"{label}.{kind}는 Jira 키 또는 이 파일의 항목 id여야 합니다: {ref}")

        validate_body(label, type_name, item.get("body"))

        jira_key = item.get("jira_key")
        if jira_key and not (isinstance(jira_key, str) and JIRA_KEY_PATTERN.fullmatch(jira_key)):
            raise PlanError(f"{label}.jira_key 형식이 올바르지 않습니다: {jira_key}")
        automation_id = item.get("automation_id")
        if automation_id:
            if not (isinstance(automation_id, str) and AUTOMATION_ID_PATTERN.fullmatch(automation_id)):
                raise PlanError(f"{label}.automation_id는 jira-auto- 뒤에 32자리 소문자 16진수가 와야 합니다.")
            automation_ids.append(automation_id)
        declared.add(item["id"])

    if len(automation_ids) != len(set(automation_ids)):
        raise PlanError("계획 안에서 automation_id는 고유해야 합니다.")
    summaries = [item["summary"] for item in items]
    duplicated = sorted({summary for summary in summaries if summaries.count(summary) > 1})
    if duplicated:
        raise PlanError(f"계획 안에서 제목이 중복됩니다: {', '.join(duplicated)}")


def validate_surface_label(label: str, type_name: str, summary: str) -> None:
    """작업·버그 제목은 MR이 바꾸는 표면 라벨로, 스토리 제목은 도메인 라벨 하나로 시작하고, 에픽 제목에는 라벨이 없다."""
    if type_name == "에픽":
        if summary.startswith("["):
            raise PlanError(f"{label}.summary: 에픽에는 표면 라벨이나 도메인 라벨을 붙이지 않습니다(컨벤션 3장).")
        return
    match = SURFACE_LABEL_PATTERN.match(summary)
    if type_name == "스토리":
        if not match or match.group(1) not in DOMAIN_LABELS:
            raise PlanError(
                f"{label}.summary는 '[<도메인 라벨>] '로 시작해야 합니다. 도메인 라벨은 {', '.join(DOMAIN_LABELS)} 중 "
                f"하나입니다(컨벤션 3장): {summary}"
            )
        return
    if not match:
        raise PlanError(f"{label}.summary는 '[<표면 라벨>] '로 시작해야 합니다(컨벤션 3장): {summary}")
    words = match.group(1).split("·")
    unknown = [word for word in words if word not in SURFACE_LABELS]
    if unknown:
        raise PlanError(
            f"{label}.summary의 표면 라벨은 {', '.join(SURFACE_LABELS)}만 쓸 수 있습니다(컨벤션 3장): {', '.join(unknown)}"
        )
    order = [SURFACE_LABELS.index(word) for word in words]
    if order != sorted(set(order)):
        raise PlanError(f"{label}.summary의 표면 라벨은 중복 없이 {'·'.join(SURFACE_LABELS)} 순서로 씁니다(컨벤션 3장).")


def validate_body(label: str, type_name: str, body: Any) -> None:
    if not isinstance(body, dict) or not body:
        raise PlanError(f"{label}.body는 절 이름을 키로 하는 객체여야 합니다(컨벤션 4장).")
    rules = SECTION_RULES[type_name]
    allowed = set(rules["required"]) | set(rules["optional"])
    unknown = [name for name in body if name not in SECTION_ORDER]
    if unknown:
        raise PlanError(
            f"{label}.body에 알 수 없는 절이 있습니다: {', '.join(unknown)} (허용: {', '.join(SECTION_ORDER)})"
        )
    not_allowed = [name for name in body if name not in allowed]
    if not_allowed:
        raise PlanError(f"{label}.body: {type_name}에는 쓰지 않는 절입니다: {', '.join(not_allowed)}")
    missing = [name for name in rules["required"] if name not in body]
    if missing:
        raise PlanError(f"{label}.body에 {type_name}의 필수 절이 없습니다: {', '.join(missing)}")
    for name, value in body.items():
        if not (_nonempty_str(value) or _str_list(value)):
            raise PlanError(f"{label}.body.{name}은 비어 있지 않은 문자열 또는 문자열 목록이어야 합니다.")


def save_plan(path: Path, plan: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(
        "w", encoding="utf-8", newline="\n", dir=path.parent, delete=False
    ) as handle:
        yaml.safe_dump(plan, handle, allow_unicode=True, sort_keys=False, width=100)
        temporary = Path(handle.name)
    temporary.replace(path)


def pending_items(plan: dict[str, Any]) -> list[dict[str, Any]]:
    return [item for item in plan["items"] if not item.get("jira_key")]


def ensure_automation_ids(path: Path, plan: dict[str, Any]) -> bool:
    changed = False
    for item in pending_items(plan):
        if not item.get("automation_id"):
            item["automation_id"] = f"jira-auto-{uuid.uuid4().hex}"
            changed = True
    if changed:
        validate_items(plan["items"])
        save_plan(path, plan)
    return changed


# ---------------------------------------------------------------------------
# 본문(ADF)과 필드
# ---------------------------------------------------------------------------

def adf_text_node(text: str, bold: bool = False) -> dict[str, Any]:
    node: dict[str, Any] = {"type": "text", "text": text}
    if bold:
        node["marks"] = [{"type": "strong"}]
    return node


def adf_section(name: str, value: str | list[str]) -> list[dict[str, Any]]:
    """`**절 이름**: 내용` 문단. 목록 값은 문단 뒤에 bulletList를 붙인다(컨벤션 4장)."""
    if isinstance(value, list):
        return [
            {"type": "paragraph", "content": [adf_text_node(name, bold=True), adf_text_node(":")]},
            {
                "type": "bulletList",
                "content": [
                    {
                        "type": "listItem",
                        "content": [{"type": "paragraph", "content": [adf_text_node(str(entry))]}],
                    }
                    for entry in value
                ],
            },
        ]
    return [{"type": "paragraph", "content": [adf_text_node(name, bold=True), adf_text_node(f": {value}")]}]


def adf_description(item: dict[str, Any]) -> dict[str, Any]:
    content: list[dict[str, Any]] = []
    body = item["body"]
    for name in SECTION_ORDER:
        if name in body:
            content.extend(adf_section(name, body[name]))
    content.extend(adf_section(AUTOMATION_SECTION, str(item["automation_id"])))
    return {"type": "doc", "version": 1, "content": content}


def adf_text(node: Any) -> str:
    """ADF 문서의 텍스트만 이어 붙인다. 검색 결과에 자동화 ID가 실제로 있는지 확인할 때 쓴다."""
    if isinstance(node, str):
        return node
    if isinstance(node, list):
        return " ".join(adf_text(child) for child in node)
    if isinstance(node, dict):
        if node.get("type") == "text":
            return str(node.get("text", ""))
        return " ".join(adf_text(child) for child in node.get("content", []))
    return ""


def resolve_parent(parent: str | None, items_by_id: dict[str, dict[str, Any]]) -> str | None:
    if not parent:
        return None
    if parent in items_by_id:
        jira_key = items_by_id[parent].get("jira_key")
        if not jira_key:
            raise PlanError(f"상위 에픽이 아직 생성되지 않았습니다: {parent}")
        return str(jira_key)
    return parent


def issue_fields(
    item: dict[str, Any],
    config: JiraConfig,
    items_by_id: dict[str, dict[str, Any]],
    issue_type_id: str,
    story_points_field: str = STORY_POINTS_FIELD,
    assignee_id: str | None = None,
    sprint_id: int | None = None,
) -> dict[str, Any]:
    """컨벤션 5장의 생성 요청 필드. 스프린트는 needs_sprint인 항목에만 호출자가 넘긴다."""
    fields: dict[str, Any] = {
        "project": {"key": config.project_key},
        "issuetype": {"id": issue_type_id},
        "summary": item["summary"],
        "description": adf_description(item),
        "priority": {"name": item["priority"]},
    }
    parent_key = resolve_parent(item.get("parent"), items_by_id)
    if parent_key:
        fields["parent"] = {"key": parent_key}
    if item["type"] in POINTED_TYPES:
        fields[story_points_field] = item["story_points"]
    if item.get("labels"):
        fields["labels"] = list(item["labels"])
    if assignee_id:
        fields["assignee"] = {"accountId": assignee_id}
    if sprint_id is not None:
        fields[SPRINT_FIELD] = sprint_id
    return fields


def needs_sprint(item: dict[str, Any]) -> bool:
    """5장. 에픽과 담당자 없는 항목은 백로그에 둔다."""
    return item["type"] != "에픽" and bool(item.get("assignee"))


# ---------------------------------------------------------------------------
# Jira 클라이언트
# ---------------------------------------------------------------------------

class JiraClient:
    def __init__(self, config: JiraConfig) -> None:
        self.config = config
        self._issue_types: list[dict[str, Any]] | None = None
        self._fields: list[dict[str, Any]] | None = None
        self._link_types: list[dict[str, Any]] | None = None
        self._account_id: str | None = None

    def request(self, path: str, method: str = "GET", payload: dict[str, Any] | None = None) -> Any:
        credentials = base64.b64encode(
            f"{self.config.email}:{self.config.api_token}".encode("utf-8")
        ).decode("ascii")
        request = Request(
            f"{self.config.base_url}{path}",
            data=(json.dumps(payload, ensure_ascii=False).encode("utf-8") if payload is not None else None),
            headers={
                "Accept": "application/json",
                "Authorization": f"Basic {credentials}",
                "Content-Type": "application/json",
            },
            method=method,
        )
        try:
            with urlopen(request, timeout=30) as response:
                body = response.read()
                return json.loads(body) if body else None
        except HTTPError as error:
            detail = error.read().decode("utf-8", errors="replace")
            raise PlanError(f"Jira API 오류 ({error.code}) {method} {path}: {detail[:500]}") from error
        except URLError as error:
            raise PlanError(f"Jira 연결 오류: {error.reason}") from error

    def create_issue(self, fields: dict[str, Any]) -> str:
        payload = self.request("/rest/api/3/issue", "POST", {"fields": fields})
        if not isinstance(payload, dict) or not payload.get("key"):
            raise PlanError("Jira 응답에 issue key가 없습니다.")
        return str(payload["key"])

    def get_current_account_id(self) -> str:
        if self._account_id is None:
            payload = self.request("/rest/api/3/myself")
            account_id = payload.get("accountId") if isinstance(payload, dict) else None
            if not account_id:
                raise PlanError("JIRA_EMAIL 인증 계정의 accountId를 확인하지 못했습니다.")
            self._account_id = str(account_id)
        return self._account_id

    def get_issue_types(self) -> list[dict[str, Any]]:
        if self._issue_types is None:
            project = quote(self.config.project_key, safe="")
            payload = self.request(f"/rest/api/3/issue/createmeta/{project}/issuetypes")
            issue_types = payload.get("issueTypes", []) if isinstance(payload, dict) else []
            if not issue_types:
                raise PlanError("프로젝트에서 생성 가능한 업무 유형을 찾지 못했습니다.")
            self._issue_types = issue_types
        return self._issue_types

    def resolve_issue_type_id(self, type_name: str) -> str:
        expected = ISSUE_TYPES[type_name]
        issue_types = self.get_issue_types()
        if any(str(entry.get("id")) == expected["id"] for entry in issue_types):
            return str(expected["id"])
        by_name = [
            entry for entry in issue_types if str(entry.get("name", "")).casefold() in expected["aliases"]
        ]
        if len(by_name) == 1:
            return str(by_name[0]["id"])
        available = ", ".join(f"{entry.get('name')}({entry.get('id')})" for entry in issue_types)
        raise PlanError(f"{type_name} 유형을 찾지 못했습니다. 생성 가능 유형: {available}")

    def get_fields(self) -> list[dict[str, Any]]:
        if self._fields is None:
            payload = self.request("/rest/api/3/field")
            if not isinstance(payload, list):
                raise PlanError("Jira 필드 목록 응답이 올바르지 않습니다.")
            self._fields = payload
        return self._fields

    def resolve_story_points_field(self) -> str:
        names = {str(field.get("id")): str(field.get("name", "")).casefold() for field in self.get_fields()}
        if names.get(STORY_POINTS_FIELD) in STORY_POINTS_FIELD_NAMES:
            return STORY_POINTS_FIELD
        matches = [field_id for field_id, name in names.items() if name in STORY_POINTS_FIELD_NAMES]
        if len(matches) == 1:
            return matches[0]
        raise PlanError(f"스토리 포인트 필드를 하나로 정하지 못했습니다: {', '.join(matches) or '없음'}")

    def resolve_assignee(self, value: str) -> str:
        if value == "me":
            return self.get_current_account_id()
        if "@" not in value and ACCOUNT_ID_PATTERN.fullmatch(value):
            return value
        payload = self.request("/rest/api/3/user/search?" + urlencode({"query": value}))
        users = [user for user in payload if user.get("accountId")] if isinstance(payload, list) else []
        if len(users) == 1:
            return str(users[0]["accountId"])
        raise PlanError(f"담당자를 하나로 정하지 못했습니다: {value} (검색 결과 {len(users)}개)")

    def get_active_sprint(self) -> dict[str, Any] | None:
        """프로젝트 scrum 보드의 진행 중인 스프린트. 없으면 None, 둘 이상이면 어느 것인지 정할 수 없어 중단한다."""
        project = quote(self.config.project_key, safe="")
        payload = self.request(f"/rest/agile/1.0/board?projectKeyOrId={project}&type=scrum")
        boards = payload.get("values", []) if isinstance(payload, dict) else []
        if not boards:
            raise PlanError(f"{self.config.project_key} 프로젝트의 scrum 보드를 찾지 못했습니다.")
        sprints: list[dict[str, Any]] = []
        for board in boards:
            payload = self.request(f"/rest/agile/1.0/board/{board['id']}/sprint?state=active")
            sprints.extend(payload.get("values", []) if isinstance(payload, dict) else [])
        if len(sprints) > 1:
            names = ", ".join(f"{sprint.get('name')}({sprint.get('id')})" for sprint in sprints)
            raise PlanError(f"진행 중인 스프린트가 여러 개라 하나로 정하지 못했습니다: {names}")
        return sprints[0] if sprints else None

    def _search(self, jql: str, fields: list[str], max_results: int) -> list[dict[str, Any]]:
        payload = self.request(
            "/rest/api/3/search/jql", "POST",
            {"jql": jql, "fields": fields, "maxResults": max_results},
        )
        issues = payload.get("issues", []) if isinstance(payload, dict) else []
        return issues if isinstance(issues, list) else []

    def search_automation_id(self, automation_id: str) -> list[dict[str, Any]]:
        """본문 검색으로 후보를 찾고, 본문 텍스트에 그 ID가 실제로 있는 항목만 돌려준다."""
        jql = f'project = "{self.config.project_key}" AND description ~ "\\"{automation_id}\\""'
        issues = self._search(jql, ["summary", "issuetype", "description"], 5)
        return [
            issue for issue in issues
            if automation_id in adf_text(issue.get("fields", {}).get("description"))
        ]

    def search_exact_summary(self, summary: str) -> list[dict[str, Any]]:
        phrase = summary.replace("\\", "\\\\").replace('"', '\\"')
        jql = f'project = "{self.config.project_key}" AND summary ~ "\\"{phrase}\\""'
        issues = self._search(jql, ["summary", "issuetype", "status"], 20)
        return [issue for issue in issues if issue.get("fields", {}).get("summary") == summary]

    def issue_exists(self, jira_key: str) -> bool:
        payload = self.request(f"/rest/api/3/issue/{quote(jira_key, safe='')}?fields=key")
        return isinstance(payload, dict) and payload.get("key") == jira_key

    def get_issue_links(self, jira_key: str) -> list[dict[str, Any]]:
        payload = self.request(f"/rest/api/3/issue/{quote(jira_key, safe='')}?fields=issuelinks")
        links = payload.get("fields", {}).get("issuelinks", []) if isinstance(payload, dict) else []
        return links if isinstance(links, list) else []

    def get_link_types(self) -> list[dict[str, Any]]:
        if self._link_types is None:
            payload = self.request("/rest/api/3/issueLinkType")
            types = payload.get("issueLinkTypes", []) if isinstance(payload, dict) else []
            if not types:
                raise PlanError("이슈 연결 유형을 찾지 못했습니다.")
            self._link_types = types
        return self._link_types

    def resolve_link_type(self, kind: str) -> str:
        spec = LINK_KINDS[kind]
        types = self.get_link_types()
        by_name = [entry for entry in types if str(entry.get("name", "")).casefold() == spec["name"]]
        by_inward = [entry for entry in types if str(entry.get("inward", "")).casefold() == spec["inward"]]
        for group in (by_name, by_inward):
            if len(group) == 1:
                return str(group[0]["name"])
        raise PlanError(f"'{spec['inward']}' 연결 유형을 하나로 정하지 못했습니다.")

    def create_link(self, type_name: str, inward_key: str, outward_key: str) -> None:
        """issueLink 생성. inwardIssue가 연결의 출발점이다. Blocks면 inward가 "blocks", outward가 "is blocked by" 쪽이다.
        2026-10-15에 S15P31E101-43 → 48 연결로 실제 확인했다."""
        self.request(
            "/rest/api/3/issueLink", "POST",
            {
                "type": {"name": type_name},
                "inwardIssue": {"key": inward_key},
                "outwardIssue": {"key": outward_key},
            },
        )


# ---------------------------------------------------------------------------
# 미리보기
# ---------------------------------------------------------------------------

def describe_parent(item: dict[str, Any], items_by_id: dict[str, dict[str, Any]]) -> str:
    parent = item.get("parent")
    if not parent:
        return "(없음)"
    if parent in items_by_id:
        key = items_by_id[parent].get("jira_key")
        return f"{key} (이 파일의 에픽 {parent})" if key else f"(이 파일의 에픽 {parent}, 생성 예정)"
    return str(parent)


def describe_links(item: dict[str, Any]) -> str:
    parts = []
    for kind, spec in LINK_KINDS.items():
        for ref in item.get(kind) or []:
            parts.append(f"{spec['inward']} {ref}")
    return "; ".join(parts) if parts else "(없음)"


def describe_ref(ref: str, items_by_id: dict[str, dict[str, Any]]) -> str:
    if ref in items_by_id:
        key = items_by_id[ref].get("jira_key")
        return str(key) if key else f"(생성 예정) {ref}"
    return ref


def render_links(items: list[dict[str, Any]], items_by_id: dict[str, dict[str, Any]]) -> str:
    """--apply가 걸 연결 전부. jira_key가 이미 있는 항목의 연결도 초안에 보여야 한다(컨벤션 10장 7항)."""
    lines = []
    for item in items:
        subject = describe_ref(item["id"], items_by_id)
        for kind, spec in LINK_KINDS.items():
            for ref in item.get(kind) or []:
                lines.append(f"- {subject} {spec['inward']} {describe_ref(ref, items_by_id)}")
    if not lines:
        return ""
    return "연결 예정(이미 있으면 건너뜀):\n" + "\n".join(lines) + "\n"


def render_draft(items: list[dict[str, Any]], items_by_id: dict[str, dict[str, Any]]) -> str:
    """컨벤션 10장 7항의 초안 표와 본문. AI가 사용자에게 그대로 보일 수 있는 마크다운이다."""
    if not items:
        return "생성할 Jira 업무 항목이 없습니다.\n"
    lines = [f"생성 예정: {len(items)}개", ""]
    for item in items:
        assignee = item.get("assignee")
        assignee_text = "인증 계정(me)" if assignee == "me" else (assignee or "(미지정)")
        rows = [
            ("유형", item["type"]),
            ("제목", item["summary"]),
            ("상위 항목", describe_parent(item, items_by_id)),
            ("담당자", assignee_text),
            ("스프린트", "진행 중인 스프린트" if needs_sprint(item) else
             "(백로그: 에픽)" if item["type"] == "에픽" else "(백로그: 담당자 없음)"),
            ("우선순위", item["priority"]),
            ("포인트", str(item["story_points"]) if item["type"] in POINTED_TYPES else "(에픽·스토리는 없음)"),
            ("레이블", ", ".join(item.get("labels") or []) or "(없음)"),
            ("선행·관련 연결", describe_links(item)),
            ("자동화 ID", str(item.get("automation_id") or "(미리보기에서 발급)")),
            ("Jira 키", str(item.get("jira_key") or "(생성 예정)")),
        ]
        lines.append(f"### {item['id']}")
        lines.append("")
        lines.append("| 항목 | 값 |")
        lines.append("| --- | --- |")
        lines.extend(f"| {name} | {value} |" for name, value in rows)
        lines.append("")
        for name in SECTION_ORDER:
            if name not in item["body"]:
                continue
            value = item["body"][name]
            if isinstance(value, list):
                lines.append(f"**{name}**:")
                lines.extend(f"- {entry}" for entry in value)
            else:
                lines.append(f"**{name}**: {value}")
        lines.append("")
    return "\n".join(lines)


# ---------------------------------------------------------------------------
# 생성과 연결
# ---------------------------------------------------------------------------

def restore_existing_keys(path: Path, plan: dict[str, Any], client: Any) -> None:
    for item in pending_items(plan):
        matches = client.search_automation_id(str(item["automation_id"]))
        if len(matches) > 1:
            keys = ", ".join(str(issue.get("key")) for issue in matches)
            raise PlanError(
                f"자동화 ID가 여러 Jira 항목에 있습니다: {item['automation_id']} ({keys}). "
                "사람이 정리한 뒤 다시 실행합니다."
            )
        if matches:
            item["jira_key"] = str(matches[0]["key"])
            save_plan(path, plan)
            print(f"기존 항목 확인: {item['id']} -> {item['jira_key']}")


def check_duplicate_summaries(items: list[dict[str, Any]], client: Any) -> None:
    for item in items:
        similar = client.search_exact_summary(str(item["summary"]))
        if similar:
            keys = ", ".join(str(issue.get("key")) for issue in similar)
            raise PlanError(
                f"같은 제목의 Jira 항목이 이미 있습니다: {item['summary']} ({keys}). "
                "기존 항목을 쓰려면 jira_key를 적고, 별개 항목이 맞으면 --allow-existing-summary를 명시합니다."
            )


def create_items(path: Path, plan: dict[str, Any], client: Any) -> int:
    items_by_id = {item["id"]: item for item in plan["items"]}
    pending = pending_items(plan)
    if not pending:
        return 0
    story_points_field = (
        client.resolve_story_points_field()
        if any(item["type"] != "에픽" for item in pending)
        else STORY_POINTS_FIELD
    )
    # 첫 생성 전에 조회해서, 스프린트를 정하지 못하면 아무것도 만들지 않는다
    wants_sprint = any(needs_sprint(item) for item in pending)
    sprint = client.get_active_sprint() if wants_sprint else None
    if wants_sprint and sprint is None:
        print("진행 중인 스프린트가 없어 담당자가 있는 항목도 백로그에 둡니다.")
    created = 0
    for item in pending:
        type_id = client.resolve_issue_type_id(item["type"])
        assignee_id = client.resolve_assignee(str(item["assignee"])) if item.get("assignee") else None
        sprint_id = int(sprint["id"]) if sprint and needs_sprint(item) else None
        fields = issue_fields(
            item, client.config, items_by_id, type_id, story_points_field, assignee_id, sprint_id
        )
        key = client.create_issue(fields)
        item["jira_key"] = key
        save_plan(path, plan)
        created += 1
        print(f"생성 완료: {item['id']} -> {key}" + (f" (스프린트: {sprint['name']})" if sprint_id else ""))
    return created


def link_targets(item: dict[str, Any], items_by_id: dict[str, dict[str, Any]], kind: str) -> list[str]:
    keys: list[str] = []
    for ref in item.get(kind) or []:
        if ref in items_by_id:
            key = items_by_id[ref].get("jira_key")
            if not key:
                raise PlanError(f"연결 대상이 아직 생성되지 않았습니다: {ref}")
            keys.append(str(key))
        else:
            keys.append(str(ref))
    return keys


def has_link(links: list[dict[str, Any]], type_name: str, other_key: str, kind: str) -> bool:
    """항목의 issuelinks에 같은 연결이 이미 있는지. 조회 결과에서 inwardIssue는 "이 항목을 막는 선행 항목"이다."""
    for link in links:
        if str(link.get("type", {}).get("name", "")).casefold() != type_name.casefold():
            continue
        inward = (link.get("inwardIssue") or {}).get("key")
        outward = (link.get("outwardIssue") or {}).get("key")
        if kind == "blocked_by" and inward == other_key:
            return True
        if kind == "relates_to" and other_key in (inward, outward):
            return True
    return False


def link_items(plan: dict[str, Any], client: Any) -> int:
    """모든 항목이 키를 받은 뒤 선행·관련 연결을 건다. 이미 있는 연결은 건너뛴다."""
    items_by_id = {item["id"]: item for item in plan["items"]}
    linked = 0
    for item in plan["items"]:
        wanted = {kind: link_targets(item, items_by_id, kind) for kind in LINK_KINDS if item.get(kind)}
        if not wanted:
            continue
        key = item.get("jira_key")
        if not key:
            raise PlanError(f"연결을 걸 항목이 아직 생성되지 않았습니다: {item['id']}")
        existing = client.get_issue_links(str(key))
        for kind, targets in wanted.items():
            type_name = client.resolve_link_type(kind)
            for other in targets:
                if has_link(existing, type_name, other, kind):
                    continue
                # 현재 항목이 "is blocked by" 쪽이므로 선행 항목을 inward, 현재 항목을 outward로 준다
                client.create_link(type_name, inward_key=other, outward_key=str(key))
                linked += 1
                print(f"연결 완료: {key} {LINK_KINDS[kind]['inward']} {other}")
    return linked


def apply_plan(path: Path, plan: dict[str, Any], client: Any, allow_existing_summary: bool = False) -> int:
    ensure_automation_ids(path, plan)
    restore_existing_keys(path, plan, client)
    pending = pending_items(plan)
    if not allow_existing_summary:
        check_duplicate_summaries(pending, client)
    created = create_items(path, plan, client)
    link_items(plan, client)
    return created


def verify_plan_issues(plan: dict[str, Any], client: Any) -> None:
    missing = [
        str(item.get("jira_key") or item["id"])
        for item in plan["items"]
        if not item.get("jira_key") or not client.issue_exists(str(item["jira_key"]))
    ]
    if missing:
        raise PlanError(f"Jira에서 생성 결과를 확인하지 못했습니다: {', '.join(missing)}")


def delete_temporary_plan(path: Path) -> None:
    resolved = path.resolve()
    try:
        resolved.relative_to(TEMP_PLAN_ROOT.resolve())
    except ValueError as error:
        raise PlanError(
            f"--delete-on-success는 {TEMP_PLAN_ROOT} 아래의 계획 파일에만 쓸 수 있습니다."
        ) from error
    resolved.unlink()
    print(f"임시 계획 삭제: {resolved}")


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------

def run_check(env_file: Path) -> None:
    load_dotenv(env_file)
    config = load_config()
    client = JiraClient(config)
    client.get_current_account_id()
    print(f"Jira 연결 성공: project={config.project_key}")
    names = {str(entry.get("id")): str(entry.get("name")) for entry in client.get_issue_types()}
    for type_name in ISSUE_TYPES:
        type_id = client.resolve_issue_type_id(type_name)
        print(f"업무 유형 {type_name}: id={type_id} name={names.get(type_id)}")
    print(f"스토리 포인트 필드: {client.resolve_story_points_field()}")
    for kind in LINK_KINDS:
        print(f"연결 유형 {LINK_KINDS[kind]['inward']}: {client.resolve_link_type(kind)}")
    sprint = client.get_active_sprint()
    print(f"진행 중인 스프린트: {sprint['id']} {sprint['name']}" if sprint else "진행 중인 스프린트: 없음")


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("--file", type=Path, help="Jira 계획 YAML 경로(.jira/tmp/<이름>.yml)")
    parser.add_argument(
        "--env-file", type=Path, default=ROOT / ".env", help="환경 변수 파일(기본: 저장소 루트 .env)"
    )
    parser.add_argument("--apply", action="store_true", help="미리보기 뒤 실제로 Jira 항목을 만들고 연결한다")
    parser.add_argument(
        "--check", action="store_true", help="Jira 연결, 유형 ID, 포인트 필드, 연결 유형을 확인한다(읽기 전용)"
    )
    parser.add_argument(
        "--allow-existing-summary", action="store_true", help="같은 제목의 항목이 있어도 별개 항목으로 만든다"
    )
    parser.add_argument(
        "--delete-on-success", action="store_true",
        help="모든 키를 Jira에서 확인한 뒤 .jira/tmp 아래의 계획 파일을 지운다",
    )
    return parser.parse_args(argv)


def setup_streams() -> None:
    """파이프로 출력해도 한글이 깨지지 않게 표준 출력과 오류를 UTF-8로 맞춘다."""
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")


def main(argv: list[str] | None = None) -> int:
    setup_streams()
    args = parse_args(argv)
    try:
        if args.check:
            if args.apply or args.file or args.allow_existing_summary or args.delete_on_success:
                raise PlanError("--check는 다른 실행 옵션과 함께 쓸 수 없습니다.")
            run_check(args.env_file)
            return 0
        if not args.file:
            raise PlanError("계획을 확인하거나 생성하려면 --file이 필요합니다.")
        if (args.allow_existing_summary or args.delete_on_success) and not args.apply:
            raise PlanError("--allow-existing-summary와 --delete-on-success는 --apply와 함께 써야 합니다.")
        plan = load_plan(args.file)
        ensure_automation_ids(args.file, plan)
        items_by_id = {item["id"]: item for item in plan["items"]}
        print(render_draft(pending_items(plan), items_by_id) + render_links(plan["items"], items_by_id), end="")
        if not args.apply:
            return 0
        load_dotenv(args.env_file)
        client = JiraClient(load_config())
        apply_plan(args.file, plan, client, args.allow_existing_summary)
        if args.delete_on_success:
            verify_plan_issues(plan, client)
            delete_temporary_plan(args.file)
        return 0
    except PlanError as error:
        print(f"오류: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
