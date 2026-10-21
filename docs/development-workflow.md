# Jira-GitLab 개발 흐름

## 1. 전체 흐름

```text
Jira 업무 항목 확인
  → Jira 상태를 진행 중으로 전환
  → main 최신화
  → Jira Issue Key가 포함된 작업 브랜치 생성
  → 구현 및 커밋
  → 테스트와 자체 검토
  → 최신 main 반영 및 충돌 확인
  → main 대상 MR 생성
  → 코드 리뷰 및 Approve
  → Squash Merge 및 Source Branch 삭제
  → Jira 업무 항목 완료 (MR 본문의 `Closes <KEY>`로 자동 전환)
```

브랜치, 커밋, MR 이름의 상세 형식은 [Git 컨벤션](../convention/git-convention.md)을 따른다.

## 2. 작업 시작

1. Jira 업무 항목의 목적과 범위를 확인한다.
2. 담당자와 현재 상태를 확인하고, 브랜치를 만들기 전에 상태를 `진행 중`으로 바꾼다([Jira 컨벤션 9장](../convention/jira-convention.md)).
3. 로컬 저장소에 커밋되지 않은 다른 작업이 있는지 확인한다.
4. `main`으로 이동해 원격 변경을 Fast-forward로 반영한다.
5. Jira Issue Key가 포함된 작업 브랜치를 생성한다.

```bash
git switch main
git pull --ff-only origin main
git switch -c <type>/<KEY>-<description>
```

