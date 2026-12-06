FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /workspace

COPY pom.xml pom.xml
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY file-storing-service/pom.xml file-storing-service/pom.xml
COPY file-analysis-service/pom.xml file-analysis-service/pom.xml

COPY api-gateway/src api-gateway/src

RUN mvn -B -ntp -pl api-gateway -am package -DskipTests

FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /workspace/api-gateway/target/api-gateway-1.0-SNAPSHOT.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
