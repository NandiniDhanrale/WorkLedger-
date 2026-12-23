# syntax=docker/dockerfile:1

# ---- Build stage: compile and package the application with Maven ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Copy the POM first so dependency resolution is cached across rebuilds.
COPY pom.xml .
RUN mvn -q -B dependency:go-offline

COPY src ./src
COPY .mvn ./.mvn
COPY mvnw .
RUN mvn -q -B package -DskipTests

# ---- Runtime stage: minimal JRE image ----
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN groupadd -r workledger && useradd -r -g workledger workledger
USER workledger

COPY --from=build /build/target/workledger-*.jar /app/workledger.jar

EXPOSE 8080

# Configuration is supplied exclusively through environment variables.
# See .env.example for the full list.
ENTRYPOINT ["java", "-jar", "/app/workledger.jar"]
