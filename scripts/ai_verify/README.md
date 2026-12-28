# AI 결과 검증 도구

AI가 만든 PR이 맞는지 확인하는 도구다. 기존 하네스는 절차를 지켰는지 보고, 이 도구는 그 결과가 사실인지 본다.
Python 표준 라이브러리만 쓰고, 저장소의 다른 파일을 바꾸지 않는다. Claude는 [ai-verify 스킬](../../.claude/skills/ai-verify/SKILL.md)로 전체 순서를 수행한다.

## 왜 만들었나

2026-12-28에 저장소 기록을 조사해 세 가지를 확인했다.

- **리뷰가 놓치는 양을 재지 않고 있었다.** 리뷰 템플릿에는 병합 뒤 발견된 누락을 적는 칸이 있지만, 실제 누락을 적은 리뷰가 없다.
- **AI 리뷰 한 세션은 확정된 결함의 약 절반만 찾는다.** 두 세션이 겹친 정도로 추정하면 R1이 55%, R2가 57%다.
- **형식 검사는 하지 않은 리뷰를 통과시킨다.** 엄격 판정인 PR 8은 리뷰 칸이 모두 `미실시`인데 `mr_lint.py`를 통과했다.

## 명령

저장소 루트에서 실행한다.

| 명령 | 확인하는 것 |
| --- | --- |
| `python scripts/ai_verify/mutants.py --base origin/main --out m.json` | 바뀐 backend 줄에 결함을 넣으면 테스트가 실패하는가 |
| `python scripts/ai_verify/claims.py --body-file body.md --junit backend/build/test-results/test` | PR 본문의 테스트, 파일, 건수, 리뷰, 변경 범위가 사실인가 |
| `python scripts/ai_verify/gate.py --body-file body.md --mutants m.json --junit …` | 두 결과를 모으면 사람이 봐야 하는 이유가 무엇인가 |
| `python scripts/ai_verify/recall.py` | 분리 리뷰의 두 세션이 결함을 얼마나 놓치는가 |
| `python scripts/ai_verify/lessons.py > scripts/ai_verify/lessons.md` | 리뷰에서 어떤 결함이 반복되는가 |

`mutants.py`에는 JDK 25가 필요하다. `mysql` 태그 테스트에는 Docker가 필요하며, 없으면 `--no-mysql`을 붙인다.
작업 트리가 아니라 커밋을 검사하므로 먼저 커밋한다.

## 설계 근거

공개된 사례에서 이 저장소에 맞는 부분만 가져왔다.

| 사례 | 가져온 것 |
| --- | --- |
| [Google의 결함 주입](https://arxiv.org/pdf/2102.11378) | 바뀐 줄만 보고, 한 줄에 결함을 하나만 넣고, 로그처럼 쓸모없는 줄은 뺀다. Google은 이런 억제로 쓸모 있는 결함의 비율을 15%에서 89%로 올렸다고 보고했다 |
| [Meta의 ACH](https://engineering.fb.com/2025/09/30/security/llms-are-the-key-to-mutation-testing-and-better-compliance/) | 일반 문법 결함보다 걱정하는 종류의 결함을 먼저 넣는다. 여기서는 트랜잭션, 잠금, 이벤트 발행이다 |
| [Anthropic의 평가 안내](https://anthropic.com/engineering/demystifying-evals-for-ai-agents) | 결정적인 검사를 먼저 쓰고, 실제 실패를 회귀 사례로 쌓고, 잡아야 할 것과 잡지 말아야 할 것을 함께 둔다 |
| [Meta의 RADAR](https://arxiv.org/html/2605.30208) | 변경의 위험을 먼저 나누고, 위험 신호가 하나라도 있으면 사람에게 보낸다 |

## 측정 결과

@@RESULT@@

## 피드백

검증기가 놓친 결함과 잘못된 경고는 `tests/cases.json`에 사례로 더한다. 사례가 실패하는 것을 본 뒤 규칙을 고친다.
이 파일의 사례는 모두 통과해야 하므로 고친 규칙이 예전 사례를 다시 놓치면 테스트가 실패한다.

```bash
python -m pytest scripts/ai_verify/tests -q
```

## 무인 승인

지금은 어떤 PR도 자동으로 승인하거나 병합하지 않는다. `gate.py`는 "맡겼다면 통과했을 PR"을 `무인 후보`로 적기만 한다.
아래 조건을 채운 뒤 저장소 소유자가 범위를 정한다.

**후보가 되는 조건.** 하나라도 어긋나거나 확인하지 못하면 사람에게 보낸다.

- 표준이나 경량 판정이고, 보호 경로를 바꾸지 않았으며, 바뀐 줄이 400줄 이하다.
- 본문에 틀리거나 확인하지 못한 주장이 없다.
- backend를 바꿨으면 테스트 실행 결과가 있고, 만들 수 있는 결함을 모두 넣었으며, 놓친 결함이 없다.

이 조건에는 빈틈이 있다. 하네스가 경로로 판정하지 못하는 엄격 트리거(예: `@Transactional` 경계 변경)는 본문의 판정에 기댄다.
web, android, ai 변경은 결함을 넣지 않는다.

**맡기기 전에 쌓을 증거.** 사람이 모든 PR을 지금처럼 보면서, 무인 후보로 적힌 PR에서 결함이 나왔는지 센다.
결함 없이 60건이 쌓이면 실제 결함 비율이 약 5% 이하라고 볼 수 있다(95% 신뢰수준, 3/n 근사). 30건이면 약 10%다.

**맡기는 순서.** 앞 단계에서 문제가 없을 때만 넓힌다.

1. 경량 판정(문서, 테스트만 변경)
2. 도메인 안에서 끝나는 표준 판정
3. 엄격 판정과 DB, 계약, 배포, 보안 변경은 계속 사람이 승인한다.

무인 후보에서 결함이 한 건이라도 나오면 자동 승인을 끄고 건수를 0부터 다시 센다.
main 병합은 서버 배포로 이어질 수 있으므로, 배포를 분리하거나 되돌리는 절차를 확인하기 전에는 1단계도 켜지 않는다.
