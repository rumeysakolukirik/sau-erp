# ---- build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
# Maven deposuna erişim bazen kopuyor: indirme üç kez denenir, inenler sonraki denemede yeniden indirilmez
RUN for i in 1 2 3; do mvn -B -q dependency:go-offline && exit 0; echo "İndirme denemesi $i başarısız"; sleep 15; done; exit 1
COPY src ./src
RUN mvn -B -q package -DskipTests

# ---- run ----
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 erp && mkdir -p /data/files && chown erp /data/files
COPY --from=build /app/target/erp-backend.jar app.jar
USER erp
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
