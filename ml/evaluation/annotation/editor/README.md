# 오프라인 부분 검수 화면

명시한 UI metadata bundle과 working SHA, 사진 파일 pin config로 새 HTML 한 파일을 만든다. 의존 모듈은 S372의 `annotation.partial_receipt`이다. 이 도구는 새 검증기 의미를 만들지 않는다. Python 표준 라이브러리와 기존 Node 테스트 런타임만 사용한다.

저장소 루트에서 실행한다. 입력·출력은 사용자가 별도 보관한다. 실제 사진·라벨·생성 HTML은 Git에 넣지 않는다.

```sh
python -m ml.evaluation.annotation.editor.build_ui --bundle <ui-metadata.json> --working <working.json> --config <image-pins.json> --output <new-review.html>
python -B -m unittest ml.evaluation.annotation.editor.test_editor -v
```

config 형식은 `{"images":{"photo-id":{"path":"local.png","sha256":"<actual digest>","mime_type":"image/png"}}}`이다. 상대 사진 경로는 config 파일 위치를 기준으로 한다. 사진 ID는 bundle의 선택 사진 ID 집합과 정확히 같아야 한다. bundle은 기존 annotation-ui-bundle-v1 metadata 형식이다. bundle은 사진별 base/regions, catalog/excluded와 네 source SHA를 갖는다. SHA는 caller가 고정한 실제 입력 근거다. HTML 생성은 최종 검수 승인이나 권리를 만들지 않는다.

출력은 배타 생성한다. 기존 파일은 덮어쓰지 않는다. 화면은 외부 요청과 localStorage를 사용하지 않는다. 닫기 전에 초안을 저장하고 같은 기준의 초안만 이어본다. 사람 확인 버튼 없이 확인 기록을 만들지 않는다. 부분 초안의 코드·경계·확인 snapshot은 strict 검증한다. 이 snapshot은 실제 working에 적용하지 않는다. 이름·경계·사진 완전성은 각기 다른 확인이다. 생성 HTML에는 사진이 포함되므로 로컬에서만 보관한다.

테스트는 합성 1픽셀 PNG bytes와 가상 좌표만 사용한다. 실제 사진·기하 정확도·브라우저 전체 동작을 검증한 것이 아니다. 테스트가 검증하는 범위는 다음과 같다.

- Node 합성 DOM에서 기존 Python receipt로의 왕복
- malformed HTML 옵션
- inline script 종료 문자열·import 충돌
- 경계 보존·오프라인 CSP 경계
