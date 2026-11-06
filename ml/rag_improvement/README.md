# S4 개선 실험 v2

승인된 지시문·범위 정책·새 질문을 기존 v1과 분리해 실행한다. 서비스 라우터에는 연결하지 않는다.
기존 v1 코드와 승인 장부는 수정하지 않는다. 새 프로필은 검토 자료 manifest의 고정 해시를 검증한다.

```powershell
python -m ml.rag_improvement.experiment prepare --materials plans/s4-improvement-v2-review --original plans/s4-generation-reviewed-v1 --bundle plans/s4-improvement-v2-live --approval plans/s4-improvement-v2-approval.json --readiness plans/s4-improvement-v2-readiness.json
python -m ml.rag_improvement.experiment run --bundle plans/s4-improvement-v2-live --stage diagnostic --env-file C:/kiddo/ssafy/kkugi/ai/.env --live
python -m ml.rag_improvement.tracking plans/s4-improvement-v2-live/diagnostic.json
```

기본 경로는 실호출을 허용하지 않는다. 테스트는 MockTransport로만 실행한다.
동시성은 1이고 재시도는 없다. 모든 단계의 생성·계수 호출 상한은 각각 200회다.
생성 비용 $2를 단일 승인 장부에서 공유한다. 미확인 계수 요금은 별도이며 무료로 기록하지 않는다.
실제 키는 명시한 env 파일에서만 읽고 출력하지 않는다. 키가 있어도 실행 승인을 대신하지 않는다.

1단계는 12문항×5조건이다. 2단계는 기존 노출된 60문항×B0/K1이다.
3단계는 새 확인 20문항×K1이다. 새 자료도 작성자에게 노출되었음을 기록한다.
2·3단계는 이전 결과 해시에 연결된 사람 검토 기록이 있어야 실행한다.
기록에는 reviewer_role=human, reviewer, continue_unchanged=true, judgments 전체가 필요하다.
각 judgment는 execution_id, semantic_pass, citation_pass를 가진다. AI 판정은 이 게이트를 열지 않는다.
평가용 상태·정답·문항 ID는 범위 판정이나 모델 입력에 사용하지 않는다.

시작 표시는 배타적으로 만든다. 중단 결과나 응답 유실 뒤에는 같은 단계를 재실행하지 않는다.
결과·요청·응답은 로컬에 보관한다. MLflow 실험 2에는 허용 목록으로 만든 측정값만 업로드한다.
pipeline_ms는 고정 검색 결과의 조회·요청 준비와 해당 사례의 실행 시간이다. 검색 점수 재계산 시간은 포함하지 않는다.
AI 예비 의미 판정과 사람 판정을 구분한다. S5 이후는 이 실행기에 포함하지 않는다.

```powershell
python -m pytest ai/tests ml/rag_generation/tests ml/rag_improvement/tests -q
```
