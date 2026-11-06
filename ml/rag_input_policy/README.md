# 제품별 수치가 없는 질문의 추가 자료 요청

이 패키지는 S15P31E101-502의 오프라인 생성 실험이다. 서비스에는 연결하지 않았다.
제품별 영양 수치를 일반 설명으로 대체하는 오류를 막기 위해, 한국어 단일 질문에서 지원하는 목표가 명확하고 검색된 근거가 모두 검토한 교육 자료일 때 필요한 자료를 직접 요청한다.

`policy.ReferenceIndex(corpus, chunks)`로 검토된 검색 자료를 한 번 확인한 뒤
`policy.answer_or_fallback(question, evidence, index, fallback, extra_context=...)`를 호출한다.
기존 동기식 처리 함수 `fallback(question, evidence)`에는 원래 입력이 그대로 전달된다.
대화 이력·첨부·검색 근거 외의 입력이 있으면 호출자가 `extra_context=True`를 지정해야 한다.
다른 코퍼스는 인덱스 생성 시 거부하므로 재검토 전에는 이 경로를 사용하지 않는다.
이 패키지는 계산기나 임의 문장의 의도 분류기가 아니다.

아래 명령은 작업 공간 루트에서 실행한다. 재생에는 해당 PC에 보존된 실험 자료가 필요하다.
출력은 덮어쓰지 않으므로 새 파일명을 사용한다. API 키는 필요하지 않다.

시험 전에 [별도 보관 자료](../tests/README.md)를 준비한다. 선행 502 브랜치의 시험 지원 패치가 필요하다.
과거 승인 무결성과 현재 버전의 실제 inputs()·모의 bundle verify()를 모두 검사한다.

```powershell
$env:RAG_TEST_ARCHIVE='별도 보관 묶음의 절대 경로'
python -m ml.tests.rag_support stage
python -m pytest ml/rag_input_policy/tests -q -p ml.rag_compatibility.tests.test_latest_settings_integration
python -m ml.rag_input_policy.evaluate --output plans/input-policy-screen-reproduced.json
python -m ml.rag_input_policy.replay_v12 --output plans/input-policy-v12-reproduced.json
```

[결과 보고서](../../docs/ml/rag-quality-diagnosis-2026-11-06.md)에 이전 답변과 달라진 점, 비용, 검증 범위를 기록했다.

시험용 69개 자료 묶음은 위 pytest용이다. evaluate·replay_v12 CLI에는 기존 전체 실행 번들과 원래 승인 경로가 별도로 필요하다.

## 신규 질문으로 정책 검사

S15P31E101-552의 합성 입력 80건은 저장소의 고정 fixture를 사용한다.
위 자료 준비 후 다음 명령으로 분기와 추가 자료 요청을 평가할 수 있다.

```powershell
python -m ml.rag_input_policy.evaluate_new_questions --split development --output plans/new-policy-development.json
python -m ml.rag_input_policy.evaluate_new_questions --split confirmation --output plans/new-policy-confirmation.json
```

[전후 결과와 평가 범위](../../docs/ml/rag-input-policy-new-questions-2026-11-06.md)에 문항별 판정과 한계를 기록했다.
