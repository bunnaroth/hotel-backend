FROM maven:3.9-eclipse-temurin-23 AS build

WORKDIR /workspace

COPY pom.xml .
COPY src ./src

RUN mvn -B -DskipTests package

FROM eclipse-temurin:23-jre

WORKDIR /app

ENV SPRING_LAZY_INITIALIZATION=true \
    SPRING_DATA_JPA_REPOSITORIES_BOOTSTRAP_MODE=lazy \
    SPRINGDOC_API_DOCS_ENABLED=false \
    SPRINGDOC_SWAGGER_UI_ENABLED=false \
    JAVA_TOOL_OPTIONS="-XX:InitialRAMPercentage=5.0 -XX:MaxRAMPercentage=60.0 -XX:+UseSerialGC -Xss512k -XX:ReservedCodeCacheSize=48m -XX:MaxMetaspaceSize=110m"

RUN groupadd --system spring && useradd --system --gid spring --create-home spring
COPY --from=build /workspace/target/hotel-management-backend-0.0.1-SNAPSHOT.jar /app/app.jar

USER spring

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
