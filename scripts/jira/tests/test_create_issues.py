"""create_issues.py의 네트워크 없는 검증. 플랜 S15P31E101-48 3장의 T1~T15와 S15P31E101-105 3장의 T18~T23, S15P31E101-153 3장의 T24~T28, S15P31E101-263 3장의 T29~T35에 대응한다."""

from __future__ import annotations

import copy
import os
from pathlib import Path

import pytest
import yaml

import create_issues as ci

AID = "jira-auto-" + "a" * 32


def epic_item(**overrides):
    item = {
        "id": "epic-1",
        "type": "에픽",
        "summary": "프로젝트 기반 정비",
        "priority": "Medium",
        "body": {
            "목적": "기반을 정비한다",
            "범위": ["REQ-NF-01"],
            "범위 밖": "기능 개발",
            "완료 조건": "하위 항목이 모두 병합된다",
            "리뷰": "C",
        },
    }
    item.update(overrides)
    return item


def story_item(**overrides):
    item = {
        "id": "story-1",
        "type": "스토리",
        "summary": "[MEMBER] 온보딩: 폰 온보딩 화면 (REQ-MEMBER-05)",
        "parent": "S15P31E101-28",
        "priority": "High",
        "body": {
            "배경": "온보딩이 없다",
            "목적": "회원은 온보딩을 마칠 수 있다",
            "범위": ["S15P31E101-201 저장 기반", "S15P31E101-202 온보딩 API", "S15P31E101-203 폰 화면"],
            "범위 밖": "프로필 수정",
            "완료 조건": ["연결된 작업이 모두 완료된다", "REQ-MEMBER-05 인수 조건 시연"],
        },
    }
    item.update(overrides)
    return item


def task_item(**overrides):
    item = {
        "id": "task-1",
        "type": "작업",
        "summary": "[tools] Jira 업무 생성 스크립트 도입",
        "parent": "S15P31E101-2",
        "priority": "Medium",
        "story_points": 3,
        "body": {
            "배경": "MCP 커넥터가 끊긴다",
            "목적": "스크립트로 항목을 만든다",
            "범위": ["스크립트", "테스트"],
            "완료 조건": ["pytest가 통과한다"],
            "판정 예상": "표준",
        },
    }
    item.update(overrides)
    return item


def bug_item(**overrides):
    item = {
        "id": "bug-1",
        "type": "버그",
        "summary": "[android] 온보딩 중 앱을 종료하고 다시 실행하면 홈으로 들어간다",
        "priority": "Highest",
        "story_points": 2,
        "body": {
            "재현 절차": ["카카오로 로그인한다", "온보딩 중 앱을 종료한다", "앱을 다시 실행한다"],
            "기대 결과": "온보딩 화면이 다시 보인다 (REQ-MEMBER-07)",
            "실제 결과": "홈 화면이 보인다",
            "환경": "Galaxy S23, main 7dcedd9",
            "완료 조건": "위 절차에서 온보딩 화면이 보인다",
        },
    }
    item.update(overrides)
    return item


def validate(*items):
    ci.validate_items([copy.deepcopy(item) for item in items])


def write_plan(tmp_path: Path, *items) -> Path:
    path = tmp_path / ".jira" / "tmp" / "plan.yml"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(
        yaml.safe_dump({"items": [copy.deepcopy(item) for item in items]}, allow_unicode=True, sort_keys=False),
        encoding="utf-8",
    )
    return path


def read_plan(path: Path) -> dict:
    return yaml.safe_load(path.read_text(encoding="utf-8"))


