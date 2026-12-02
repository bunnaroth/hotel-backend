FROM maven:3.9-eclipse-temurin-23-alpine AS build

WORKDIR /workspace

COPY pom.xml .
COPY src ./src

RUN mvn -B -DskipTests package

FROM eclipse-temurin:23-jre-alpine

WORKDIR /app

RUN addgroup -S spring && adduser -S spring -G spring
COPY --from=build /workspace/target/hotel-management-backend-0.0.1-SNAPSHOT.jar /app/app.jar

USER spring

EXPOSE 8080

ENTRYPOINT ["java", "-XX:InitialRAMPercentage=5.0", "-XX:MaxRAMPercentage=30.0", "-XX:MaxMetaspaceSize=128m", "-XX:ReservedCodeCacheSize=48m", "-Xss512k", "-XX:+UseSerialGC", "-jar", "/app/app.jar"]
