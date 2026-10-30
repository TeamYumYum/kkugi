# 부분 초안으로 미승인 사본 만들기

이 도구는 S372의 `partial_receipt`를 직접 import하여 초안을 검증한다. 그 뒤 원 working을 보존한 새 사본과 기술적 적용 영수증만 생성한다. 최종승인·사진완전성·GT·권리·학습·독립평가 자격을 올리지 않는다. 운영 적용이나 활성 working 교체도 하지 않는다.

저장소 루트에서 명시 입력으로 실행한다.

```sh
python -m ml.evaluation.annotation.draft_apply.apply_draft <draft.json> --source-manifest <sources.json> --expected-manifest-sha256 <digest> --output-dir <tool-directory/new-copy> --operator <technical-copy-operator>
python -B -m unittest ml.evaluation.annotation.draft_apply.test_apply_draft -v
```

source manifest 최상위 키는 validator/bundle/working/packet/catalog/selection 여섯 개다. 각 값은 `{"path":"relative-or-absolute-file","sha256":"<64 lowercase hex>"}`만 갖는다. 상대 경로는 manifest 위치를 기준으로 한다. validator는 설치된 S372 receipt 파일 경로와 SHA가 일치해야 한다. 예상 manifest SHA는 호출자가 별도로 고정해야 한다. 해시는 파일 정체성만 묶는다. 인간 신원·승인·사진/라벨 이용권은 증명하지 않는다.

출력은 도구 디렉터리의 새 하위 디렉터리만 허용한다. 기존 경로를 덮어쓰지 않는다. 입력 source·draft·manifest는 실행 전후에 검사한다. 중간에 실패하면 남은 사본을 성공으로 취급하지 않는다. 성공 영수증이 없는 부분 출력은 별도 확인 대상이다. operator는 기술 복사 담당자 감사값이다. 이 값은 사람 승인 필드에 쓰지 않는다. 초안의 실제 확인 증거는 감사정보에 보존한다. 자동 확인은 만들지 않는다.

합성 테스트는 실제 사람·사진·라벨을 포함하지 않는다. 영문 SYNTHETIC/TEST_ONLY 등 마커는 기존 도구의 입력 거부 조건이다. 그래서 정상 경로의 가상 자료는 별도 문자열을 쓴다. 마커 거부 반례도 유지한다. 실제자료 또는 가중치 접근은 없다.