class FakeClient:
    """apply_plan이 쓰는 메서드만 가진 가짜 클라이언트. 호출을 기록한다."""

    def __init__(self, automation=None, summaries=None, links=None, sprint=None):
        self.config = ci.JiraConfig("https://example.atlassian.net", "S15P31E101", "user@example.com", "token")
        self.automation = automation or {}
        self.summaries = summaries or {}
        self.links = links or {}
        self.created: list[tuple[str, dict]] = []
        self.link_calls: list[tuple[str, str, str]] = []
        self._next = 100
        self.sprint = {"id": 59163, "name": "스프린트 3"} if sprint is None else sprint
        self.sprint_lookups = 0

    def get_current_account_id(self):
        return "712020:me"

    def resolve_issue_type_id(self, type_name):
        return ci.ISSUE_TYPES[type_name]["id"]

    def resolve_story_points_field(self):
        return ci.STORY_POINTS_FIELD

    def resolve_assignee(self, value):
        return "712020:me" if value == "me" else value

    def get_active_sprint(self):
        self.sprint_lookups += 1
        if isinstance(self.sprint, Exception):
            raise self.sprint
        return self.sprint or None

    def search_automation_id(self, automation_id):
        return self.automation.get(automation_id, [])

    def search_exact_summary(self, summary):
        return self.summaries.get(summary, [])

    def create_issue(self, fields):
        self._next += 1
        key = f"S15P31E101-{self._next}"
        self.created.append((key, fields))
        return key

    def get_issue_links(self, key):
        return self.links.get(key, [])

    def resolve_link_type(self, kind):
        return {"blocked_by": "Blocks", "relates_to": "Relates"}[kind]

    def create_link(self, type_name, inward_key, outward_key):
        self.link_calls.append((type_name, inward_key, outward_key))

    def issue_exists(self, key):
        return True


class StubClient(ci.JiraClient):
    """HTTP 대신 미리 정한 응답을 돌려주는 실제 클라이언트."""

    def __init__(self, responses: dict):
        super().__init__(ci.JiraConfig("https://example.atlassian.net", "S15P31E101", "user@example.com", "token"))
        self.responses = responses
        self.calls: list[str] = []

    def request(self, path, method="GET", payload=None):
        self.calls.append(path)
        for prefix, value in self.responses.items():
            if path.startswith(prefix):
                if isinstance(value, Exception):
                    raise value
                return value
        raise AssertionError(f"예상하지 않은 호출: {path}")


# T1
@pytest.mark.parametrize(
    "make, type_name",
    [(epic_item, "에픽"), (story_item, "스토리"), (task_item, "작업"), (bug_item, "버그")],
)
def test_required_sections_per_type(make, type_name):
    validate(make())
    for section in ci.SECTION_RULES[type_name]["required"]:
        item = make()
        del item["body"][section]
        with pytest.raises(ci.PlanError, match=section):
            validate(item)


# T2
def test_type_specific_field_rules():
    with pytest.raises(ci.PlanError, match="story_points"):
        validate(epic_item(story_points=3))
    with pytest.raises(ci.PlanError, match="parent"):
        validate(epic_item(parent="S15P31E101-1"))
    with pytest.raises(ci.PlanError, match="parent"):
        validate(task_item(parent=None))
    with pytest.raises(ci.PlanError, match="parent"):
        validate(story_item(parent=None))
    validate(bug_item())
    validate(bug_item(parent="S15P31E101-28"))


# T3
def test_story_points_priority_labels_sets():
    with pytest.raises(ci.PlanError, match="story_points"):
        validate(task_item(story_points=13))
    with pytest.raises(ci.PlanError, match="priority"):
        validate(task_item(priority="Lowest"))
    with pytest.raises(ci.PlanError, match="priority"):
        validate(task_item(priority=None))
    with pytest.raises(ci.PlanError, match="labels"):
        validate(task_item(labels=["auto"]))
    validate(task_item(labels=["spike"]))
    unknown = task_item()
    unknown["body"]["메모"] = "x"
    with pytest.raises(ci.PlanError, match="알 수 없는 절"):
        validate(unknown)
    not_allowed = task_item()
    not_allowed["body"]["리뷰"] = "D"
    with pytest.raises(ci.PlanError, match="쓰지 않는 절"):
        validate(not_allowed)
    with pytest.raises(ci.PlanError, match="마침표"):
        validate(task_item(summary="[tools] 문장으로 끝난다."))
    with pytest.raises(ci.PlanError, match="제목이 중복"):
        validate(task_item(), task_item(id="task-2"))
    normalized = [task_item(type="Task", priority="medium")]
    ci.validate_items(normalized)
    assert normalized[0]["type"] == "작업" and normalized[0]["priority"] == "Medium"


