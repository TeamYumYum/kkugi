# RAG 검색 학습과 비교

일반 성인 영양 지식의 오프라인 검색을 평가한다. 생성 모델과 제품의 chat 라우터는 호출하지 않는다.
S15P31E101-445의 승인 플랜과 `s1-v1` 자료를 사용한다.

## 실행

저장소 루트에서 실행한다. Python 3.12 가상환경에 `requirements.txt`를 설치한다.
모델은 승인된 revision과 공식 가중치 해시를 확인하여 로컬에 준비한다.
모델·원문·벡터와 평가 데이터는 커밋하지 않는다. 현재 위치는 Git에서 제외된 `plans/rag-artifacts/`다.

```powershell
python -m ml.rag.prepare plans/S15P31E101-445-S1.md plans/rag-artifacts/data
python -m ml.rag.run plans/rag-artifacts keyword
python -m ml.rag.run plans/rag-artifacts e5
python -m ml.rag.run plans/rag-artifacts bge
python -m ml.rag.run plans/rag-artifacts kure
python -m ml.rag.search plans/rag-artifacts e5 "식품 열량은 무엇인가요?" -k 3
python -m ml.rag.track plans/rag-artifacts/results/e5-1.json
```

모델별 실행은 별도 프로세스에서 순서대로 수행한다. `--round 2`로 실행 회차를 구분한다.
추적 도구는 기존 `kkugi-data` SSH 별칭으로 MLflow 실험 ID `2`에 기록한다.
연결 실패 시 로컬 결과를 보존한다. 결과 해시가 같은 완료 run은 재사용한다.

## 비교 기준

- 문서는 24개다. 각 요약의 본문만 임베딩한다. 제목과 정답은 넣지 않는다.
- 공통 청크 크기는 문자 180개, 겹침은 0개다. 현재 짧은 문서는 모두 한 청크에 들어간다.
- 모델별 접두사·토크나이저·풀링은 공식 설정을 따른다. 잘린 입력은 평가하지 않고 실패시킨다.
- CPU 8스레드와 float32를 사용한다. 질문별 준비 실행 후 5회 측정한다.
- 개발 질문 20개 중 답변 가능한 16개만 Recall·Hit·MRR의 분모에 넣는다.
- 원문 해시와 문자 구간을 추적한다. 같은 문단 ID라도 승인된 지지 요약이 다르면 정답으로 세지 않는다.
- 여러 청크로 나뉜 지지 요약은 해당 요약의 전체 구간을 확보해야 근거로 인정한다.
- 최종 확인 질문 파일은 비교 실행기가 읽지 않는다. 모델 선택 후 별도로 평가한다.

FDA 원문은 직접 Python 접근이 차단되어 웹 도구로 확인한 동일 공식 본문의 근거 구간을 고정했다.
그 외 출처는 지정한 다섯 URL 안에서만 읽는다. 웹 전체를 수집하지 않는다.
S1의 승인된 내용은 바꾸지 않는다. 원문 변경으로 구간을 찾지 못하면 변환을 중단한다.

## 검증

```powershell
python -m unittest discover -s ml/rag/tests -v
python -m pytest ai/tests -q
```

첫 명령은 외부 네트워크와 모델 다운로드 없이 고정 fixture를 사용한다.
AI 테스트는 `ai/requirements.txt`의 검증 환경에서 실행한다.
실제 모델 검색 품질은 단위 테스트와 구분하여 MLflow에 기록한다.
현재 요약과 질문은 작아서 긴 문서 검색과 운영 품질을 대표하지 않는다.

## 승인된 개발 평가 v2

`dev-v2`는 기존 24문서에 긴 문서 6개를 더한다. 기존 개발 20개와 신규 40개를 섞어서 평균내지 않는다.
최종 확인용 10개는 계속 보존한다. 새 의존성이나 생성 단계는 추가하지 않는다.

| 조건 | 문서 / 청크 | 개발 질문 | 목적 |
| --- | --- | --- | --- |
| A | 기존 24 / 24 | 기존 20 (답변 가능 16) | 기존 채점 및 보존한 v1 결과와 일치 확인 |
| B | 확장 30 / 55 | 기존 20 (답변 가능 16) | 문서 확장이 기존 질문에 미치는 영향 |
| C | 확장 30 / 55 | 신규 40 (답변 가능 32) | 동의어·생략·유사 개념·다중 근거 평가 |

`grounding-v2` 채점기는 필수 근거 그룹마다 완전한 대안 하나를 요구한다. 대안 안의 여러 구간은 모두 확보해야 한다.
문서·본문 해시·출처 해시가 일치하는 청크 구간의 합집합으로 필요한 문장만 판정한다.
중복 근거 그룹은 분모를 늘리지 않는다. 범위 밖 질문은 검색 품질의 분모에서 제외하며, 거절 성능을 평가한 것으로 해석하지 않는다.

