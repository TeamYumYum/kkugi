# 작업별 에이전트 기록

세션을 시작한 폴더와 실제 작업한 저장소가 달라도 Jira 작업에 구현·리뷰 세션을 연결한다.
키트 생성 코드를 수정하지 않는 kkugi 전용 도구다. Python 표준 라이브러리와 설치된 `.harness`를 사용한다.

## 작업 시작

작업 브랜치의 worktree에서 실행한다. 브랜치에는 Jira 키가 하나 있어야 한다.

```sh
python scripts/agent_records/records.py bind --task S15P31E101-188
python scripts/agent_records/records.py link --tool codex --session <현재-세션-ID> --source <세션을-시작한-저장소>
```

Codex에서는 `CODEX_THREAD_ID`가 있으면 `--session`을 생략할 수 있다. 세션 로그는 `CODEX_HOME`의
`sessions`에서 ID로 찾는다. 경로를 알면 `--transcript <파일.jsonl>`을 지정한다.
Claude는 `--tool claude --session <ID> --transcript <파일.jsonl>`로 연결한다.
다른 폴더에서 명령을 실행할 때에는 스크립트 절대 경로와 `--target <작업-worktree>`를 사용한다.

연결 기본 시각은 현재 시각이다. 그 전에 발생한 응답과 토큰을 새 작업에 넣지 않는다.
이미 수행한 작업을 복원할 때만 `--since 2026-10-21T11:00:00+09:00`처럼 실제 작업 시작 시각을 지정한다.
다른 작업으로 이동하면 새 브랜치의 worktree에 같은 세션을 연결한다. 이전 연결은 그 시각에 닫힌다.
원래 작업으로 돌아오면 다시 연결해 새 구간을 연다. 같은 작업에 연결을 반복해도 세션 수는 늘어나지 않는다.

리뷰 채팅은 리뷰를 시작하기 전에 같은 대상 worktree에 `--role review`로 연결한다.
구현 채팅과 독립 리뷰를 실제로 각각 실행해야 세션 수가 늘어난다. 임의로 수치를 만들지 않는다.
자동으로 감지한 하위 에이전트는 `helper`로 구분한다. 같은 저장소에서 자동 감지한 세션도 명시적 연결과 중복 집계하지 않는다.

## hook 등록과 적용 범위

- Claude: `.claude/settings.json`의 추가 SessionStart·Stop·SessionEnd·SubagentStop hook이 연결한다.
  기존 키트 보호·종료 검증 hook은 그대로 실행한다.
