# S4 OpenAI 생성 평가

사람이 확정한 개발40개·생성 최종20개와 키워드+SO 검색 아티팩트를 사용한다.
공급자는 직접 OpenAI API이며 고정 모델은 `gpt-5.4-mini-2026-03-17`이다.
일반 서비스의 Claude 호출·채팅 API·SSE·배포·등록과 연결하지 않는다.

## 입력과 기본 차단

`run_openai.py prepare`는 승인 기록과 고정된 데이터 manifest를 확인하고 새로운 실행 폴더를 만든다.
자료·승인·코드·모델·문항ID를 고정하고, 기존 실행 폴더는 덮어쓰지 않는다.
코퍼스30문서·SO80청크·상위5개·문서별 제한 없음·검색 코드 해시를 `artifacts.py`에서 검증한다.
482의 검증된 순수 모듈을 보존 사본으로 인계했으며 다른 worktree를 런타임 import하지 않는다.

실제 요청에는 `--live`와 공급자 준비 확인 파일을 모두 요구한다.
키가 있어도 기본 경로에서 네트워크 요청을 보내지 않는다. 테스트는 기존 httpx의 MockTransport만 사용한다.
모델 접근·자료 전송·생성 단가를 확인하고, 계수 무료 확인 또는 계수 요금 미확인의 명시적 사용자 수용을 요구한다.
미확인 수용은 승인 파일의 해시와 준비 확인 자료의 동시 플래그로 검증한다. 준비 상태 플래그만으로 차단을 해제할 수 없다.
계수 요금을 미확인으로 수용한 경우 count_pricing_verified=false·count_cost_usd=null을 유지한다. 무료로 기록하지 않는다.
준비 확인 파일은 자동으로 사실을 증명하는 자료가 아니다. 실행자가 확인한 근거와 함께 보관한다.

## 실행

서버 앱은 개인 `.env`를 자동 로딩하지 않는다. 이 오프라인 CLI만 명시적인 `--env-file`에서
`OPENAI_API_KEY`·`OPENAI_MODEL` 두 값만 읽는다. 키를 출력하거나 명령줄 인자로 받지 않는다.
다른 셸/배포 변수와 기존 GMS 키는 파일에서 불러오지 않는다.

```powershell
python -m ml.rag_generation.run_openai prepare --dataset plans/s4-generation-reviewed-v1 --bundle plans/s4-openai-live-v1 --approval plans/openai-approval.json
python -m ml.rag_generation.run_openai run --bundle plans/s4-openai-live-v1 --split dev --readiness plans/openai-readiness.json --env-file C:/kiddo/ssafy/kkugi/ai/.env --live
```

개발 결과 검토 후 `development-review.json`에 개발 결과 파일의 SHA256·검토자·`continue_unchanged=true`를 기록해야 최종 분할을 실행할 수 있다.
실제 사람 채점과 AI의 예비 검토를 구분한다. 이 진행 확인은 품질 점수를 확정하는 사람 채점이 아니다.
코드·프롬프트를 수정하면 고정 해시가 달라지므로 기존 실행을 계속할 수 없다. 새 버전과 추가 예산을 먼저 합의한다.

## 호출과 비용

질문1000자·근거5개/개별180자/합900자·전체 요청12000바이트·사전입력6000·출력800을 적용한다.
Responses API는 `reasoning.effort=none`, `store=false`, `service_tier=default`를 명시하고 도구·대화 이력·자동 재시도를 사용하지 않는다.
생성과 계수는 같은 model·instructions·input·reasoning 값을 사용한다. 실제 입력이 계수값과 다르면 후속 실행을 중단한다.
실제 모델·사용량·잘림·형식·인용을 검사하며 출처 URL·발췌는 로컬에서 구성한다.

