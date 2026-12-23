# ---- build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml maven-ayna.xml ./
# Aynı ağdan çok derleme yapılınca Maven Central 429 (çok fazla istek) döner: ilk deneme olmazsa aynadan indirilir
RUN mvn -B -q dependency:go-offline || mvn -B -q -s maven-ayna.xml dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests || mvn -B -q -s maven-ayna.xml package -DskipTests

# ---- run ----
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 erp && mkdir -p /data/files && chown erp /data/files
COPY --from=build /app/target/erp-backend.jar app.jar
USER erp
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
