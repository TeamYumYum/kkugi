# v1 Coaching 결정 기록과 v2 영향

v1(yumyum) `docs/adr/`의 Coaching 결정 중 v2 요구사항에 바로 영향을 주는 세 건을 옮겨 적는다.
v1 문서는 v2 저장소에 없으므로 결정 내용과 근거를 여기에 남긴다. 이 문서는 결정이 아니라
근거 자료다. v2 결정은 [요구사항 명세 Coaching](../requirements/coaching.md)의 미결 항목과
ADR에서 내린다.

| v1 결정 (작성일) | v2에 닿는 곳 | 요약 |
|---|---|---|
| [DailyGoal은 배치로만 만든다](#1-dailygoal은-배치로만-만들고-조회-시-만들지-않는다) (2026-06-25) | REQ-COACH-03 | v2 가정 "없으면 조회 시점에 만든다"와 **충돌** |
| [Program은 커밋 뒤 비동기로 만든다](#2-program은-온보딩-커밋-뒤-비동기로-만든다) (2026-06-24) | REQ-COACH-01·02, ADR-0008 | 방식은 ADR-0008이 이미 채택. v1에서 재시도가 없어 생긴 공백이 REQ-COACH-02의 근거 |
| [`/ai/plan`에서 Claude를 뺐다](#3-aiplan에서-claude-호출을-뺐다) (2026-06-24) | REQ-COACH-01, `/ai/plan` 설계 | 온보딩 직후 AI 코멘트는 가치가 낮고 3~5초를 늦춘다 |

## 1. DailyGoal은 배치로만 만들고 조회 시 만들지 않는다

**v1 경위.** 온보딩 당일 DailyGoal은 Program 생성 시 만들고, 이후 날짜는 새벽 4시 배치가 활성
Program 전체에 대해 미리 만들었다. 중간에 다른 PR이 배치를 없애고 GET 조회 메서드(오늘 요약,
칼로리 밸런스) 첫 줄에서 "없으면 만든다"로 바꿨는데, 이를 다시 배치 전용으로 되돌렸다.

**근거.**
- GET은 읽기 전용이어야 한다. 조회만으로 행이 생기면 첫 호출만 INSERT가 일어나 같은 요청의
  동작이 달라지고, 캐시·재시도·헬스체크성 호출에서 디버깅이 어려워진다.
- 배치와 조회 시 생성을 함께 두는 안도 거부했다. 생성 경로가 둘이면 같은 날짜에 동시 INSERT가
  생기고, 어느 경로로 만들어졌는지 추적하기 어렵다.

**대가.** 배치가 실패하거나 늦으면 그날 DailyGoal이 없다. 모니터링·알람이나 수동 재실행이 필요하다.
조회는 없는 그대로(0 또는 기본값) 응답한다.

**v2 영향.** REQ-COACH-03은 "없으면 조회 시점에 만든다 (가정)"이다. 정할 것:
- 조회 시 생성을 택하면 `(member_id, goal_date)` 유일 제약([ERD](../design/erd.md#5-coaching))으로
  동시 INSERT를 막는 처리(충돌 시 다시 읽기)가 필요하다.
- 배치를 택하면 배치 시각, 실패 감지, 신규 가입자의 당일 목표(Program 생성 시 함께 생성) 경로를 정한다.
- 결정자는 Coaching 소유자 D. DailyGoal 달성 판정(REQ-COACH-11) 배치와 묶어서 정하면 배치가 하나로 준다.

## 2. Program은 온보딩 커밋 뒤 비동기로 만든다

**v1 결정.** `MemberOnboardedEvent`를 `@TransactionalEventListener(AFTER_COMMIT)` + `@Async`로
받아 FastAPI `/ai/plan/generate`를 부르고 Program을 저장했다. Program 저장 직후 오늘 DailyGoal도
함께 만들었다(배치를 기다리면 당일 홈에 목표 칼로리가 없다).

**근거.**
- 동기 리스너면 FastAPI 오류가 온보딩 요청 전체를 실패시킨다. AFTER_COMMIT이면 온보딩은 이미 커밋돼 있다.
- `@Async`로 온보딩 응답이 FastAPI 응답(3~5초)을 기다리지 않는다.

**v1에서 남은 공백.**
- 재시도가 없어서 FastAPI가 실패하면 Program이 만들어지지 않고 로그에만 남았다.
- 홈은 Program이 준비됐는지 2초 간격, 최대 6회 폴링했다.

**v2 영향.**
- 리스너 방식은 [ADR-0008](../adr/0008-domain-events.md)과 [이벤트 목록](./events.md)이 이미 채택했다.
- REQ-COACH-02(FastAPI 실패 시 기본 산식으로 생성)가 v1의 첫 번째 공백을 막는다. 산식은
  `ai/app/services/plan_service.py`와 [`ai/docs/nutrition-calculation.md`](../../ai/docs/nutrition-calculation.md)가
  기준이고, Spring 폴백도 같은 값을 내야 한다.
- 홈의 대기 방식(폴링, 또는 폴백으로 즉시 생성해 대기를 없애는 방식)은 아직 정하지 않았다.

## 3. `/ai/plan`에서 Claude 호출을 뺐다

**v1 결정.** `/ai/plan/generate`는 BMR·TDEE 계산 뒤 Claude로 "식단 시작 조언"을 만들었는데,
이를 목표별 고정 문구로 바꿨다.

**근거.**
- 온보딩 직후에는 식사·운동 기록이 없어 개인화가 불가능하다. 목표별 일반 문장과 품질 차이가 없었다.
- Claude 호출이 응답을 3~5초 늦췄고, 이 시간이 홈 폴링 대기 시간을 결정했다. 제거 후 수십 ms가 됐다.
- 가장 빠른 모델(Haiku)이라 모델 교체로는 줄일 수 없었다. `max_tokens` 축소는 1~2초 개선에 그쳤다.
- 개인화 코멘트는 데이터가 쌓인 뒤의 홈 코멘트와 주간 리포트가 맡는다.

**v2 영향.**
- `/ai/plan` 계약을 정할 때 코멘트 필드를 두지 않거나 고정 문구로 채우는 것을 기본으로 한다.
- 요구사항 Coaching 3장의 가정 "수치는 Spring이 계산하고 본문은 Claude가 만든다"와도 맞는다.
  Program 생성은 수치만 필요하다.

## 출처

v1 저장소 `docs/adr/`:
- `2026-06-25-daily-goal-batch-only-creation.md`
- `2026-06-24-program-creation-after-commit-async.md`
- `2026-06-24-plan-generate-no-claude.md`