# T4
def test_local_parent_must_be_epic_declared_first():
    with pytest.raises(ci.PlanError, match="먼저 선언"):
        validate(task_item(parent="epic-1"), epic_item())
    with pytest.raises(ci.PlanError, match="에픽이어야"):
        validate(task_item(id="task-2", parent="S15P31E101-2"), task_item(parent="task-2"))
    validate(epic_item(), task_item(parent="epic-1"))


# T5
def test_issue_fields_for_task():
    item = task_item(automation_id=AID, labels=["spike"])
    config = FakeClient().config
    fields = ci.issue_fields(item, config, {"task-1": item}, "10002", "customfield_10031", None)
    assert fields["project"] == {"key": "S15P31E101"}
    assert fields["issuetype"] == {"id": "10002"}
    assert fields["summary"] == "[tools] Jira 업무 생성 스크립트 도입"
    assert fields["parent"] == {"key": "S15P31E101-2"}
    assert fields["priority"] == {"name": "Medium"}
    assert fields["customfield_10031"] == 3
    assert fields["labels"] == ["spike"]
    assert "assignee" not in fields
    assert "customfield_10020" not in fields  # 스프린트는 호출자가 넘길 때만 넣는다
    with_assignee = ci.issue_fields(item, config, {"task-1": item}, "10002", assignee_id="712020:me")
    assert with_assignee["assignee"] == {"accountId": "712020:me"}
    epic = epic_item(automation_id=AID)
    epic_fields = ci.issue_fields(epic, config, {"epic-1": epic}, "10000")
    assert "customfield_10031" not in epic_fields and "parent" not in epic_fields


# T6
def test_adf_body_order_and_lists():
    item = task_item(automation_id=AID)
    item["body"] = {"판정 예상": "표준", "완료 조건": ["a", "b"], "목적": "p", "배경": "b", "범위": "s"}
    doc = ci.adf_description(item)
    paragraphs = [node for node in doc["content"] if node["type"] == "paragraph"]
    assert [node["content"][0]["text"] for node in paragraphs] == ["배경", "목적", "범위", "완료 조건", "판정 예상", "자동화 ID"]
    assert all(node["content"][0]["marks"] == [{"type": "strong"}] for node in paragraphs)
    assert doc["content"][0]["content"][1]["text"] == ": b"
    done_index = next(i for i, node in enumerate(doc["content"]) if node["type"] == "paragraph" and node["content"][0]["text"] == "완료 조건")
    assert doc["content"][done_index]["content"][1]["text"] == ":"
    bullets = doc["content"][done_index + 1]
    assert bullets["type"] == "bulletList" and len(bullets["content"]) == 2
    assert doc["content"][-1]["content"][1]["text"] == f": {AID}"
    assert AID in ci.adf_text(doc)


# T7
def test_apply_restores_existing_key_by_automation_id(tmp_path):
    path = write_plan(tmp_path, task_item(automation_id=AID))
    plan = ci.load_plan(path)
    client = FakeClient(automation={AID: [{"key": "S15P31E101-77", "fields": {}}]})
    assert ci.apply_plan(path, plan, client) == 0
    assert client.created == []
    assert plan["items"][0]["jira_key"] == "S15P31E101-77"
    assert read_plan(path)["items"][0]["jira_key"] == "S15P31E101-77"


# T8
def test_apply_stops_on_duplicate_automation_id(tmp_path):
    path = write_plan(tmp_path, task_item(automation_id=AID))
    plan = ci.load_plan(path)
    client = FakeClient(automation={AID: [{"key": "S15P31E101-77"}, {"key": "S15P31E101-78"}]})
    with pytest.raises(ci.PlanError, match="여러 Jira 항목"):
        ci.apply_plan(path, plan, client)
    assert client.created == []
    assert read_plan(path)["items"][0].get("jira_key") is None


# T9
def test_apply_blocks_same_summary_unless_allowed(tmp_path):
    path = write_plan(tmp_path, task_item())
    plan = ci.load_plan(path)
    client = FakeClient(summaries={"[tools] Jira 업무 생성 스크립트 도입": [{"key": "S15P31E101-5"}]})
    with pytest.raises(ci.PlanError, match="같은 제목"):
        ci.apply_plan(path, plan, client)
    assert client.created == []
    assert ci.apply_plan(path, plan, client, allow_existing_summary=True) == 1
    assert len(client.created) == 1


