# Jira 업무 항목 생성 스크립트

YAML 계획을 검토한 뒤 Jira Cloud REST API로 에픽·스토리·작업·버그를 만들고 선행·관련 연결을 건다.
기본 실행은 미리보기다. `--apply`를 명시한 경우에만 Jira를 변경한다.
항목의 유형, 제목, 본문, 필드 규칙은 [Jira 컨벤션](../../convention/jira-convention.md)이 기준이다.
이 스크립트는 그 규칙에 어긋나는 계획을 미리보기 단계에서 거부한다.
MCP 커넥터와 달리 개인 API 토큰으로 호출하므로 커넥터 세션이 끊겨도 쓸 수 있다.

```text
새 개발 작업 또는 생성 요청 → 중복 확인 → 임시 계획 작성 → 미리보기 검증 → --apply 생성·연결 → Jira 재조회 → 임시 파일 삭제
```

## 최초 설정

Python 3.11 이상과 PyYAML이 필요하다.

```bash
python -m pip install -r scripts/jira/requirements.txt
```

저장소 루트의 `.env.example`을 `.env`로 복사하고 개인 Atlassian 계정 값을 넣는다.
API 토큰은 https://id.atlassian.com/manage-profile/security/api-tokens 에서 발급한다.
`.env`와 토큰은 커밋하거나 공유하지 않는다([Secret 관리 규칙](../../docs/secret-environment-variables.md)).

| 변수 | 값 |
| --- | --- |
| `JIRA_BASE_URL` | `https://ssafy.atlassian.net` |
| `JIRA_PROJECT_KEY` | `S15P31E101` |
| `JIRA_EMAIL` | 개인 Atlassian 이메일 |
| `JIRA_API_TOKEN` | 개인 API 토큰 |

연결과 프로젝트 설정을 읽기 전용으로 확인한다. 유형 ID, 스토리 포인트 필드, 연결 유형, 진행 중인 스프린트가 출력되면 준비가 끝난 것이다.

```bash
python scripts/jira/create_issues.py --check
```

## 계획 파일

신규 계획은 Git이 추적하지 않는 `.jira/tmp/<이름>.yml`에 쓴다. 계획 파일은 생성 요청을 검토하고 실패 시
재시도하기 위한 임시 입력이다. 업무 정보의 기준은 Jira다.

```yaml
items:
  - id: jira-script                  # 이 파일 안의 고유 식별자
    type: 작업                        # 에픽 | 스토리 | 작업 | 버그
    summary: "[tools] Jira 업무 항목 생성 스크립트 도입"
    parent: S15P31E101-2              # 스토리·작업 필수. 에픽 키 또는 이 파일의 에픽 id
    priority: Medium                  # 필수. Highest | High | Medium | Low
    story_points: 3                   # 작업·버그 필수, 에픽·스토리 금지. 1 | 2 | 3 | 5 | 8
    assignee: me                      # 선택. me | accountId | 이메일
    labels: []                        # 선택. spike | followup
    blocked_by: [S15P31E101-43]       # 선택. is blocked by 로 연결
    relates_to: [S15P31E101-19]       # 선택. relates to 로 연결
    body:                             # 절 이름은 컨벤션 4장. 값은 문자열 또는 목록
      배경: "MCP 커넥터의 세션이 끊기면 AI가 Jira 항목을 만들지 못한다"
      목적: "개인 API 토큰으로 Jira 항목을 만들 수 있다"
      범위:
        - "scripts/jira/create_issues.py"
        - "네트워크 없는 pytest"
      완료 조건:
        - "미리보기로 초안을 확인한 뒤 --apply로 항목이 생긴다"
      판정 예상: "표준. 트리거 없음"
    jira_key:                         # 생성 결과. 값이 있으면 다시 만들지 않는다
    automation_id:                    # 미리보기가 발급한다. 직접 쓰지 않는다
```

| 필드 | 필수 | 설명 |
| --- | --- | --- |
| `id` | O | 파일 안에서 고유한 식별자. `parent`, `blocked_by`, `relates_to`가 이 값으로 같은 파일의 항목을 가리킬 수 있다 |
| `type` | O | `에픽`, `스토리`, `작업`, `버그`. 영어 이름(`Epic`, `Story`, `Task`, `Bug`)도 받는다. 하위 작업은 쓰지 않는다 |
| `summary` | O | [컨벤션 3장](../../convention/jira-convention.md) 형식. 끝에 마침표를 붙이지 않는다. 시작 라벨은 표 아래에 적었다 |
| `parent` | 스토리·작업 O | 에픽 키, 또는 같은 파일에서 먼저 선언한 에픽의 `id`. 에픽에는 쓰지 않는다. 버그는 선택 |
| `priority` | O | `Highest`, `High`, `Medium`, `Low`. `Lowest`와 누락은 거부한다(7장) |
| `story_points` | 작업·버그 O | `1`, `2`, `3`, `5`, `8` 중 하나(6장). 에픽과 스토리에는 쓰지 않는다 |
| `assignee` | X | `me`는 인증 계정, 그 밖은 accountId 또는 이메일. 비우면 미지정으로 둔다. 값이 있는 에픽 밖 항목은 진행 중인 스프린트에 들어간다(5장) |
| `labels` | X | `spike`, `followup`만(8장) |
| `blocked_by` | X | 선행 항목. 키 또는 같은 파일의 `id`. 이 항목이 `is blocked by`, 선행 항목이 `blocks`가 되도록 연결한다 |
| `relates_to` | X | 관련 항목. `relates to`로 연결한다 |
| `body` | O | 절 이름을 키로 하는 매핑. 유형별 필수·선택 절은 아래 표 |
| `jira_key` | X | 생성 결과. 기존 항목을 쓰려면 직접 적는다 |
| `automation_id` | X | 재시도 식별자. 미리보기가 발급해 저장한다 |

