FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/target/lifeflow-backend-0.1.0-SNAPSHOT.jar /app/lifeflow.jar
ENV SPRING_PROFILES_ACTIVE=prod
CMD ["sh", "-c", "java -Dserver.port=${PORT:-10000} -jar /app/lifeflow.jar"]