def create_epic_and_two_tasks(tmp_path: Path) -> tuple[Path, FakeClient, list[str]]:
    second = task_item(
        id="task-2", parent="epic-1", summary="[tools] 두 번째 작업",
        blocked_by=["task-1"], relates_to=["S15P31E101-19"],
    )
    path = write_plan(tmp_path, epic_item(), task_item(parent="epic-1"), second)
    plan = ci.load_plan(path)
    client = FakeClient()
    assert ci.apply_plan(path, plan, client) == 3
    return path, client, [key for key, _ in client.created]


# T10
def test_apply_creates_in_order_and_links(tmp_path):
    path, client, keys = create_epic_and_two_tasks(tmp_path)
    summaries = [fields["summary"] for _, fields in client.created]
    assert summaries == ["프로젝트 기반 정비", "[tools] Jira 업무 생성 스크립트 도입", "[tools] 두 번째 작업"]
    assert client.created[1][1]["parent"] == {"key": keys[0]}
    assert client.created[2][1]["parent"] == {"key": keys[0]}
    assert "customfield_10031" not in client.created[0][1]
    assert client.created[1][1]["customfield_10031"] == 3
    # 선행 항목이 inward(blocks 쪽), 현재 항목이 outward(is blocked by 쪽)
    assert client.link_calls == [("Blocks", keys[1], keys[2]), ("Relates", "S15P31E101-19", keys[2])]
    saved = read_plan(path)
    assert [item["jira_key"] for item in saved["items"]] == keys
    assert all(ci.AUTOMATION_ID_PATTERN.fullmatch(item["automation_id"]) for item in saved["items"])


# T11
def test_apply_retry_skips_created_and_existing_links(tmp_path):
    path, _, keys = create_epic_and_two_tasks(tmp_path)
    plan = ci.load_plan(path)
    client = FakeClient(links={keys[2]: [
        {"type": {"name": "Blocks"}, "inwardIssue": {"key": keys[1]}},
        {"type": {"name": "Relates"}, "outwardIssue": {"key": "S15P31E101-19"}},
    ]})
    assert ci.apply_plan(path, plan, client) == 0
    assert client.created == []
    assert client.link_calls == []
    partial = FakeClient(links={keys[2]: [{"type": {"name": "Blocks"}, "outwardIssue": {"key": keys[1]}}]})
    ci.apply_plan(path, ci.load_plan(path), partial)
    assert partial.link_calls == [("Blocks", keys[1], keys[2]), ("Relates", "S15P31E101-19", keys[2])]


# T12
def test_delete_only_under_tmp(tmp_path, monkeypatch):
    outside = tmp_path / "plan.yml"
    outside.write_text("items: []\n", encoding="utf-8")
    with pytest.raises(ci.PlanError, match=".jira"):
        ci.delete_temporary_plan(outside)
    assert outside.exists()
    monkeypatch.setattr(ci, "TEMP_PLAN_ROOT", tmp_path / ".jira" / "tmp")
    inside = write_plan(tmp_path, task_item())
    ci.delete_temporary_plan(inside)
    assert not inside.exists()


# T13
def test_load_config_and_dotenv(tmp_path, monkeypatch):
    for key in ci.REQUIRED_ENV:
        monkeypatch.delenv(key, raising=False)
    with pytest.raises(ci.PlanError, match="JIRA_BASE_URL"):
        ci.load_config()
    env = tmp_path / ".env"
    env.write_text(
        "# comment\nJIRA_BASE_URL=http://example.atlassian.net\nJIRA_PROJECT_KEY=S15P31E101\n"
        "JIRA_EMAIL=user@example.com\nJIRA_API_TOKEN='secret'\n",
        encoding="utf-8",
    )
    monkeypatch.setenv("JIRA_PROJECT_KEY", "OTHER")
    ci.load_dotenv(env)
    assert os.environ["JIRA_PROJECT_KEY"] == "OTHER"
    assert os.environ["JIRA_API_TOKEN"] == "secret"
    with pytest.raises(ci.PlanError, match="https"):
        ci.load_config()
    monkeypatch.setenv("JIRA_BASE_URL", "https://example.atlassian.net/")
    config = ci.load_config()
    assert config.base_url == "https://example.atlassian.net"
    assert config.project_key == "OTHER"
    broken = tmp_path / "broken.env"
    broken.write_text("NOEQUALS\n", encoding="utf-8")
    with pytest.raises(ci.PlanError, match="KEY=VALUE"):
        ci.load_dotenv(broken)