고정 승인ID는 Git 공통 기본 체크아웃의 `plans/rag-generation-authorizations/`에서 실행 폴더 하나에만 연결한다.
원장과 배타 잠금도 이 공통 승인 디렉터리에 둔다. 새 출력 경로·승인 파일 사본·다른 worktree로 예산을 초기화할 수 없다.
결과 폴더가 없어져도 공통 원장을 지우지 않는다. 불명확한 승인 바인딩·원장 복구를 자동으로 처리하지 않는다.
원장은 전체 단계에 걸쳐 최대60생성·59계수·생성비USD2를 제한한다. 현재 자료는 DEV-33의0점 무호출을 포함해59생성을 예상한다.
사용자는 미확인 계수 요금을 감수하고 실행하도록 명시적으로 승인했다. 이 경우 cost_scope=generation_only이며,
미확인 계수 요금까지 포함한 실제 청구액을USD2 이하로 보장하지 않는다. 계수 이벤트의0 예약/정산은 생성 원장 범위에서 제외한다는 뜻이다.
호출 전에 USD0.3036을 보수적으로 예약한다. 이는400,000 입력·800 출력과 승인 단가0.75/4.50을 사용한 값이다.
사용량을 검증한 뒤 캐시 할인을 적용하지 않은 상한 비용으로 정산한다. 이 수치는 실제 청구서 금액과 구분한다.
응답 유실·사용량 누락은 예약을 해제하지 않고 멈춘다. 전송 전 공통 원장을 fsync하고 승인 디렉터리에 배타 잠금을 두어 중복 전송을 막는다.
불완전 원장·남은 미확정 요청·기존 단계 결과가 있으면 자동 재실행하지 않는다.

## 결과와 MLflow

첫 기술 오류 뒤 남은 문항은 `not_executed_after_abort`로 남긴다. 무호출·실패·중단을 개발40/최종20 분모에서 제외하지 않는다.
모델 응답·구조 검증·사람 의미 채점을 구분한다. 사람 채점 전 품질 비율은 null이며 mock 결과로 모델 성능을 판단하지 않는다.
합성 문서 공격은 별도 근거 사본으로 대입하며 원래 코퍼스와 gold를 바꾸지 않는다.

실행 폴더에는 실제 요청 스냅샷·응답·문항 결과·원장을 보존한다. Secret은 요청 본문에 넣지 않으며 응답 사본에서도 키 문자열을 제거한다.
`track_openai.py`는 완료된 단계의 축약 결과만 기존 `kkugi-data` MLflow 실험ID2에 기록한다.
모드·버전·해시·문항ID/상태·사용량·사람 채점만 허용하며 질문·정답·응답 원문·근거·코드는 업로드하지 않는다.
기록 실패 시 모델을 재호출하지 않는다. 같은 축약 결과 fingerprint는 기존 run을 재사용하며 이전 검색 run은 바꾸지 않는다.

```powershell
python -m ml.rag_generation.track_openai plans/s4-openai-live-v1/dev.json
```

## 검증

저장소 루트에서 기존 AI 환경으로 `python -m pytest ai/tests ml/rag_generation/tests -q`를 실행한다.
ML CI 환경에서는 `python -m pytest ml -q`로 확인한다. AI 실행 의존성이 없는 환경의 MockTransport 검증은 skip 사유를 남기고 AI 환경에서 별도로 수행한다.
새 의존성은 추가하지 않는다. 공급자 실제 지원·가격과 실제 생성 품질은 mock 테스트가 대신 입증하지 않는다.


# S4 오프라인 생성 mock

키워드+SO로 고정한 검색 결과를 받아 생성·인용 처리 규칙을 검증한다.
실제 생성 모델을 호출하지 않는다. 이 도구는 `/ai/chat`이나 SSE와 연결되지 않는다.
S15P31E101-482의 승인 범위는 S4-A/B다.

## 입력과 의존 방향

검색 코드는 S15P31E101-445에서 확정했다. 확장30문서·SO80청크·상위5개를 유지한다.
이 패키지는 미병합 검색 코드를 import하지 않는다. 해당 코드로 미리 만든 검색 결과를 읽는다.

입력 파일에는 코퍼스·청크·질문별 전체 점수와 선택한ID가 있다.
`artifacts.py`는 외부에서 지정한 파일SHA, 고정 코퍼스·청크·검색코드 해시를 확인한다.
동점은 문서ID·시작 위치순으로 정렬하고 상위5개와 대조한다.
각 근거의 본문·문서 버전·출처 해시·요약문 좌표도 확인한다.

생성 코어는 `ai/app/services/`에 있다. 평가 도구가 생성 코어를 호출한다.
생성 코어는 ml이나 파일 시스템에 접근하지 않는다. 새 의존성은 없다.
mock 실행에는 기존 `ai/requirements.txt` 환경이 필요하다.
AI 의존성이 없는 ML CI에서도 자료 검증 모듈은 수집할 수 있다.

## 실행

