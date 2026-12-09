# syntax=docker/dockerfile:1

# ---- Build stage ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Cache deps first
COPY pom.xml .
RUN mvn -q -B -DskipTests dependency:go-offline

# Copy sources and build
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- Runtime stage ----
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080
ENV JAVA_OPTS=""

# H2 demo profile by default (render). docker-compose sets SPRING_PROFILES_ACTIVE=docker for mariadb.
# (a --spring.profiles.active=... cli arg would override the env var, so the profile is only set here)
ENV SPRING_PROFILES_ACTIVE=demo
CMD ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