# T14
def test_assignee_resolution():
    client = StubClient({
        "/rest/api/3/myself": {"accountId": "712020:me"},
        "/rest/api/3/user/search": [{"accountId": "5b10ac8d82e05b22cc7d4ef5"}],
    })
    assert client.resolve_assignee("me") == "712020:me"
    account = "712020:ee4b9b36-c47e-49e3-8b12-7cfdebc600d1"
    assert client.resolve_assignee(account) == account
    assert not any(call.startswith("/rest/api/3/user/search") for call in client.calls)
    assert client.resolve_assignee("someone@example.com") == "5b10ac8d82e05b22cc7d4ef5"
    empty = StubClient({"/rest/api/3/user/search": []})
    with pytest.raises(ci.PlanError, match="담당자"):
        empty.resolve_assignee("nobody@example.com")


# T15
def test_preview_renders_draft_table():
    item = task_item(automation_id=AID, labels=["spike"], blocked_by=["S15P31E101-29"])
    out = ci.render_draft([item], {"task-1": item})
    for row in (
        "| 유형 | 작업 |",
        "| 제목 | [tools] Jira 업무 생성 스크립트 도입 |",
        "| 상위 항목 | S15P31E101-2 |",
        "| 담당자 | (미지정) |",
        "| 스프린트 | (백로그: 담당자 없음) |",
        "| 우선순위 | Medium |",
        "| 포인트 | 3 |",
        "| 레이블 | spike |",
        "| 선행·관련 연결 | is blocked by S15P31E101-29 |",
        f"| 자동화 ID | {AID} |",
        "| Jira 키 | (생성 예정) |",
    ):
        assert row in out
    assert "**배경**: MCP 커넥터가 끊긴다" in out
    assert "**범위**:\n- 스크립트\n- 테스트" in out
    assert ci.render_draft([], {}).startswith("생성할 Jira 업무 항목이 없습니다")
    existing = task_item(
        id="task-2", summary="[tools] 기존 항목", jira_key="S15P31E101-50", relates_to=["S15P31E101-9", "task-1"]
    )
    links = ci.render_links([item, existing], {"task-1": item, "task-2": existing})
    assert links.startswith("연결 예정")
    assert "- (생성 예정) task-1 is blocked by S15P31E101-29" in links
    assert "- S15P31E101-50 relates to S15P31E101-9" in links
    assert "- S15P31E101-50 relates to (생성 예정) task-1" in links
    assert ci.render_links([task_item()], {"task-1": task_item()}) == ""
    # T35
    assigned = task_item(assignee="me")
    assert "| 스프린트 | 진행 중인 스프린트 |" in ci.render_draft([assigned], {"task-1": assigned})
    epic = epic_item(assignee="me")
    assert "| 스프린트 | (백로그: 에픽) |" in ci.render_draft([epic], {"epic-1": epic})


# T16 (리뷰 F2 반영)
def test_real_client_search_filters_and_verify(tmp_path):
    with_id = {
        "key": "S15P31E101-7",
        "fields": {"summary": "a", "description": ci.adf_description(task_item(automation_id=AID))},
    }
    without_id = {
        "key": "S15P31E101-8",
        "fields": {"summary": "a", "description": {"type": "doc", "version": 1, "content": []}},
    }
    client = StubClient({"/rest/api/3/search/jql": {"issues": [with_id, without_id]}})
    assert [issue["key"] for issue in client.search_automation_id(AID)] == ["S15P31E101-7"]
    exact = {"key": "S15P31E101-1", "fields": {"summary": "Jira 업무 생성 스크립트 도입"}}
    longer = {"key": "S15P31E101-2", "fields": {"summary": "Jira 업무 생성 스크립트 도입 검토"}}
    client = StubClient({"/rest/api/3/search/jql": {"issues": [longer, exact]}})
    assert [issue["key"] for issue in client.search_exact_summary("Jira 업무 생성 스크립트 도입")] == [
        "S15P31E101-1"
    ]
    path = write_plan(
        tmp_path,
        task_item(jira_key="S15P31E101-1"),
        task_item(id="task-2", summary="[tools] 둘째", jira_key="S15P31E101-2"),
    )
    plan = ci.load_plan(path)
    client = StubClient({
        "/rest/api/3/issue/S15P31E101-1?": {"key": "S15P31E101-1"},
        "/rest/api/3/issue/S15P31E101-2?": ci.PlanError("Jira API 오류 (404)"),
    })
    with pytest.raises(ci.PlanError, match="404"):
        ci.verify_plan_issues(plan, client)
    assert path.exists()


