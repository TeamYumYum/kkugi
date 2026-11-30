# 수동 백엔드 증설

앱 서버의 블루그린 슬롯 중 하나가 요청을 처리하는 동안 나머지 슬롯을 같은 이미지로 시작한다. 새 슬롯의 준비 상태를 확인한 뒤 Nginx가 보내는 요청의 목표 비중을 10%, 25%, 50% 순으로 올린다. 완료되면 두 슬롯이 계속 요청을 처리한다. DB와 Redis는 두 슬롯이 공유한다.

## 사전 조건

- 이 기능을 포함한 버전이 배포되어 있고 백엔드 슬롯 한 개와 Nginx가 응답해야 한다. 앱 서버에 두 번째 JVM을 띄울 여유가 있는지 확인한다.
- 앱 서버에 SSH로 접속할 권한과 Docker Compose 실행 권한이 필요하다. 저장소 루트에서 서버의 `infra/.env`를 사용한다. Linux의 `flock`이 필요하다.
- 배포와 증설에 같은 체크아웃을 사용한다. 활성 증설 중에는 배포 스크립트가 중단된다. 아래 복구 절차로 단일 슬롯으로 돌아간 뒤 배포한다. 배포 버전 자체를 되돌리는 [롤백 절차](./rollback.md)도 단일 슬롯으로 돌아간 뒤 진행한다.

## 실행과 확인

```sh
sh infra/scale-out.sh start
docker compose --env-file infra/.env ps
docker compose --env-file infra/.env exec -T nginx sh -c 'nginx -t -q && cat /etc/nginx/routing/active.conf && wget -qO- http://127.0.0.1:8082/routing-revision'
```

1. 스크립트는 기존 슬롯 A로만 요청을 보내는 설정이 적용됐는지 확인한 뒤, 실행 중인 A의 이미지 ID로 새 슬롯 B를 시작한다.
2. Nginx 컨테이너에서 B의 `GET :8081/actuator/health`가 `200 UP`인지 확인한다. 이어서 B의 `GET :8080/api/v1/members/me`에 인증 없이 접근해 `401`을 확인한다.
3. 각 합류 단계에서 A와 B를 다시 확인하고 `nginx -t`를 통과하면 리로드한다. 내부 주소에서 새 스테이지의 설정 식별자와 `/api/v1/members/me`의 `401`을 확인한다. 처음 두 단계에서 각각 기본 6초를 대기한다. `KKUGI_SCALE_OUT_STEP_SECONDS`는 1~60초, `KKUGI_SCALE_OUT_READY_SECONDS`는 기본 200초이며 1~600초로 설정할 수 있다.
4. 명령은 두 슬롯의 응답을 다시 확인하고, 내부 주소로 보낸 요청이 B를 통해 `401`을 반환하는지 확인한다. 완료 뒤 `active.conf`의 마지막 식별자와 내부 주소의 응답을 대조한다. 단계별 시각을 기준으로 관측 화면에서 API 오류율, 식사 저장과 조회의 p99, Hikari 대기, A와 B 각각의 요청 수를 확인한다. 가중치는 목표 비율이다. 수 초 단위의 실제 분배는 요청 수와 연결 상태에 따라 달라진다.

헬스와 인증 필터 확인은 정해진 API가 응답한다는 뜻이다. 증설이 끝나도 B의 첫 식사 저장에는 초기화 지연이 남을 수 있다. 이 명령은 인증을 거친 조회나 식사 쓰기를 예열에 사용하지 않는다. 활성 라우팅 파일은 `infra/nginx/routing/active.conf`에 있어 정기 리로드와 Nginx 재기동 뒤에도 같은 모드를 사용한다.

### 슬롯별 관측

기존 Alloy의 단일 `backend` 별칭으로는 두 슬롯을 각각 확인할 수 없다. 운영에서 증설할 때는 별도 터미널에서 아래처럼 각 슬롯을 직접 수집한다. Nginx 컨테이너의 내부 네트워크를 사용하므로 관리 포트를 외부에 열 필요가 없다. B가 뜨기 전에는 해당 슬롯의 수집이 실패하고 다음 표본에서 재시도한다.

```sh
while :; do
  for slot in backend-blue backend-green; do
    printf '\n%s %s\n' "$(date -u +%FT%TZ)" "$slot"
    docker compose --env-file infra/.env exec -T nginx wget -qO- -T 2 "http://$slot:8081/actuator/prometheus" |
      grep -E '^(http_server_requests_seconds_(bucket|count)|hikaricp_connections_(pending|timeout_total))([{ ]|$)'
  done
  sleep 1
done
```

각 단계의 시작과 끝 표본 간 요청 수 증가량을 비교한다. 지연 분포는 같은 URI·메서드의 누적 히스토그램 차이로 확인하고, 풀 대기는 단계 안에서 수집한 최댓값을 본다. 단계 종료 뒤에도 오류나 대기가 계속되면 아래 복구 명령으로 한 슬롯으로 돌아간다.

## 중단과 복구

진행 중인 명령을 중단하려면 `Ctrl+C`를 누른다. 자동 복구 메시지를 확인한다. 완료된 증설을 끝내거나 중단된 전환을 복구할 때는 다음 명령을 실행한다.

```sh
sh infra/scale-out.sh rollback
```

복구 명령은 먼저 A의 직접 헬스와 API를 확인한다. A 전용 설정을 리로드하고 활성 설정과 내부 API를 다시 확인한 뒤에만 B를 종료한다. Docker가 35초 동안 정상 종료를 기다린다. 마지막으로 기본 `backend` 별칭을 복구한다. 정상 종료 제한을 넘긴 스트림이나 요청은 끊길 수 있다. 처리 여부가 불명확한 식사 저장은 같은 `clientUuid`, `clientRevision`과 본문을 사용해 클라이언트에서 재전송한다.

자동 복구에 실패하면 먼저 `docker compose --env-file infra/.env ps -a`와 위의 설정 확인 명령으로 남은 슬롯과 디스크·활성 설정을 확인한다. 스크립트는 A에만 요청이 도달한다는 확인을 받기 전에는 B를 종료하지 않는다. 원래 슬롯 A에 장애가 있다면 먼저 A의 응답을 복구한다. A가 정상인데도 `nginx -t`가 실패하면 출력이 가리킨 설정을 복구한 뒤 `rollback`을 다시 실행한다. 현재 응답하는 슬롯을 확인하기 전에는 백엔드를 직접 종료하지 않는다.
