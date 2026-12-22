# OWN Spring 서버 이미지. docker compose up --build 로 만든다 (deploy/README.md).
# 1단계: 소스를 빌드한다 (테스트는 CI·로컬에서 돌리므로 여기서는 건너뛴다)
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null 2>&1 || true
COPY src src
RUN ./gradlew --no-daemon bootJar -x test \
    && cp build/libs/*-SNAPSHOT.jar /workspace/app.jar

# 2단계: 실행에 필요한 것만 담는다
FROM eclipse-temurin:21-jre
RUN groupadd --system own && useradd --system --gid own --no-create-home own
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER own
EXPOSE 8080
# 컨테이너에 준 메모리의 일부만 힙으로 쓴다. 작은 VM(4GB)에서 MySQL·Redis와 같이 돌 수 있게 한다.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=50 -XX:+ExitOnOutOfMemoryError -Duser.timezone=Asia/Seoul"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
