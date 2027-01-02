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
# 쓰는 클래스를 미리 읽어 둔 파일을 만든다. 잠든 서버가 깨어날 때 걸리는 시간이 줄어든다. 여기서는 DB에 연결하지 않고
# 시작 준비까지만 한다. 여기 적은 JWT_SECRET은 시작 검사를 지나가기 위한 가짜 값이고, 서버를 실행할 때는 쓰지 않는다.
RUN JWT_SECRET=only-for-class-archive-not-a-real-secret java -XX:+UseSerialGC -XX:ArchiveClassesAtExit=app.jsa \
    -Dspring.context.exit=onRefresh -Dspring.flyway.enabled=false -Dspring.jpa.hibernate.ddl-auto=none \
    -Dspring.datasource.url=jdbc:mysql://localhost/none \
    -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
    -Dspring.jpa.properties.hibernate.dialect=org.hibernate.dialect.MySQLDialect \
    -jar app.jar > /tmp/archive.log 2>&1 || (cat /tmp/archive.log && false); rm /tmp/archive.log && test -s app.jsa
USER 1000
EXPOSE 8080
# 메모리가 0.5GB인 서버에 맞춘다.
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:MaxRAMPercentage=50", "-Xss512k", "-XX:SharedArchiveFile=app.jsa", "-jar", "app.jar"]
