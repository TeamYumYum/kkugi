# 주간 재조정 배치 중 응답 시간 측정(X1)

이 스크립트는 주간 목표 재조정 배치가 도는 동안 회원 요청의 응답 시간을 잰다. 비교 대상은 계산 서버를 잠금 안에서 기다리는 처음 구현(①)과, 쓰기 때만 잠그는 지금 구조(③)다. 결과와 해석은 [구현 기준 6장](../../../docs/design/weekly-target-adjustment.md)에 있다(S15P31E101-498·593).

운영 서버와 운영 DB는 쓰지 않는다. MySQL과 Redis를 로컬 Docker 컨테이너로 띄우고, 계산 서버는 가짜(`fake_ai.py`)를 쓴다.

## 준비

- Docker, Java 25, Python 3.12와 `locust`(`pip install locust`)가 필요하다.
- 비교할 두 backend jar를 이 디렉터리에 `backend-c1.jar`(①), `backend-c3.jar`(③)로 둔다. 두 구현은 태그로 남아 있다.

```
git worktree add ../x1-c1 j4-step1-single-tx && (cd ../x1-c1/backend && ./gradlew bootJar) && cp ../x1-c1/backend/build/libs/*-SNAPSHOT.jar scripts/load/weekly-adjust/backend-c1.jar
git worktree add ../x1-c3 j4-step3-compare   && (cd ../x1-c3/backend && ./gradlew bootJar) && cp ../x1-c3/backend/build/libs/*-SNAPSHOT.jar scripts/load/weekly-adjust/backend-c3.jar
```

## 실행

```
cd scripts/load/weekly-adjust
JAVA="C:/Program Files/Microsoft/jdk-25.0.4.101-hotspot/bin/java.exe" bash run.sh
python analyze.py c1 c3
```

- `run.sh`는 회원 8명과 계획을 시드한 뒤, jar마다 이번 주 조정 기록을 지우고 서버를 띄운다. 이 태그의 서버는 시작할 때 배치를 돈다.
- 서버 시작 로그("Started")가 보이면 Locust가 16명으로 45초 동안 계획 행을 잠그는 요청(`recalc-choice` false)을 보낸다. health는 시작 배치가 끝나야 UP이 되므로 health를 기다리지 않는다.
- 가짜 계산 서버는 회원마다 3초를 기다린 뒤 조정 결과를 돌려준다. Spring의 요청 본문이 chunked로 오므로 두 방식을 모두 읽는다.
- `analyze.py`는 로그의 서버 시작 시각부터 "배치를 마쳤다" 시각까지를 배치 구간으로 잘라, 배치 중과 평소의 p50·p95·p99·최대를 낸다.

## 만드는 파일

`app-*.log`, `requests-*.csv`, `locust-*.txt`가 이 디렉터리에 생긴다. 커밋하지 않는다(`.gitignore`).
