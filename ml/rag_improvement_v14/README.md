# 비용을 제한한 RAG 원인 대조

v14~v19는 S15P31E101-502의 로컬 실험이다. 운영 코드로 연결하지 않았다.
후보 채택 여부와 한계는 [결과 보고서](../../docs/ml/rag-quality-diagnosis-2026-11-06.md)에 있다.
모든 후보는 선별 단계에서 탈락했고, 누적 생성·계수411회 한도에 도달했다.

기존 실행을 재실행하거나 원장·승인·동결 파일을 수정하지 않는다.
`prepare`와 실행은 일회성이며 기존 경로가 있으면 거절한다. 선별 검수가 실패하면 반복을 거절한다.
v16은 검색 문서 제거2문항, v19는 입력 조합 예시6문항의 원인 분리 실험이다.

오프라인 검증은 worktree 루트에서 수행한다. 전역 네트워크 차단 플러그인을 사용한다.

시험 전에 [별도 보관 자료](../tests/README.md)를 준비한다. 선행 502 브랜치의 시험 지원 패치가 필요하다.
과거 승인 무결성과 현재 버전의 실제 inputs()·모의 bundle verify()를 모두 검사한다.

```powershell
$env:RAG_TEST_ARCHIVE='별도 보관 묶음의 절대 경로'
python -m ml.tests.rag_support stage
$env:MLFLOW_DISABLE_TELEMETRY='true'
python -m pytest ml/rag_improvement_v14 ml/rag_improvement_v15 ml/rag_improvement_v16 ml/rag_improvement_v17 ml/rag_improvement_v18 ml/rag_improvement_v19 -q -p ml.rag_compatibility.tests.test_latest_settings_integration
```

공식 API 외 목적지, 재시도, 자동 모델 대체는 없다. 새로운 실호출은 현재 잔여 한도0이므로 허용되지 않는다.
문항의 gold·기대 상태는 결과 검사에만 사용하며 생성 요청에는 보내지 않는다.
실제 제공자 원문과 인용 근거를 저장하고, 계수 요청과 생성 요청의 공통 입력을 대조한다.
검수는 구현 세션의 자체 검수이므로 독립 검수와 구분한다.
