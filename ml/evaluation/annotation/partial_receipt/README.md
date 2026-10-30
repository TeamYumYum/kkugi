# 부분 변경 초안 검증

`annotation-change-draft-v1`의 변경 초안만 검증한다. 이 형식은 완료 검수 반환 importer와 다르다. 이 도구는 원 working에 적용하거나 최종승인을 만들지 않는다. Python 표준 라이브러리만 사용한다. 사진·모델·네트워크는 읽지 않는다.

저장소 루트에서 모든 입력을 명시한다.

```sh
python -m ml.evaluation.annotation.partial_receipt.receipt <draft.json> --bundle <bundle.json> --working <working.json>
python -B -m unittest ml.evaluation.annotation.partial_receipt.test_receipt -v
```

출력은 stdout JSON이다. 통과는 종료 0, 거부는 2다. `draft_valid`는 고정 기준 SHA·before 값·선택 영역·상태/코드/좌표·클릭 snapshot의 기술적 정합성만 뜻한다. 실제 인간 신원이나 권리 사실을 인증하지 않는다. `applied`와 `final_approval`는 항상 false다. 미완료 영역을 포함한 부분 초안은 허용하지만 승인 승격·충돌·선택 밖 영역은 거부한다.

테스트는 명시 합성 사진/음식/확인자를 사용한다. 실제 자료는 포함하지 않는다. 테스트는 Python JSON roundtrip을 검증한다. 브라우저나 JS UI를 실행했다고 주장하지 않는다. HTML 옵션 파싱·Node UI 생성 초안과의 통합은 별도 UI 변경 S373의 인수 범위다. 원사용자 클릭이나 승인 정보를 자동 생성하지 않는다.