- Codex: `.codex/config.toml`의 `features.hooks`와 `.codex/hooks.json`에 같은 사건을 등록한다.
  [OpenAI 공식 hook 문서](https://learn.chatgpt.com/docs/hooks)에 따라 **지원 버전에서 다시 시작하고 hook 정의를 신뢰해야 실행된다**.
  기존 채팅과 다른 저장소에서 시작한 채팅은 위 `link` 명령으로 연결한다. 이 도구는 hook 신뢰를 대신 승인하지 않는다.
- SessionEnd의 짧은 제한 시간에 로그 전체를 읽지 않도록 별도 프로세스에 위임한다.
  hook은 원문 메시지·프롬프트를 버리고 ID·로그 경로·사건 이름만 전달한다. 오류가 나도 종료 0과 `{}`를 반환한다.
- Git pre-push는 PC마다 아래 명령으로 설치한다. 같은 Git 저장소의 worktree들이 공유하는 hook 디렉터리에 설치한다.
  실행 중인 브랜치에 이 스크립트가 없으면 아무 일도 하지 않는다. 다른 프로젝트의 Git 설정은 바꾸지 않는다.

```sh
python scripts/agent_records/records.py install-git-hook
```

기존 pre-push가 있으면 설치를 거부하고 내용을 보존한다. 기존 hook 담당자가 다음 명령을 연결할 수 있다.

```sh
python scripts/agent_records/records.py hook --tool git
```

설치는 커밋·Push·MR 생성을 수행하지 않는다. 설정 변경을 받지 않은 팀원 PC에는 실행 코드가 추가되지 않는다.
키트를 `init --force`로 갱신하면 Claude의 추가 등록이 사라질 수 있으므로 이 문서와 프로젝트 diff를 대조한다.

## MR 기록

```sh
python scripts/agent_records/records.py report
python scripts/agent_records/records.py bind --mr <MR번호>
python scripts/agent_records/records.py refresh
```

`bind --mr`는 **이 PC에서 해당 작업의 MR 집계 절을 자동 갱신하도록 켜는 명령**이다.
기본은 로컬 집계만 한다. GitLab `glab`의 기존 로그인을 사용한다. 별도 토큰·서비스·환경변수를 추가하지 않는다.
등록한 PC에서 Stop·SessionEnd 또는 Push 후 `hooks 기록`과 `에이전트 기록` 절을 갱신한다.
Git pre-push는 분리 실행 후 원격 MR head가 Push한 HEAD와 같아질 때만 갱신한다.
Push 실패·대기 만료는 다음 hook 또는 `refresh`로 재시도한다. Push를 차단하지 않는다.

`리뷰 결과`는 검토·처리 완료된 파일에서 기존 `python .harness/summary.py review <파일>`로 생성한다.
자동 hook이 미완료 리뷰를 완료로 바꾸거나 사람 확인 체크박스를 채우지 않는다.
기존 AGENTS 절차의 `.harness/summary.py agent` 원문도 실행해 확인한다. 다만 작업 연결 집계는 이 도구의 `report`를 사용한다.

열린 MR·정해진 프로젝트·현재 작업 브랜치·대상 main을 확인하고 두 집계 절만 대체한다.
다른 설명·검증·리뷰 절은 보존한다. 같은 절이 중복되거나 읽지 못하는 연결 로그가 있으면 게시하지 않는다.
MR을 읽은 뒤 본문이 달라졌으면 갱신을 보류한다.
다른 PC와 동시에 본문을 편집할 때에는 자동 갱신 담당 PC를 하나만 둔다. GitLab의 원자적인 본문 비교·교체 API를 쓰지 않기 때문이다.

## 보관·실패·끄기

상태는 공용 Git 디렉터리의 `harness/task-records/<작업키>/`에 있다. 소스 추적·커밋·외부 텔레메트리 전송 대상이 아니다.
각 파일에 담는 내용은 다음과 같다. 대화 원문과 인증값은 복사하지 않는다.

- `task.json`: 브랜치, 선택 MR 번호
- `sessions/`: 세션 ID, 역할, 시작/종료, 토큰 기준값, 로그 경로
- `report.md`: 마지막 로컬 집계
- `status.json`: 마지막 갱신 상태

다른 PC의 세션 파일은 자동으로 가져오지 않는다. 로그가 삭제되면 0으로 바꾸지 않고 집계를 보류한다.
Codex 토큰은 완료 응답과 진행 중 usage 스냅숏을 읽는다. Claude 응답 수는 실제 Stop 사건을 센다.
Claude 하위 에이전트 토큰은 하위 transcript가 연결된 경우에만 포함한다.

```sh
python scripts/agent_records/records.py bind --disable-sync
```

수집까지 끄려면 추가한 Claude hook 항목과 Codex의 이 프로젝트 hook 항목만 제거한다.
Git hook은 첫 부분의 `kkugi-agent-records-v1`과 원문이 설치 코드 그대로인지 확인한 뒤 해당 파일만 제거한다.
다른 hook이나 `.git/harness` 전체를 삭제하지 않는다.

## 검증

```sh
python -m pytest scripts/agent_records/tests -q
```

네트워크 없이 실제 임시 Git 저장소와 세션 fixture를 사용한다. 실제 MR 쓰기는 모의 API로 검증한다.
