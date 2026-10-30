# 로컬 CPU 개발 진단 어댑터

`adapter.py`는 기존 분류기를 CPU로 열고 영역별 전체 클래스 Top5 원코드를 반환한다. 검수 완료된 개발 정답과 예측을 기존 W02 위치 대응·exact 함수로 채점한다. 기존 합성 전용 engine을 호출하거나 synthetic 플래그를 바꾸지 않는다. 서비스·게이트·sim·신뢰구간·품질 판정을 제공하지 않는다.

입력 계약:

- `open_cpu(folder)`: model.onnx/classes.json/preprocess.json 세 파일의 폴더. 호출자는 실험 manifest에 세 SHA256을 고정한다.
- `classify_regions(classifier, upright_rgb, boxes)`: EXIF 보정 완료 RGB PIL 이미지, 보정된 픽셀 좌표 xyxy 목록. 전체 모델 클래스에 대해 추론한다. 정답별 후보 축소는 없다. 동률은 원래 클래스 index 순이다. 원시 좌표는 Slot에 보존하고 런타임 크롭에만 정수 반올림한다. 기존 런타임의 crop margin 및 8px 미만 전체 이미지 fallback도 그대로 적용된다. 그래서 이를 실험에 기록해야 한다.
- `bind_owl_cache(record, ...)`: 기존 `{size:[w,h], dets:[{box:[x0,y0,x1,y1],...}]}` 한 행, 이미지·검출 파일의 실제/기대 SHA256, upright 크기, provenance 검토 완료 bool. 이미지의 기대 해시는 검출 결과와 별개로 확보한 연결 기록이어야 한다. 이 함수는 전달된 해시의 진실성이나 과거 가중치 revision을 증명하지 않는다.
- `exact_diagnostic(photos, predictions, dictionary)`: 다음 세 입력을 받는다.
  - 검수 완료 Photo 객체 iterable
  - photo ID→Slot tuple 사전
  - 승인 원코드 및 이름 확정 지원 밖 코드를 포함하는 tuple 사전

  사진 입력을 고정해 generator도 동일 처리한다. 누락 예측은 실패다. 정답 dictionary 미등록·검수 미완료는 오류다. 지원 밖 이름을 분모에서 빼기 위해 사전을 축소해서는 안 된다.

출력은 사진별 및 전체 음식 수·정확 성공 수·탐지 TP/FP/FN·오류 슬롯이다. 분모0이면 성공률을 만들지 않는다. 입력이 개발 자료임을 호출자가 확인해야 한다. 독립성은 자동 추정하지 않는다. 실제 데이터 담당의 전송 형식은 아직 미확정이므로 JSON 라벨을 임의로 변환하는 loader는 없다. 외부 DTO나 평가 계약은 정하지 않는다. 검수 담당자가 Photo/Truth에 명시적으로 매핑한다.

전체 사진·정답 영역·검출 영역 실험은 각각 별도로 수행한다. 정답 영역 결과를 전체 과정 성공률로 표시하지 않는다. 호출자는 실험별 manifest에 모델·클래스·전처리의 세 SHA256과 실제 입력 출처를 별도로 고정해야 한다. 이 패키지는 실자료나 실행 환경을 포함하지 않는다.


## 부분 분류 진단

`partial_runner.py`는 호출자가 전달한 taxonomy consumer와 고정 입력을 사용하는 초기 개발 진단 CLI다. 이 CLI는 AI 제안과 일치한 부분 자료를 관측한다. 전체 음식 GT·S5·품질 게이트는 제공하지 않는다. 원사진·검수 자료·consumer 구현과 release는 포함하지 않는다. 최근 한정 실험의 CPU2/900초 supervisor·Windows 보유 프로세스 handle·전체 환경 guard·원자 checkpoint는 이 CLI에 포함되지 않는다. 다중 모델 실행은 호출자가 별도로 검토·승인한 개발 환경에서만 수행한다.