# T17 (리뷰 P4 반영)
def test_broken_yaml_is_plan_error(tmp_path):
    path = tmp_path / "broken.yml"
    path.write_text("items:\n  - id: [unclosed\n", encoding="utf-8")
    with pytest.raises(ci.PlanError, match="YAML"):
        ci.load_plan(path)


# T18
def test_story_has_no_points():
    validate(story_item())
    with pytest.raises(ci.PlanError, match="story_points"):
        validate(story_item(story_points=5))
    with pytest.raises(ci.PlanError, match="story_points"):
        validate(task_item(story_points=None))
    with pytest.raises(ci.PlanError, match="story_points"):
        validate(bug_item(story_points=None))


# T19
def test_story_fields_omit_points():
    story = story_item(automation_id=AID)
    config = FakeClient().config
    fields = ci.issue_fields(story, config, {"story-1": story}, "10001")
    assert "customfield_10031" not in fields
    assert "| 포인트 | (에픽·스토리는 없음) |" in ci.render_draft([story], {"story-1": story})
    task = task_item(automation_id=AID)
    assert ci.issue_fields(task, config, {"task-1": task}, "10002")["customfield_10031"] == 3


# T20
def test_story_body_has_no_judgement():
    assert "판정 예상" not in ci.SECTION_RULES["스토리"]["required"]
    judged = story_item()
    judged["body"]["판정 예상"] = "표준"
    with pytest.raises(ci.PlanError, match="쓰지 않는 절"):
        validate(judged)


# T21
def test_surface_label_required():
    with pytest.raises(ci.PlanError, match="표면 라벨"):
        validate(task_item(summary="Jira 업무 생성 스크립트 도입"))
    with pytest.raises(ci.PlanError, match="표면 라벨"):
        validate(bug_item(summary="온보딩 중 앱을 종료하고 다시 실행하면 홈으로 들어간다"))
    with pytest.raises(ci.PlanError, match="표면 라벨"):
        validate(task_item(summary="[tools]Jira 업무 생성 스크립트 도입"))


# T22
@pytest.mark.parametrize("summary", [
    "[frontend] 화면", "[backend·android] 화면", "[backend·backend] API", "[contracts] 재생성", "[] 빈 라벨",
    "[Backend] 대문자",
])
def test_surface_label_vocabulary_and_order_rejected(summary):
    with pytest.raises(ci.PlanError, match="표면 라벨"):
        validate(task_item(summary=summary))


@pytest.mark.parametrize("summary", [
    "[android·backend] 당일 식사 수정·삭제 (REQ-MEAL-09)", "[chore] 기획 발표 자료 준비", "[docs·tools] 컨벤션과 스크립트",
    "[ai·ml] 분류기 서빙: MLflow 등록 스크립트, onnxruntime 로더",
])
def test_surface_label_vocabulary_and_order_accepted(summary):
    validate(task_item(summary=summary))


# T23, T28
@pytest.mark.parametrize("summary", ["[docs] 프로젝트 기반 정비", "[MEMBER] Member MVP1: 소셜 로그인"])
def test_epic_has_no_label(summary):
    with pytest.raises(ci.PlanError, match="라벨"):
        validate(epic_item(summary=summary))


# T24
def test_story_domain_label_required():
    with pytest.raises(ci.PlanError, match="도메인 라벨"):
        validate(story_item(summary="온보딩: 폰 온보딩 화면 (REQ-MEMBER-05)"))


