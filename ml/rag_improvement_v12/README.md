# S4 v12 자료 분해와 독립 상태 판단

S15P31E101-502의 별도 오프라인 진단 모듈이다. 서버 라우터에는 연결하지 않는다.
키워드+SO 검색과 E1 근거, 원본 인용 ID, 범위 게이트와 기존 평가 기준을 유지한다.

첫 모델 호출은 요청 결과와 자료 경로를 분해한다. 한 경로의 `all_of` 입력은 모두 함께 필요하고,
`paths`의 다른 경로는 각각 독립적으로 충분한 대안이어야 한다.
첫 호출은 최종 상태를 고르지 않는다. 둘째 호출은 원래 근거를 다시 확인해 세 상태 중 하나를 선택한다.
최종 JSON의 상태·문구·ID를 사후 보정하지 않는다. 이 구조가 의미적 정확성을 보장하지는 않는다.

## 호출과 예산

- 진단은 기존12문항을3회씩 수행한다. 로컬 반환6행과 모델 경로30행이다.
- 모델 경로마다 계획·최종 각1회이며 생성과 계수는 각각 최대60회다.
- 기존 v7·v8~v10·v11 원장은 고정된 해시와291회/$0.64556700을 검증한다. 파일을 수정하지 않는다.
- 새 공용 후속 원장은 과거 사용량을 합산해 누적 생성·계수 각각351회, 생성비3달러를 강제한다.
- 과거 세 원장과 후속 원장의 실행 잠금을 함께 잡는다. 결과 폴더를 바꾸어도 한도가 초기화되지 않는다.
- 미확인 계수 요금은 기존 수용 조건을 유지하며 생성비에 포함하거나 무료로 기록하지 않는다.
- 고정 모델·reasoning none·입력6000·출력800·12000바이트·순차·재시도0을 유지한다.
- 기술 오류·미정산·검토/중간 결과 변조에서 후속 호출을 멈춘다. 실행을 자동 재시작하지 않는다.

실행에는 해시로 고정된 사용자 승인·준비 자료와 명시적인 `--live`가 필요하다.
실제 키는 명시한 개인 환경 파일에서만 읽으며 명령줄이나 결과에 기록하지 않는다.

```powershell
python -m ml.rag_improvement_v12.experiment prepare --materials plans/s4-improvement-v2-review --original plans/s4-generation-reviewed-v1 --bundle plans/s4-improvement-v12-live --approval plans/s4-improvement-v12-approval.json --readiness plans/s4-improvement-v12-readiness.json
python -m ml.rag_improvement_v12.experiment run --bundle plans/s4-improvement-v12-live --stage diagnostic --env-file C:/kiddo/ssafy/kkugi/ai/.env --live
```

## 검증과 판정

```powershell
$env:MLFLOW_DISABLE_TELEMETRY='true'
python -m pytest ml ai/tests -p ml.rag_compatibility.tests.test_latest_settings_integration -q
```

모의 테스트는 `httpx.MockTransport`를 사용하고 실제 외부 통신은 기존 pytest 플러그인으로 차단한다.
과거 보호 최종10개는 해시만 확인하고 내용은 열람하지 않는다. 준비 확인20개도 이번 범위에 없다.
모의 통과와 실제 생성 품질을 구분한다. 실제 진단의 의미·인용은 별도 AI 세션이 검수한다.
진단12문항 각각3/3 통과가 필요하며 보류는 통과가 아니다. 회귀·준비 확인·S5 이후 실행 기능은 제공하지 않는다.

`tracking.py`는 기존 MLflow 실험ID2에 허용된 지표·해시만 기록한다.
질문·계획·답변·근거·검수 메모·Secret은 원격 요약에서 제외한다. 과거 실행은 변경하지 않는다.

계획 지시문·최종 지시문은 v11의 P5 원문과 같다. 변경은 scope·paths의 스키마 관계와 새 승인·누적 원장이다.