- 다른 사람이나 AI가 만든 로컬 변경을 임의로 삭제하거나 덮어쓰지 않는다.
- 진행 중인 변경이 있으면 먼저 해당 작업을 정리하거나 별도 worktree를 사용한다. worktree 사용과 작업 전환 규칙은 [AI 병렬 작업 규칙 4·5장](./ai-collaboration.md#4-한-업무-항목당-한-작업-공간)을 따른다.
- API 계약, DB Schema, 공통 설정처럼 영향 범위가 큰 사항은 구현 전에 팀과 합의한다.

## 3. 구현과 커밋

- Jira 업무 항목의 목적을 벗어나는 변경을 같은 브랜치에 섞지 않는다.
- 작업 중 별도 목적의 변경이 필요해지면 새 Jira 업무 항목과 브랜치로 분리한다.
- 커밋은 리뷰 가능한 논리 단위로 작성한다.
- 비밀키, 토큰, 실제 개인정보 및 로컬 전용 설정은 커밋하지 않는다.
- 공통 파일을 변경하면 MR 본문에 영향 범위를 명시한다.

## 4. MR 전 확인

1. 변경 파일과 diff를 직접 확인한다.
2. 영역별 테스트, 정적 검사 또는 수동 검증을 수행한다.
3. 최신 `origin/main`을 rebase로 반영하고 충돌 여부를 확인한다.
4. 불필요한 디버깅 코드와 생성 파일이 포함되지 않았는지 확인한다.
5. MR이 하나의 목적을 가지며 [Git 컨벤션의 크기 기준](../convention/git-convention.md)을 충족하는지 확인한다.
6. 작업한 worktree에서 `python .harness/summary.py events`를 실행해 출력을 MR 본문 `## hooks 기록` 절에 붙인다.
   hooks가 이 브랜치에서 막은 편집과 종료 검증 실패 수이며, 측정 수집기가 병합된 본문에서 읽는다.
7. 같은 worktree에서 `python .harness/summary.py agent`를 실행해 출력을 MR 본문 `## 에이전트 기록` 절에 붙인다.
   이 브랜치를 작업한 세션 수·응답 수·작업 시간·토큰·추정 비용·기록 없는 커밋이며, 측정 수집기가 도구별 결과를 비교한다.
   Codex 세션은 Codex 로그(`CODEX_HOME`)에서 자동으로 센다. 기록을 남기지 않는 도구로 작업한 몫만 도구 줄에 손으로 더한다.
   리뷰 파일 7장(처리)을 채웠으면 `python .harness/summary.py review <리뷰 파일> --save` 출력 두 줄을 `## 리뷰 결과`에 붙인다.
   `--save`가 쓴 최종 리뷰 파일 `docs/reviews/<KEY>.md`는 Secret·개인정보를 점검한 뒤 MR과 함께 커밋한다(수집기가
   병합된 파일에서 심각도·발견 세션별 수를 센다). 플랜 초안과 엄격 단계의 R1·R2 원본(`plans/`)은 커밋하지 않는다.
   6·7은 MR을 만드는 쪽(AI 도구 포함)이 만들 때 한다. 키트 없이 저장소 안에서 실행하고, 기록은 작업한 PC에만 있으므로
   다른 PC에서 만들지 않는다. 진행 중인 응답은 출력에 빠지므로 커밋을 더 push할 때마다 다시 실행해 본문을 고친다
   (`glab mr update` 등). 병합하는 사람은 절이 오래됐으면 작성자에게 다시 만들어 달라고 요청한다.

```bash
git fetch origin
git rebase origin/main
```

이미 원격에 Push한 브랜치를 rebase했다면 팀원과 공유 상태를 확인한 뒤
`git push --force-with-lease`를 사용한다. 단순 `--force`는 사용하지 않는다.

테스트를 수행하지 못한 경우 숨기지 않고 MR 본문에 사유와 미검증 범위를 작성한다.

## 5. 작업 MR 생성

- Source: 작업 브랜치
- Target: `main`
- Template: `Default.md`
- Squash commits: 활성화
- Delete source branch: 활성화

MR 제목은 Jira Issue Key 없이 Git 컨벤션의 제목 형식으로 작성한다.
MR 본문에는 `Closes <KEY>`를 포함한다.

화면 변경이 있으면 스크린샷을 첨부하고, 큰 MR은 리뷰 순서와 분리하지 못한 이유를 설명한다.

## 6. 리뷰와 병합

- 작성자는 주요 설계 의도와 검증 결과를 MR에 설명한다.
- 리뷰어는 요구사항 충족, 회귀 위험, 테스트, 보안 및 유지보수성을 확인한다.
- 리뷰어와 병합 조건은 [Git 컨벤션 4장의 리뷰어와 병합 조건](../convention/git-convention.md#리뷰어와-병합-조건)을 따른다.
- 리뷰 반영 중 범위가 크게 늘어나면 후속 Jira 업무 항목으로 분리한다.

## 7. 릴리스 태그

통합 브랜치가 없으므로 별도의 통합 MR은 없다. 릴리스·시연은 `main`의 커밋에 태그로 표시한다
(태그 이름과 시점은 Git 컨벤션 4장).

1. `main`를 최신화한다. 이 뒤로는 pull하지 않는다.

```bash
git switch main
git pull --ff-only origin main
git rev-parse HEAD   # 검증하고 태그를 붙일 커밋
```

2. 그 커밋에서 영역 검증 명령을 모두 돌려 통과를 확인한다.
3. 릴리스 범위, 환경 변수·DB 변경, 롤백 방법을 팀 채널에 적는다.
4. 팀장이 1단계에서 확인한 커밋에 태그를 붙이고 Push한다. 그 사이 원격에 새 커밋이 병합됐으면 1단계부터 다시 한다.

```bash
git tag -a <태그> <검증한 커밋> -m "<릴리스 설명>"
git push origin <태그>
```

5. 릴리스 직전 급한 수정은 병합 뒤 위 절차로 **새 태그**를 붙인다. 태그 이름과 금지 사항은
   [Git 컨벤션 4장의 데모·동결 태그](../convention/git-convention.md#데모동결-태그)를 따른다.

## 8. 병합 후 로컬 정리

```bash
git switch main
git pull --ff-only origin main
git branch -d <merged-branch>
git fetch --prune
```

- 병합된 작업 브랜치에 후속 변경을 계속 추가하지 않는다.
- 추가 작업은 새 Jira 업무 항목과 새 브랜치에서 시작한다.
- 강제 삭제가 필요한 브랜치는 병합 여부와 보존할 변경을 먼저 확인한다.

## 9. 업무 항목 작성 기준

업무 항목의 유형 구분, 제목과 본문 양식, 담당자, 스토리 포인트, 우선순위, 레이블, 상태 전환 기준은
[Jira 컨벤션](../convention/jira-convention.md)에 있다. AI가 항목을 만드는 절차는 같은 문서 10장을 따른다.

## 10. MR 후속 작업 정리

MR 본문의 `## 후속 작업`에 적힌 일은 병합 전에 아래 셋 중 하나로 처리하고, 처리 결과를 그 절에 남긴다.

| 처리 | 언제 | MR 본문에 남기는 형태 |
| --- | --- | --- |
| Jira 항목 | 누군가 해야 할 작업이다 | `- S15P31E101-NN 달성일 기준 반영` |
| 요구사항 미결 | 팀이나 담당자의 결정이 먼저 필요하다 | `- 미결: DailyGoal 생성 시점 (coaching.md 5장)` |
| 하지 않음 | 검토했지만 하지 않기로 했다 | `- 하지 않음: 체크인 이식 — v2 범위 밖` |

- Jira 항목은 [Jira 컨벤션](../convention/jira-convention.md)의 유형·담당자·포인트·우선순위 기준을 따른다.
  `followup` 라벨을 붙이고 원래 항목을 `relates to`로 연결한다. 담당자가 정해지지 않았으면 스프린트에 넣지 않고 백로그에 둔다.
- 결정이 필요한 일은 Jira 항목 대신 해당 도메인 요구사항 문서의 미결 표에 결정자·기한과 함께 올린다.
  결정이 나면 그때 구현 항목을 만든다.
- 리뷰 중에 나온 후속 작업도 같은 방식으로 처리한다(6장 "범위가 크게 늘어나면 후속 Jira 업무 항목으로 분리").
- 코드에 남기는 TODO에는 Jira 키를 붙인다. 예: `# TODO(S15P31E101-NN): 계약 확정 후 라우터 연결`.
  키 없는 TODO는 병합하지 않는다.
- 스프린트 계획에서 `labels = followup AND sprint is EMPTY`로 남은 후속 항목을 확인하고, 이번 스프린트에 넣을지 정한다.
- AI는 MR을 만들기 전에 후속 작업 목록과 각 항목의 처리 방법을 제안한다.
  Jira 항목 생성은 루트 `AGENTS.md` 8장과 Jira 컨벤션 10장의 요청 조건을 따른다.
