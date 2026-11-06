# RAG 오프라인 검사 자료

전체 ML 검사는 과거 실험의 실제 회귀 자료를 사용한다. 자료가 없으면 실패하며 새 skip을 추가하지 않는다.
`fixtures/rag/archive-manifest.json`은 69개 보관 파일의 SHA-256을 고정한다.
실제 자료·승인·응답·원장은 Git에 넣지 않는다. `scope-contrasts.json`은 기존 범위 판정 예시만 분리한 fixture다.

## 실행

접근이 제한된 내부 보관소 또는 CI runner가 압축 해제한 묶음의 루트를 `RAG_TEST_ARCHIVE`로 지정한다.
묶음은 manifest의 상대 경로 구조를 그대로 사용한다. 키나 실호출 환경 파일은 필요하지 않다.

```sh
export RAG_TEST_ARCHIVE=/path/to/immutable-rag-test-archive
export MLFLOW_DISABLE_TELEMETRY=true
python -m ml.tests.rag_support stage
python -m pytest ml -q -rs -p ml.rag_compatibility.tests.test_latest_settings_integration
```

PowerShell에서는 `$env:RAG_TEST_ARCHIVE='자료 경로'`로 지정한다.
준비 도구는 해시를 모두 확인한 뒤 `inputs/plans/`만 현재 체크아웃의 `plans/`에 바이트 그대로 복사한다.
다른 내용이 이미 있으면 덮어쓰지 않고 실패한다. 활성 승인 저장소에는 아무것도 설치하지 않는다.
검사 출력에 실제 요청·응답·원장을 출력하거나 CI artifact로 업로드하지 않는다.

## 보관 범위와 검증 경계

- `inputs/plans/`: v2 검토 8파일, v1 평가 9파일, 승인된 프롬프트 초안·계획,
  readiness, v5·v11·v12 실제 회귀 자료, v10·v13 승인 자료다.
- `v10/`, `v13/`: 원래 frozen·binding·승인·readiness의 변경하지 않은 사본이다.
- `history/`: v7 및 누적 v7·v11·v12·v13 원장의 binding·checkpoint·ledger다.
- `index.json`: 원본에 기록된 경로를 보관 묶음의 파일에 연결한다. 이 파일도 해시 고정 대상이다.

`audit_frozen()`은 보관 자료의 바이트, 바인딩 일치, 기존 소스 해시, 승인·readiness 해시,
입력 해시와 실행 계획을 읽기 전용으로 검사한다. 과거 승인에서 새 위치의 실행 권한을 만들지 않는다.
기존 실행기의 `verify()`는 임시 모의 bundle을 실제 `prepare()`한 뒤 별도로 검사한다.
소스 변경·승인 변조·복사 bundle 거절 검사는 유지한다. 동결 실행 소스와 상수는 변경하지 않는다.

보호 검색 최종 10개와 실호출 재생 CLI용 전체 응답 번들은 이 묶음에 포함하지 않는다.
기존 `RAG_APPROVED_SUITE` 선택 검사와 그 실행 조건도 유지한다.
CI에서 자료 공급이 없으면 이 검사를 통과한 것으로 처리할 수 없다.

## CI 최초 등록

기존 내부 경로가 없으므로 GitLab의 [프로젝트 Secure Files](https://docs.gitlab.com/ci/secure_files/)로 공급한다.
File 변수에 평가 묶음 본문을 넣는 방식은 사용하지 않는다.
준비된 `rag-test-archive-20261106.zip`은 312,820바이트이며 ZIP 해시도 manifest에 고정했다.
프로젝트 관리자가 Settings → CI/CD → Secure files에 이 파일을 등록하고,
반환된 정수 ID를 `RAG_TEST_SECURE_FILE_ID` CI 변수로 지정한다.
등록에 필요한 원격 인증은 현재 작업 환경에서 확인되지 않았으므로 실제 등록·원격 CI 실행은 별도 완료 조건이다.

verify-ml은 기존 CI 프로젝트의 Secure Files 다운로드 API만 호출한다.
기본 `CI_JOB_TOKEN`은 해당 GitLab 서버의 인증 헤더에만 사용하며 리다이렉트를 따르지 않는다.
수신한 ZIP 및 각 파일 해시를 검증한 뒤 압축을 해제하고 시험 자료를 준비한다.
그 후 pytest에서는 모델 API를 포함한 외부 HTTP·DNS 연결을 차단한다.
이 다운로드 단계는 새 모델 실호출이나 S5 실행 권한을 부여하지 않는다.
