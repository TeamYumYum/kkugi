# 개발용 음식별 계약 사례

C01~C13의 요청/응답·후보선택·원출처·이전기록 호환을 명시적 합성 사례로 검사한다. 제품 API·DB·ADR·Schema를 확정하거나 실제 서비스와 통신하지 않는다. 사례의 SYNTHETIC 사람/음식/사진/번들/해시는 실제 인간 승인·권리 근거가 아니다.

```sh
python -m ml.evaluation.contract_examples.build_fixtures --output <new-synthetic-cases.json>
python -m ml.evaluation.contract_examples.verify_examples --fixture <synthetic-cases.json> --output <new-synthetic-result.json>
python -B -m unittest ml.evaluation.contract_examples.test_contract_examples -v
```

출력은 모두 배타 생성한다. 생성기는 고정된 합성 41사례만 쓴다. 외부 데이터는 받지 않는다. verifier는 명시한 synthetic scope와 미확정 상태를 검사한다. --output을 생략하면 verifier는 요약만 stdout으로 표시한다. 기존 결과를 덮어쓰지 않는다. 큰 생성 JSON은 Git에 넣을 필요가 없다.

사례는 다음 경우를 구분한다.

- unknown/failed/no_food/partial
- 등록되지 않은 음식/영양 없음
- 음식이 같은 서로 다른 영역
- 같은 영역의 코드중복 거부
- recognition+region+rank·소유권
- 원순위·변경 전출처 보존과 legacy 자동역승격 거부

max_regions·만료 정책·정확 공개 URL은 null/UNRESOLVED를 유지한다. 성공률·G3/G4·품질승인이나 운영 적용 허가를 만들지 않는다.