# T25
@pytest.mark.parametrize("summary", [
    "[Meal] 당일 식사 수정·삭제", "[meal] 당일 식사 수정·삭제", "[android·backend] 온보딩 (REQ-MEMBER-05)",
    "[MEAL·COACH] 하루 합계", "[NF] 응답 시간", "[] 빈 라벨", "[MEAL]당일 식사 수정·삭제",
])
def test_story_domain_label_rejected(summary):
    with pytest.raises(ci.PlanError, match="도메인 라벨"):
        validate(story_item(summary=summary))


# T26
@pytest.mark.parametrize("summary", [
    "[MEAL] 당일 식사 수정·삭제 (REQ-MEAL-09)", "[COACH] 체중 기록: 오늘 체중 입력·수정, 기간별 목록 (REQ-COACH-10)",
    "[HOME] 홈 화면 오늘 요약",
])
def test_story_domain_label_accepted(summary):
    validate(story_item(summary=summary))


# T27
def test_task_rejects_domain_label():
    with pytest.raises(ci.PlanError, match="표면 라벨"):
        validate(task_item(summary="[MEAL] 당일 식사 수정·삭제 API"))


# T29
def test_issue_fields_sprint():
    item = task_item(automation_id=AID)
    config = FakeClient().config
    fields = ci.issue_fields(item, config, {"task-1": item}, "10002", sprint_id=59163)
    assert fields[ci.SPRINT_FIELD] == 59163


# T30
def test_apply_puts_assigned_items_in_active_sprint(tmp_path, capsys):
    path = write_plan(
        tmp_path,
        epic_item(assignee="me"),
        task_item(parent="epic-1", assignee="me"),
        task_item(id="task-2", parent="epic-1", summary="[tools] 담당자 없는 작업"),
    )
    client = FakeClient()
    assert ci.apply_plan(path, ci.load_plan(path), client) == 3
    assert [ci.SPRINT_FIELD in fields for _, fields in client.created] == [False, True, False]
    assert client.created[1][1][ci.SPRINT_FIELD] == 59163
    assert client.sprint_lookups == 1
    assert "(스프린트: 스프린트 3)" in capsys.readouterr().out


# T31
def test_apply_without_active_sprint_keeps_backlog(tmp_path, capsys):
    path = write_plan(tmp_path, task_item(assignee="me"))
    client = FakeClient(sprint={})
    assert ci.apply_plan(path, ci.load_plan(path), client) == 1
    assert ci.SPRINT_FIELD not in client.created[0][1]
    assert "진행 중인 스프린트가 없어" in capsys.readouterr().out


# T32
def test_apply_stops_on_multiple_active_sprints(tmp_path):
    path = write_plan(tmp_path, task_item(assignee="me"))
    client = FakeClient(sprint=ci.PlanError("진행 중인 스프린트가 여러 개"))
    with pytest.raises(ci.PlanError, match="여러 개"):
        ci.apply_plan(path, ci.load_plan(path), client)
    assert client.created == []


# T33
def test_apply_skips_sprint_lookup_without_assigned_items(tmp_path):
    path = write_plan(tmp_path, epic_item(assignee="me"), task_item(parent="epic-1"))
    client = FakeClient()
    ci.apply_plan(path, ci.load_plan(path), client)
    assert client.sprint_lookups == 0


# T34
def test_real_client_active_sprint():
    board = {"/rest/agile/1.0/board?": {"values": [{"id": 16662}]}}
    active = {"id": 59163, "name": "스프린트 3", "state": "active"}
    client = StubClient({**board, "/rest/agile/1.0/board/16662/sprint?state=active": {"values": [active]}})
    assert client.get_active_sprint() == active
    assert client.calls[0] == "/rest/agile/1.0/board?projectKeyOrId=S15P31E101&type=scrum"
    client = StubClient({**board, "/rest/agile/1.0/board/16662/sprint?state=active": {"values": []}})
    assert client.get_active_sprint() is None
    client = StubClient({**board, "/rest/agile/1.0/board/16662/sprint?state=active": {"values": [active, active]}})
    with pytest.raises(ci.PlanError, match="여러 개"):
        client.get_active_sprint()
    with pytest.raises(ci.PlanError, match="scrum 보드"):
        StubClient({"/rest/agile/1.0/board?": {"values": []}}).get_active_sprint()