저장소 루트에서 실행한다. 아래 경로의 입력은 Git에서 제외된 로컬 검토 자료다.
SHA에는 검토한 `retrieval.json`의 SHA256을 넣는다.

```powershell
python -m ml.rag_generation.run_mock --artifact plans/s4-generation-draft-v1/retrieval.json --artifact-sha256 <검토한SHA256> --dataset plans/s4-generation-draft-v1/dev-draft.json --fixtures plans/s4-generation-draft-v1/mock-fixtures.json --output plans/s4-generation-draft-v1/dev-mock-new.json
```

실행기는 `httpx.MockTransport`로 고정 응답만 돌려준다.
실제 네트워크 전송용 transport는 생성 함수에서 거부한다. live 활성화 옵션은 없다.
기존 결과가 있으면 덮어쓰지 않는다. 한 번에 최대60개를 순서대로 처리한다.
실행 중 코드가 바뀌면 결과를 저장하지 않는다.

일반 Claude mock 문구는 구조화 응답이 아니다. 이를 생성 성공으로 세지 않는다.
명시적인 응답 fixture로 처리 흐름을 확인한다. fixture를 정답으로 채점하지 않는다.
결과의 `quality_rate`는 mock에서 항상 null이다.

## 생성 처리

생성 함수는 질문과 검증된 근거를 받는다. 검색이나 문서 수집은 하지 않는다.
질문1000자·근거5개/900자·전체 요청12000 UTF-8바이트·출력800토큰 상한을 적용한다.
문자·바이트 수를 입력 토큰 수로 간주하지 않는다. 실제 입력 토큰 계수는 아직 구현하지 않았다.

빈 근거나 최고 점수0 이하는 모델 호출 없이 근거 부족으로 끝낸다.
양수 점수는 충분한 근거를 뜻하지 않는다. 관련 단어만 있는 사례는 별도로 검토한다.

응답의 상태·필드·길이·주장별 인용ID를 검사한다.
깨진 JSON·깊은 중첩·잘림·미검색ID·인용 없는 주장·모델이 만든 링크는 전체 오류로 처리한다.
URL·제목·발췌는 검증된 로컬 메타데이터에서 구성한다.
발췌는 한국어 요약문이다. 요약문 좌표를 원문 좌표로 표시하지 않는다.

ID 검사는 주장과 근거의 의미상 일치를 증명하지 않는다.
출처가 실제 주장을 뒷받침하는지는 사람이 검토해야 한다.
공통 호출기에 추가한 system·on_metadata는 선택 인자다.
기존 str 반환·기본 mock 문구·Vision 호출 동작은 유지한다.

## 평가 자료와 한계

`plans/s4-generation-draft-v1/human-review.md`에는 개발40개·새 최종20개가 있다.
구성은 개발20/8/6/6개, 새 최종10/4/3/3개다.
각 숫자는 답변 가능·근거 부족·범위 밖·명령문 공격 순이다.

현재 자료는 사람 검토 대기 상태다. 작성자가 최종 질문을 봤으므로 독립 미열람셋이 아니다.
기존 최종10개는 수정하거나 생성 평가에 재사용하지 않았다.
새 최종 질문의 의미 중복과 동등 근거 누락은 사람이 추가 검토해야 한다.
문서 주입은 별도 합성 fixture다. 원본 코퍼스나 출처를 바꾸지 않는다.
합성 문서의 인용은 `adversarial_fixture`로 표시한다.

mock 응답은 전송·검증용이다. 질문에 맞는 답변을 생성하는 능력을 측정하지 않는다.
실제 모델의 인용·거절·명령문 대응 능력도 아직 측정하지 않았다.
입력 토큰 사전 계수·실제 비용 예약·생성 결과의 MLflow 로깅은 S4-C 합의 후 진행한다.
기존 검색 run과 로거는 수정하지 않았다. S5 이후도 진행하지 않았다.

## 검증

```powershell
python -m pytest ai/tests -q
python -m pytest ml/rag_generation/tests -q
python -m pytest ml -q -rs
```

mock 실행 테스트는 AI 의존성이 필요하다. ML CI에 해당 의존성이 없으면 실행 테스트만 건너뛴다.
그 테스트는 AI 환경에서 따로 실행한다. 자료 해시·정렬·실호출 차단 검사는 ML 환경에서도 수행한다.
Windows 샌드박스에서 비동기 실행이 멈추면 작업 경로 TEMP와 일반 검증 권한으로 재확인한다.