`summary`의 시작 라벨은 유형마다 다르다.

- 작업·버그: 표면 라벨(`[backend] `, `[android·backend] ` 등)로 시작한다.
- 스토리: 도메인 라벨 하나(`[MEAL] `, `[COACH] ` 등)로 시작한다.
- 에픽: 라벨을 붙이지 않는다.

유형별 본문 절([컨벤션 4장](../../convention/jira-convention.md)):

| 유형 | 필수 | 선택 |
| --- | --- | --- |
| 에픽 | 목적, 범위, 범위 밖, 완료 조건, 리뷰 | 배경, 관련 |
| 스토리 | 배경, 목적, 범위, 범위 밖, 완료 조건 | 선행 조건, 관련 |
| 작업 | 배경, 목적, 범위, 완료 조건, 판정 예상 | 범위 밖, 선행 조건, 관련 |
| 버그 | 재현 절차, 기대 결과, 실제 결과, 환경, 완료 조건 | 범위 밖, 판정 예상, 관련 |

본문은 절마다 `**절 이름**: 내용` 문단으로 만든다. 목록 값은 문단 뒤에 글머리 기호 목록으로 붙인다.
마지막 문단에는 `**자동화 ID**: jira-auto-…`가 들어간다. 레이블을 자유롭게 쓸 수 없으므로(8장) 이 문단이
같은 생성 요청의 재시도를 식별한다. 적용 전에 본문 검색으로 같은 ID를 가진 항목을 찾는다.
하나면 키를 복원하고, 둘 이상이면 중단한다.

담당자가 있는 스토리·작업·버그는 생성할 때 진행 중인 스프린트에 넣는다. 에픽과 담당자 없는 항목은 백로그에 둔다(5장).
진행 중인 스프린트가 없으면 백로그에 두고, 그 사실을 출력한다.
진행 중인 스프린트가 둘 이상이면 아무것도 만들지 않고 중단한다.
에픽을 자동으로 만들지 않는다. 새 에픽이 필요하면 팀이 합의한 뒤 다음처럼 한다.

1. 같은 파일에 에픽을 먼저 선언한다.
2. 하위 항목의 `parent`에 그 `id`를 쓴다.

## 실행

1. 최신 상태를 확인한다([컨벤션 10장 2항](../../convention/jira-convention.md)). 같은 요구사항 ID나 핵심어로 열린
   항목이 있는지, 열린 MR이 있는지 본다. 같은 일을 하는 항목이 있으면 만들지 않는다.

2. 생성 예정 목록을 확인한다. Jira를 바꾸지 않지만 `automation_id`를 발급해 계획 파일에 저장한다. 이때 파일을
   다시 쓰므로 YAML 주석은 사라진다. 출력은 [컨벤션 10장 7항](../../convention/jira-convention.md)의 초안 표와 본문,
   그리고 `--apply`가 걸 연결 전부(`jira_key`가 이미 있는 항목의 연결 포함)다. AI는 이 출력을 검토하고
   오류나 불확실한 필드를 해결한 뒤 별도 초안 확정 없이 적용한다.

   ```bash
   python scripts/jira/create_issues.py --file .jira/tmp/<이름>.yml
   ```

3. 실제로 만들고 연결한 뒤 임시 파일을 지운다. 항목마다 생성 직후 `jira_key`가 저장되므로 도중에 실패해도
   같은 파일로 다시 실행하면 완료된 항목은 건너뛴다. 연결도 이미 있으면 건너뛴다.

   ```bash
   python scripts/jira/create_issues.py --file .jira/tmp/<이름>.yml --apply --delete-on-success
   ```

같은 제목의 항목이 이미 있으면 생성을 멈추고 후보 키를 보여준다. 기존 항목이 맞으면 그 키를 `jira_key`에
적는다. 별개 항목이 맞을 때만 `--allow-existing-summary`를 붙인다.

`--delete-on-success`는 모든 `jira_key`가 Jira에 실제로 있는지 확인한 뒤 `.jira/tmp/` 아래 파일만 지운다.
미리보기, 일부 실패, 중복 후보 발견, 확인 실패 시에는 파일을 보존한다.

## AI에게 요청하는 방법

```text
다음 개발 작업을 시작해줘. 기존 Jira 항목과 열린 MR을 확인하고, 해당 키가 없으면 컨벤션에 맞춰
임시 YAML을 작성해 검증한 뒤 --apply로 만들어줘. 생성된 키와 필드를 Jira에서 다시 읽어 결과를 알려줘.
```

AI는 [Jira 생성 스킬](../../.codex/skills/jira-create/SKILL.md), 루트 `AGENTS.md` 8장과
[컨벤션 10장](../../convention/jira-convention.md)을 따른다. 사용자 지정 필드는 유지한다. 미지정 필수 값은
컨벤션으로 정한다. 중복이나 필수 결정이 불명확하면 생성 전에 확인한다. 상태 전환(`진행 중`)과 기존 항목 수정은
이 스크립트의 범위 밖이다.

## 검증

```bash
python -m pytest scripts/jira/tests -q
```

테스트는 네트워크 없이 계획 검증, 본문 생성, 재시도와 연결 로직을 확인한다. 스킬은 미리보기 출력을
검토한 뒤 `--apply`를 명시적으로 실행한다. 그다음 생성 결과를 Jira에서 다시 읽는다.
