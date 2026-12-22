FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
RUN mvn -B -DskipTests package \
    && java -Djarmode=tools -jar target/lifeflow-backend-0.1.0-SNAPSHOT.jar extract --destination /workspace/app \
    && mv /workspace/app/lifeflow-backend-0.1.0-SNAPSHOT.jar /workspace/app/lifeflow.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/app/ ./
# Subida mais rápida: o servidor é iniciado uma vez aqui, sem banco, só para gravar em app.jsa as
# classes que ele carrega (Class Data Sharing). Os valores abaixo valem apenas para este treino.
RUN java -XX:ArchiveClassesAtExit=app.jsa -Dspring.context.exit=onRefresh \
      -Dspring.profiles.active=prod \
      -Dspring.datasource.url=jdbc:postgresql://127.0.0.1:1/treino \
      -Dspring.datasource.username=treino -Dspring.datasource.password=treino \
      -DDB_INIT_FAIL_TIMEOUT=-1 \
      -Dspring.flyway.enabled=false \
      -Dspring.jpa.hibernate.ddl-auto=none \
      -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
      -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
      -jar lifeflow.jar > treino.log 2>&1 \
    || { grep -v '\[cds\]' treino.log | tail -n 80; exit 1; }; \
    rm treino.log && test -s app.jsa
ENV SPRING_PROFILES_ACTIVE=prod
# TieredStopAtLevel=1: compila menos durante a execução, o que encurta a subida em máquinas pequenas.
CMD ["sh", "-c", "exec java -XX:SharedArchiveFile=app.jsa -XX:TieredStopAtLevel=1 -Dserver.port=${PORT:-10000} -jar lifeflow.jar"]
