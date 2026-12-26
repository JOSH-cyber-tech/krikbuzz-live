FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:25-jre-alpine
RUN adduser -D app
WORKDIR /app
COPY --from=build /src/target/krikbuzz.jar /tmp/krikbuzz.jar
RUN java -Djarmode=tools -jar /tmp/krikbuzz.jar extract --destination /app && rm /tmp/krikbuzz.jar
# Training run: starts the application without a database or Redis and records what the JVM loaded, so that a
# small server does not repeat that work at every start. The GC and compiler flags must match the ones below.
RUN java -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh \
    -Dspring.flyway.enabled=false -jar krikbuzz.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:AOTCache=app.aot", "-XX:MaxRAMPercentage=60", "-jar", "krikbuzz.jar"]
