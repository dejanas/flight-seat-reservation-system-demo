# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

COPY .mvn .mvn
COPY mvnw pom.xml ./
# A Windows checkout may leave CRLF in the wrapper script.
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw

COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -DskipTests package \
    && cp target/*.jar application.jar

FROM eclipse-temurin:21-jre
WORKDIR /app

RUN groupadd --system --gid 10001 demo \
    && useradd --system --uid 10001 --gid demo --home-dir /app demo

COPY --from=build /app/application.jar application.jar

USER demo
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "application.jar"]
