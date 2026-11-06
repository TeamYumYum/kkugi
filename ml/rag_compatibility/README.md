# 최신 서버 설정과 동결 RAG 실행기의 모의 호환 검증

기존 Jira S15P31E101-502의 최신 main 설정 통합을 검증한다. 현재 통합은 엄격(strict) 변경이며 S5 구현이나 운영 전환이 아니다.
서버 소비자는 `app.server_config`, 동결 RAG는 기존 `app.config`를 사용한다. 과거 실험 소스·승인·원장은 그대로 보존한다.

## 검증 대상과 범위

과거 비호환 재현용 테스트는 기존 main 커밋 `a6f179b848e88f4d5320ff247dabfbdb6e9eb311`을 고정해 `git show`로 읽는다.
네트워크 fetch·Jira·MLflow·모델 API를 호출하지 않는다. 스냅샷의 커밋과 파일 SHA-256은 임시 경로의
`latest-config-snapshot*/manifest.json`에 남긴다. 최초 확인 대상은 `a6f179b848e88f4d5320ff247dabfbdb6e9eb311`이다.

역사적 `Settings` 스냅샷 테스트와 실제 통합된 `server_config`의 양성 테스트를 구분한다.
통합 공간은 최신 main을 포함하고 서버 소비자의 import를 실제 서버 팩토리로 옮겼다.
동결 실행 소스의 실제 의존 파일은 같은 bytes로 보존해 소스 해시를 유지한다.
모의 실행의 승인·원장은 테스트 임시 경로에만 만들고 실제 원장을 쓰거나 기존 승인을 수정하지 않는다.

## 설정과 프로토콜의 관계

| 항목 | 최신 서버 | 동결 RAG 실험 | 판정 |
| --- | --- | --- | --- |
| 설정 생성 | `app.server_config.load_settings()` | `app.config.load_settings()`와 `dataclasses.replace()` | 문맥별 기본값을 유지하며 필드가 섞이지 않는다. |
| 직접 `Settings(...)` 생성 | 신규 provider·base URL에 기본값 제공 | 기존 생성자 원문 유지 | 기존 필드만의 호출과 새 서버 필드를 가진 호출이 모두 가능하다. |
| `OPENAI_MODEL` 기본값 | `gpt-4.1-mini` | 승인된 `gpt-5.4-mini-2026-03-17`만 허용 | 기본값에 의존하면 RAG가 호출 전에 거절한다. |
| `OPENAI_API_KEY` | 같은 변수 이름 | 별도 파일의 합성 값으로 검사 | 실제 키·개인 환경 파일은 읽지 않는다. |
| `LLM_PROVIDER` | Claude/OpenAI 공급자를 선택 | RAG 호출 활성화나 공급자를 바꾸지 않는다. | 서버 선택과 실험 승인은 별개다. |
| `CLAUDE_MOCK` | 서버 호출을 mock으로 반환 | RAG는 MockTransport 또는 검증된 live 실행으로 제어한다. | 이 변수만으로 RAG 실호출 여부를 판단하면 안 된다. |
| `OPENAI_BASE_URL` | 서버가 사용하고 끝의 `/v1`을 정규화한다. | 승인된 직접 OpenAI 호스트를 고정 사용한다. | 서버의 프록시 주소가 RAG로 전달되는 계약은 없다. |
| API 형식 | `/v1/chat/completions`, messages | `/v1/responses/input_tokens`와 `/v1/responses`, strict schema | 두 어댑터를 그대로 교환할 수 없다. |
| RAG `--env-file` | 서버는 자동으로 읽지 않는다. | 키·모델만 설정 객체에 교체한다. | 파일 안의 provider/base URL은 무시하고 기존 프로세스 값을 보존한다. |

서버 환경의 `OPENAI_MODEL`을 RAG 모델로 전역 변경하면 서버도 그 값을 읽는다.
RAG용 별도 파일을 `--env-file`로 읽고 서버와 실행 프로세스를 구분하는 기존 방식을 유지한다.
이 로더는 `os.environ`을 변경하지 않는다. 새로운 변수나 환경 파일 형식은 도입하지 않았다.

## 해결한 차이와 과거 기록

원본 `ai/tests/test_openai_config.py`는 수정 없이 실제 통합된 RAG 설정에서 통과해야 한다.
서버 기본 모델4.1-mini와 RAG의 빈 기본 모델을 각 팩토리로 분리했고, OpenAI 키는 양쪽 repr에서 숨긴다.
서버 Settings는 GMS 키도 숨긴다. 서버 공급자·URL의 신규 필드에는 기본값을 주어 생성자 차이도 해결했다.
과거 raw-main 스냅샷의 두 AssertionError는 역사적 음성 검사로만 유지한다. 이를 현재 통합 코드의 미해결 문제로 표시하지 않는다.

