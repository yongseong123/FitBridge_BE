FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle gradle.properties ./
COPY gradle gradle
COPY parser parser
COPY api api
RUN ./gradlew --no-daemon :api:bootJar \
    && java -Djarmode=tools -jar api/build/libs/*.jar extract --destination extracted \
    && mv extracted/*.jar extracted/app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
# 자주 바뀌지 않는 라이브러리를 먼저 복사해, 코드만 바꿨을 때 이미지 층을 다시 쓴다.
COPY --from=build /app/extracted/lib lib
COPY --from=build /app/extracted/app.jar app.jar
USER 1000
EXPOSE 8080
# 메모리가 0.5GB인 서버에 맞춘다.
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:MaxRAMPercentage=50", "-Xss512k", "-jar", "app.jar"]
