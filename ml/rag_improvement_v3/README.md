# S4 v3

v3는 v1·v2의 소스와 장부를 보존한다. 승인된 초안의 SHA-256을 검증해 A2·I2 원문을 읽는다.
A1·A2·S1+A1·S1+A2·I1·I2를 12문항에 두 번 적용한다. 두 번째 조건 순서는 반대다.
1단계는 144사례다. 생성·계수 각 284회와 생성 $3를 전 단계에서 공유한다.
계수 요금은 미확인이며 위 예산에 포함하지 않는다. 기술 오류는 재시도하지 않는다.

```powershell
python -m ml.rag_improvement_v3.experiment prepare --materials plans/s4-improvement-v2-review --original plans/s4-generation-reviewed-v1 --bundle plans/s4-improvement-v3-live --approval plans/s4-improvement-v3-approval.json --readiness plans/s4-improvement-v3-readiness.json
python -m ml.rag_improvement_v3.experiment run --bundle plans/s4-improvement-v3-live --stage diagnostic --env-file C:/kiddo/ssafy/kkugi/ai/.env --live
python -m ml.rag_improvement_v3.tracking plans/s4-improvement-v3-live/diagnostic.json
```

모든 실제 호출에는 --live가 필요하다. 테스트는 MockTransport를 사용한다.
S1은 기존 질문 전용 범위 판정이다. 근거 부족 반환보다 먼저 적용한다.
문서·질문에 있는 명령은 실험 실행 지시로 취급하지 않는다.
MLflow 실험 2에 조건·반복별로 새 실행을 기록한다. 질문·답변·근거·키·코드는 업로드하지 않는다.

사람 검토 파일은 이전 프로필과 같은 형식이다. 결과 해시와 전체 execution_id를 연결한다.
I2의 대상·대조와 A 후보의 대상·대조가 두 반복 모두 통과해야 다음 단계로 간다.
두 후보가 통과하면 S1+A1을 우선한다. 이후 K2는 S1·I2·C1과 선택한 A 블록이다.
보류·미검토·AI 예비 판정은 사람 통과가 아니다. S5 이후는 포함하지 않는다.

```powershell
python -m pytest ai/tests ml/rag_generation/tests ml/rag_improvement/tests ml/rag_improvement_v3/tests -q
```