기존 RAG의 소스 해시에는 `ai/app/config.py`도 포함된다. 최신 설정 소스를 반영하면 과거 승인·결과의 해시와 달라진다.
통합에서는 이 기존 파일과 RAG 의존 소스를 그대로 유지하고 서버용 모듈만 추가했다.
기존 해시·승인을 새 값으로 덮거나 검증 함수를 무력화하지 않았다.
과거 자료는 [검사 자료 안내](../tests/README.md)에 따라 별도 보관 묶음으로 공급한다.
기존 frozen·binding·승인·입력의 바이트와 소스 해시를 읽기 전용으로 먼저 검사한다.
이어서 임시 경로에 실제 prepare한 모의 bundle의 verify가 성공하는지 검사하고,
소스 변경을 모사하면 같은 verify가 거절하는지 확인한다.
과거 실행 경로·승인 바인딩은 수정하지 않으며, 복사 bundle 주소의 거절을 소스 변조 검증 성공으로 취급하지 않는다.

최신 영역 규칙은 서비스 LLM 호출을 `claude_service.call_claude`로 모으지만, 동결 RAG 실험은 Responses·계수·원장 계약을 갖는다.
현재 서버 gateway 규칙과 승인된 `ml/` 독립 S4 실험의 범위를 영역 규칙에 구분했다.
RAG를 서버 gateway나 `/ai/chat`에 연결하지 않았고, 기존 원본 RAG 검사의 기대값도 바꾸지 않았다.

## 오프라인 테스트

```powershell
$env:MLFLOW_DISABLE_TELEMETRY='true'
$env:RAG_TEST_ARCHIVE='별도 보관 묶음의 절대 경로'
python -m ml.tests.rag_support stage
python -m pytest ml/rag_compatibility/tests -p ml.rag_compatibility.tests.test_latest_settings_integration -q --basetemp plans/config-compat-test-temp-NN
# 필수 ML·AI 전체 검증에도 같은 차단 플러그인을 적용한다.
python -m pytest ml ai/tests -p ml.rag_compatibility.tests.test_latest_settings_integration -q --basetemp plans/config-compat-test-full-NN
```

테스트는 합성 키와 임시 파일을 사용한다. 실제 HTTP transport·urllib·원격 DNS/소켓 연결을 차단한다.
Windows asyncio의 내부 루프백 소켓 쌍은 허용하지만 실제 HTTP 전송은 허용하지 않는다.
잘못된 실전 transport 사용이 차단되는 음성 검사도 포함한다. 이때 서버로 전송된 요청은 없다.
`-p`는 차단 훅을 pytest의 sessionstart부터 종료 처리까지 유지한다. 실행 전 환경 변수는 MLflow SDK 텔레메트리를 끈다.
이는 플러그인 임포트 이전이나 다른 프로세스의 패킷을 측정하는 도구가 아니다.
`offline-network-audit.json`의 `external_transmissions=0`은 테스트한 HTTP·DNS·연결 차단 정책의 불변값이며,
독립적인 네트워크 패킷 계측치가 아니다. `blocked_attempts`에는 sessionfinish까지 차단 함수가 실행된 횟수를 기록한다.
그 이후 프로세스 종료까지도 차단은 유지되지만 이미 저장한 집계 파일에 종료 시도 횟수를 추가하지는 않는다.

- 최신 서버 mock 경로가 공급자에 관계없이 transport를 쓰지 않는지 검사한다.
- 별도의 모의 앱 호출로 서버의 Chat Completions 형식을 확인한다.
- 실제 RAG v10 실행기의 36행·계획30회·최종30회와 계수60회를 MockTransport로 검사한다.
- 계수·생성 입력 일치, 공식 RAG 호스트 고정, `store=false`, 고정 모델, 기존 상태별 스키마를 검사한다.
- 누락 키·다른 모델·실호출 승인 부재·설정 소스 변경 시 거절을 검사한다.
- 앱 환경이 별도 RAG 파일에 의해 바뀌지 않는지 검사한다.

모의 응답은 프로토콜 연결 확인용 합성 답변이다. 의미·인용 품질, 모델 성능 또는 S4 품질 기준의 새 결과가 아니다.
실제 실험 호출·비용·MLflow 기록·보호 최종10·S5 이후는 추가하지 않는다.
