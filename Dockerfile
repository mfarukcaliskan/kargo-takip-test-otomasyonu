# ---- Derleme asaması: Maven + JDK 21 ----
FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
# Testler CI'da ayri asamalarda kosuldu; imaj derlemesinde test kaynaklari/bagimliliklari gerekmez.
RUN mvn -B -q -Dmaven.test.skip=true package

# ---- Calisma asamasi: yalnizca JRE 21 ----
FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --no-create-home --uid 10001 tkkargo
WORKDIR /app
COPY --from=build /build/target/tk-kargo.jar /app/tk-kargo.jar
USER tkkargo

# Konteyner disindan erisim icin tum arayuzlere bagla (kod varsayilani 127.0.0.1).
ENV HOST=0.0.0.0 \
    PORT=8080
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 \
    CMD curl -fsS "http://127.0.0.1:${PORT}/api/saglik" || exit 1

# Ana sinif tk.kargo.WebMain (jar manifest); port PORT ortam degiskeninden okunur (varsayilan 8080).
ENTRYPOINT ["java", "-jar", "/app/tk-kargo.jar"]