아래 변환은 로컬에 보존한 승인 초안·기존 S01~S05 스냅샷과 새 FDA S06~S09 스냅샷을 전제로 한다.
새 스냅샷은 suite의 `sources/` 아래에 웹 도구로 확인한 공식 본문 줄과 별도 S08 123번 줄로 보존했다.
변환기가 웹 페이지를 다시 수집하지 않는다. 원문 정규화·문자 위치·해시는 `source-manifest.json`에 기록한다.

```powershell
python -m ml.rag.prepare_v2 plans/S15P31E101-445-dev-v2-draft.md plans/rag-artifacts/data plans/rag-artifacts-v2/data-reviewed
python -m ml.rag.audit_v2 plans/rag-artifacts-v2/data-reviewed --protected plans/S15P31E101-445-dev-v2-protected.json
$env:RAG_APPROVED_SUITE='plans/rag-artifacts-v2/data-reviewed'
python -m unittest discover -s ml/rag/tests -v
python -m ml.rag.run plans/rag-artifacts e5 --round 2 --suite plans/rag-artifacts-v2/data-reviewed --condition C
python -m ml.rag.track plans/rag-artifacts/results/dev-v2/C/e5-2.json
```

실제 비교는 2·3회차를 사용한다. 1회차 예비 결과와 수정 전 데이터는 보존하되 집계하지 않는다.
파일이 이미 존재하면 실행을 중단한다. 인덱스와 결과는 `dev-v2/<조건>/`으로 구분한다.
같은 버전의 파일이나 원문을 변경했다면 기존 측정 결과를 재사용하지 말고 새 버전 경로를 준비한다.
MLflow 실험 ID 2에 버전·조건·데이터·채점기·코드 해시와 질문별 결과를 남긴다.

앞·중간·뒤 분류는 긴 문서 정답 구간 시작 위치의 3등분이다. 여러 위치가 있는 질문은 분류가 겹친다.
경계 분류는 대안 중 어느 구간이라도 180자 청크 경계를 넘는다는 뜻이다. 모든 대안에 두 청크가 필수라는 뜻은 아니다.
`long_dependency_by_gold`는 선언한 정답 대안 중 기존 24개 요약만으로 완성되는 대안이 없는지 나타낸다.
이 분류는 정답 표 기준이며 모든 가능한 의미상 대안에 대한 증명은 아니다.

## 승인된 청크 정책 비교 chunk-v3

데이터 `dev-v2`와 채점기 `grounding-v2`를 고정하고 B/C에서 아래 정책을 따로 비교한다.

| 정책 | 청킹 | 겹침 | 같은 문서 최대 청크 |
| --- | --- | --- | --- |
| R0 | 고정 180자 | 0 | 제한 없음 |
| S1 | 완전한 문장을 180자까지 묶음 | 0 | 제한 없음 |
| O1 | 고정 180자 | 45자 | 제한 없음 |
| D1 | R0와 동일 | 0 | 2개 |

S1은 원래 플랜의 단계명이 아니라 이번 비교의 정책 ID다. 소수점·고정 약어와 닫는 인용 부호를 처리하며,
문장 단위가 상한보다 길 때만 180자로 나눈다. 본문을 다시 쓰지 않고 원본 문자 좌표를 유지한다.
D1은 전체 후보를 R0와 같은 점수·동점 규칙으로 정렬한 후 순서대로 선택한다. 상위 5개 밖의 후보도 확인한다.
R0/D1은 인덱스를 공유하며 B/C도 같은 인덱스를 재사용한다. 새 인덱스는 별도 경로에 둔다.
인덱스 manifest는 청크·벡터뿐 아니라 구축 시간·최대 토큰 기록의 체크섬도 추적한다.

```powershell
$env:RAG_APPROVED_SUITE='plans/rag-artifacts-v2/data-reviewed'
python -m unittest discover -s ml/rag/tests -v
python -m ml.rag.freeze_chunk
python -m ml.rag.run_chunk e5 S1 C --round 1
python -m ml.rag.track plans/rag-artifacts-v3/results/S1/C/e5-1.json
```

freeze는 승인 초안·보호 파일 목록·데이터·코드·설정과 고정 경계군을 본 실행 전에 기록한다.
기존 manifest 또는 결과가 있으면 덮어쓰지 않는다. 승인된 실행 순서는 manifest에 남기며 본 측정은 64개다.
R0는 보존 v2의 질문별 순위·품질과 일치해야 한다. D1도 필터 전 상위 5개가 v2 R0와 같아야 한다.
고정 경계군은 청킹 후 다시 선정하지 않는다. 정책별 새 경계 여부는 별도 진단이다.

전체 근거 확보율과 Recall@5 외에 같은 문서의 복수 구간·다중 문서 대안, 중복 문자량과 비용을 기록한다.
정답 대안의 조합을 고려한 5청크 도달 가능성은 사후 진단이며 실제 선택기에 사용하지 않는다.
문서당 제한으로 정답을 완성할 수 없는 질문도 원래 분모에 유지한다.
예비 검증 결과는 `plans/rag-artifacts-v3-preflight/`에 보존하며 본 결과에 합치지 않는다.
생성·서비스 연결·최종 질문 평가는 이번 비교에 포함하지 않는다.

