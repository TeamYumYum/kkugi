# 완료 검수 반환 검증

표준 라이브러리만 사용하는 오프라인 검증 도구다. 사진이나 모델을 읽지 않는다. 전체 사진·영역의 필수 필드, 음식 코드·표준명, 경계 좌표, 검수자와 승인자·시각, 입력 SHA를 검사한다. 부분 변경 초안인 `annotation-change-draft-v1`과 형식이 다르다.

저장소 루트에서 입력을 명시한다. 입력 데이터는 별도로 보관한다. 예시는 실제 데이터 경로가 아니다.

```sh
python -m ml.evaluation.annotation.full_review.review_import template --packet <packet.json> --catalog <catalog.json> --output <new-template.json>
python -m ml.evaluation.annotation.full_review.review_import validate --packet <packet.json> --catalog <catalog.json> --input <submitted.json> --output <new-result.json>
python -B -m unittest ml.evaluation.annotation.full_review.test_review_import -v
```

출력 경로가 이미 있으면 덮어쓰지 않는다. 검증 성공은 종료 코드 0, 거부는 2다. 검증 결과의 `accepted`는 이 형식의 기술적 완전성만 뜻한다. 실제 검수자 신원·승인 진실성은 별도 감사 대상이다. 모든 학습·S5·권리·군집·독립 평가 자격은 항상 false로 남긴다. 템플릿은 미확인·미승인 상태로 생성되므로 완료 검증을 통과하지 않는다.

회귀 테스트의 사진 ID·음식·승인자는 명시적 합성 문자열이다. 실제 사진·라벨·계정·권한 자료를 Git에 넣지 않는다. 호출자는 승인 내용이나 인간 확인을 자동 생성하면 안 된다. 이 도구는 실제 입력 패킷의 발급 정책이나 최종 GT 승인을 대신하지 않는다.
