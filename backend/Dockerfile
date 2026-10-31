# syntax=docker/dockerfile:1
# 꾸기 backend 최소 이미지(빌드: JDK 25, 실행: JRE 25).
# infra/docker-compose.yml이 `build: ../backend`로 사용한다. 테스트는 이미지 빌드에서 돌리지 않는다(영역 검증은 ./gradlew build).
# OTel Java Agent는 이미지에 넣지 않는다. 관측 overlay(infra/docker-compose.observability.yml)가 마운트해서 켠다.
# 기동 시간을 줄이려고 JDK 25 AOT 캐시를 이미지 빌드 때 만든다(S15P31E101-338). 캐시가 안 맞으면 JVM이 경고만 내고 평소처럼 켜진다.

FROM eclipse-temurin:25-jdk-noble AS build
WORKDIR /workspace

# 의존성 계층을 소스와 분리해 소스만 바뀌면 재다운로드하지 않는다
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null

COPY src src
RUN ./gradlew --no-daemon bootJar \
    && find build/libs -name '*.jar' ! -name '*-plain.jar' -exec cp {} /workspace/app.jar \;

FROM eclipse-temurin:25-jre-noble
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
# 한 레이어에서 (1) fat jar를 /app/app.jar + /app/lib/로 펼치고 (2) 연습 실행으로 캐시를 만들고 (3) 소유자를 맞춘다.
# (1) AOT 캐시는 classpath가 jar 파일 목록이어야 하므로 펼친 형태가 필요하다. fat jar는 레이어에 남기지 않도록 bind mount로 읽는다.
# (2) 연습 실행은 Spring 컨텍스트가 준비되는 순간 종료하고 그때까지 읽은 클래스를 캐시로 남긴다. 실행과 같은 JRE·같은 절대 경로여야 캐시가 거부되지 않는다.
#     DB·Redis가 없으므로 Flyway와 Hibernate 메타데이터 접근을 끄고, 필수 값인 JWT 키는 그 자리에서 만든 난수를 준다(이미지 history에 남지 않는다).
#     사진 저장소는 S3 자격 증명이 없으므로 LOCAL로 띄운다(S15P31E101-426). 실행 때는 compose가 정한 저장소를 쓰고, 저장소 종류는 캐시 거부 조건이 아니다. 연습 실행이 만든 빈 사진 디렉터리는 지운다.
#     `--add-modules java.instrument`는 연습 실행과 ENTRYPOINT에 똑같이 둔다. `-javaagent`(앱 서버의 OTel 에이전트)가 이 모듈을 자동으로 더하는데,
#     연습 때와 모듈 목록이 다르면 JVM이 캐시를 통째로 거부한다("Mismatched values for property jdk.module.addmods"). 양쪽에 두면 에이전트 유무와 무관하게 맞는다.
#     "cannot be archived because it was not defined from ... as claimed" 경고는 실행 중에 만들어지는 클래스에 대한 것이라 무시해도 된다.
#     컨텍스트 준비 중(refresh)에 DB·Redis·FastAPI에 접속하는 빈이 들어오면 연습 실행이 실패해 이미지 빌드가 실패한다(컨테이너 교체 전이라 운영 끊김은 없다).
# (3) 파일은 root 소유·읽기 가능(644/755)으로 두고 실행 사용자 app에게 쓰기 권한을 주지 않는다. 연습 실행이 남긴 /tmp 잔여물은 지운다.
RUN --mount=type=bind,from=build,source=/workspace/app.jar,target=/tmp/fat.jar \
    java -Djarmode=tools -jar /tmp/fat.jar extract --destination /app --application-filename app.jar \
    && java --add-modules java.instrument -XX:AOTCacheOutput=/app/app.aot -Xmx1g -Dspring.context.exit=onRefresh -jar /app/app.jar \
      --spring.flyway.enabled=false \
      --spring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
      --spring.jpa.database-platform=org.hibernate.dialect.MySQLDialect \
      --kkugi.auth.jwt-secret="$(head -c 48 /dev/urandom | base64 -w0)" \
      --kkugi.storage.photo.type=LOCAL \
    && test -s /app/app.aot \
    && rm -rf /tmp/tomcat* /tmp/hsperfdata_* /tmp/kkugi-photos
USER app
EXPOSE 8080
# ExitOnOutOfMemoryError: 메모리가 바닥나면 반쯤 죽은 채 버티지 않고 바로 끝낸다. compose의 restart 정책이 다시 켠다.
ENTRYPOINT ["java", "--add-modules", "java.instrument", "-XX:AOTCache=/app/app.aot", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