완료 결과는 [chunk-v3-results.md](chunk-v3-results.md)에 있다. 측정 후 torch 없는 저장소 CI에 맞춰
NumPy 인덱스 저장을 `index_store.py`로 분리했다. 테스트는 모델 라이브러리를 import하지 않고 같은
인덱스 직렬화·무결성 동작을 검증한다. 모델 환경의 `models.save_index` 진입점도 유지한다.
측정본 해시와 최종 코드 해시는 보고서에서 구분하며, 기존 frozen manifest에 새 코드를 섞어 실행하지 않는다.

## 승인된 결합 비교 chunk-v4

R0/S1/O1 대조군은 그대로 두고 SO를 추가한다. 새 행렬과 CLI에는 D1이나 문서별 제한이 없다.
SO는 같은 문장 단위의 가장 짧은 접미 구간으로 겹침 45자를 목표로 한다. 상한 180자와 새 단위 추가를
우선하여 공간이 부족하면 앞 문장 단위부터 겹침을 줄인다. 문장을 잘라 목표를 맞추지 않는다.
실제 겹침·축소 이유·긴 문장 예외를 별도 통계로 기록한다.

```powershell
$env:RAG_APPROVED_SUITE='plans/rag-artifacts-v2/data-reviewed'
python -m unittest discover -s ml/rag/tests -v
python -m ml.rag.freeze_combined
python -m ml.rag.run_combined kure SO C --round 1
python -m ml.rag.track plans/rag-artifacts-v4/results/SO/C/kure-1.json
```

`freeze_combined`는 기존 v1/v2/v3 산출물과 최종 파일의 보호 해시, 네 정책·고정 경계군·겹침 통계와
정/역순 64개 계획을 고정한다. R0/S1/O1은 이전 v3의 청크·순위·품질이 재현돼야 한다.
정답 기반 진단은 시간 측정 후 실행한다. B/C·두 회차는 정책별 인덱스를 재사용한다.
새 결과는 `plans/rag-artifacts-v4/`에 둔다. 기존 manifest·결과는 덮어쓰지 않는다.
결합 후보는 같은 모델의 두 단독 조건보다 C 완성 질문이 최소 하나 늘고 Recall도 유지하며,
B의 최고 대조군 성능을 유지하는지 평가한다. 원시 지표와 질문별 회귀·비용을 함께 판단한다.
최종 질문 평가·생성·서비스 연결·소스 전체 외부 업로드는 하지 않는다.

완료 결과는 [chunk-v4-results.md](chunk-v4-results.md)에 있다. 결합과 두 단독의 완성 질문 수·Recall,
기존 질문 회귀·실제 겹침·중복 문자·비용과 사전 후보 기준을 함께 비교한다.


## 승인된 최종 두 후보 확인 final-v1

사용자가 KURE+O1과 키워드+SO의 최종 비교를 요청했다. 기존 확장30문서와 최종10개 원본을 유지한다.
`seal`은 최종 내용 대신 파일 해시만 확인하고 전역24문서 근거 사전·정책·코드·기존 산출물 해시를 먼저 고정한다.
근거 사전은 기존 개발 B 변환과 정확히 일치해야 한다. `prepare`에서 처음 최종 내용을 읽고 같은 해석기로 변환한다.
질문별 정답을 추가하지 않으며 원본 문장·제외 질문·근거 그룹을 보존한다.

```powershell
python -m ml.rag.final_eval seal --approval plans/S15P31E101-445-final-protocol.md
python -m ml.rag.final_eval prepare --approval plans/S15P31E101-445-final-protocol.md
python -m ml.rag.final_eval run --step 0
python -m ml.rag.final_eval run --step 1
python -m ml.rag.final_eval run --step 2
python -m ml.rag.final_eval run --step 3
python -m ml.rag.track plans/rag-artifacts-final-v1/results/O1/F/kure-1.json
```

순서는 KURE+O1→키워드+SO→키워드+SO→KURE+O1이다. 총4개 run이지만 품질 표본은 동일10개다.
결과는 새 경로 `plans/rag-artifacts-final-v1/`와 기존 MLflow 실험2에서 `final-v1`, `split=final`, 조건F로 구분한다.
전체 근거 확보율·Recall@5와 CPU 시간·메모리를 비교하며 운영 합격선을 새로 정하지 않는다.
범위 밖 질문을 거절 성능으로 해석하지 않는다. 결과 확인 뒤 같은10개로 후보나 정답을 조정하지 않는다.
S4 이후·생성·서비스·모델 등록·배포는 포함하지 않는다.

완료 결과와 정답표 한계는 [final-results.md](final-results.md)에 있다.

사용자 확정 검색 후보는 **키워드+SO**다. 확정 설정과 S0~S3 승인 범위는 [final-selection.md](final-selection.md)에 있다.
