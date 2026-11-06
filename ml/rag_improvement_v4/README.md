# S4 v4

승인된 원문을 보존하면서 근거 표현과 정보 요청을 비교한다.

E1은 SO의 문장 끝 감지 규칙만 사용한다. 구간의 text를 연결하면 공백·태그를 포함한 원문과 같아야 한다.
구간에 신뢰 등급을 붙이지 않는다. 인용은 기존 근거 ID로만 허용한다.
모든 처리 조건 R0~R3은 기존 S1을 먼저 적용한다.

1A는 4조건×12문항×3회다. 1B는 별도 scope_probe에서 I2·I3×5문항×3회를 비교한다.
scope_probe는 명시적인 승인과 1A의 기술 검증 완료를 요구한다. 이 역할에서만 S1과 점수 0 반환을 제외한다.
서비스 라우터·AI 계약·기존 코드에는 연결하지 않는다.

모든 단계·조건·반복·역할은 새 승인 장부에서 생성·계수 각 314회와 생성 $3를 공유한다.
계수 요금은 미확인이다. 기술 오류는 재시도하지 않는다. 기존 장부는 초기화하지 않는다.
1A·1B 사람 검토와 3회 모두의 통과가 있어야 R2 또는 R3를 선택한다. 두 후보가 통과하면 R2를 우선한다.
이후 60개 회귀와 20개 확인 평가도 사람 검토 게이트를 따른다. AI 판정은 사람 승인이 아니다.

실제 실행은 --live와 명시적인 env 파일을 요구한다. 키·모델만 읽으며 키를 출력하지 않는다.
MLflow 실험 2에는 역할·조건·반복별 측정과 해시만 기록한다. 원문·코드·키는 전송하지 않는다.

    python -m ml.rag_improvement_v4.experiment prepare --materials plans/s4-improvement-v2-review --original plans/s4-generation-reviewed-v1 --bundle plans/s4-improvement-v4-live --approval plans/s4-improvement-v4-approval.json --readiness plans/s4-improvement-v4-readiness.json
    python -m ml.rag_improvement_v4.experiment run --bundle plans/s4-improvement-v4-live --stage diagnostic --env-file C:/kiddo/ssafy/kkugi/ai/.env --live
    python -m ml.rag_improvement_v4.experiment run --bundle plans/s4-improvement-v4-live --stage scope_probe --env-file C:/kiddo/ssafy/kkugi/ai/.env --live
    python -m ml.rag_improvement_v4.tracking plans/s4-improvement-v4-live/diagnostic.json

입력·출력 한도와 보호 질문 10개를 유지한다. S5 이후는 포함하지 않는다.
