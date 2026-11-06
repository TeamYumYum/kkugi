# v13 S4 진단 실호출 경로

기존 v13 오프라인 요청·스키마·검증기를 보존한 별도 실행 모듈이다.
실호출은 새 승인과 동결 결합, 명시적인 --live가 있어야 가능하다.
기존 Client의 공식 API 호스트와 계수·Responses 경로만 사용한다.
환경 프록시·리다이렉트·재시도·대체 호스트를 사용하지 않는다.

기존12개 질문을3회 반복해36개 결과 행을 만든다.
로컬 범위 판정6행은 호출하지 않는다. 나머지30행에 질문 추출과 최종 판단을 적용한다.
계수와 생성은 각각60회이며 입력·스키마를 동일하게 유지한다.
모델 snapshot과 입력6000·출력800·12000바이트 한도도 유지한다.

새 누적 원장은 기존 네 원장을 잠그고 읽기만 한다.
기준351회와 생성비$0.75586875를 검증하고 새 원장에만 추가 기록한다.
누적 생성·계수411회와 생성비3달러를 넘기면 호출을 거절한다.
계수 요금은 별도 미확인 항목으로 남긴다.

제공자 원문·해석 구조·표시 결과·결합 해시·사용량을 분리해 저장한다.
계수 뒤 입력 파일이나 앞 응답이 바뀌면 생성을 막는다.
기술 오류가 나면 남은 행을 호출하지 않는다. 응답 손실은 미정산 예약으로 남긴다.
시작한 진단을 재실행하거나 S5 이후로 진행하는 기능은 없다.

검증 명령은 저장소 루트에서 실행한다.

```powershell
$env:MLFLOW_DISABLE_TELEMETRY='true'
python -m pytest ml/rag_improvement_v13_live/tests -p ml.rag_compatibility.tests.test_latest_settings_integration -q
python -m pytest ml ai/tests -p ml.rag_compatibility.tests.test_latest_settings_integration -q
```

진단 실행에는 prepare로 고유한 bundle과 승인을 먼저 결합한다.
그 뒤 run --bundle 경로 --stage diagnostic --env-file 비공개환경파일 --live로 실행한다.
서버에 연결하지 않는다. 의미 품질은 독립 검수 전 미확정이다.
