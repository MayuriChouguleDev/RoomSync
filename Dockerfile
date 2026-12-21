# Reproducible source build: React -> Spring Boot -> Java/Python runtime
FROM node:22-alpine AS frontend-build
WORKDIR /project/frontend
COPY frontend/package*.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

FROM maven:3.9.9-eclipse-temurin-21 AS java-build
WORKDIR /project
COPY pom.xml ./
COPY src/main/java ./src/main/java
COPY src/main/resources/application.properties src/main/resources/schema.sql ./src/main/resources/
COPY src/test ./src/test
COPY --from=frontend-build /project/src/main/resources/static ./src/main/resources/static
RUN mvn -B clean package

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends python3 python3-venv ca-certificates curl && rm -rf /var/lib/apt/lists/*
WORKDIR /app
ARG ENABLE_SKLEARN=false
COPY ml-service/requirements.txt /tmp/requirements.txt
RUN if [ "$ENABLE_SKLEARN" = "true" ]; then python3 -m venv /opt/ml && /opt/ml/bin/pip install --no-cache-dir -r /tmp/requirements.txt; fi
COPY --from=java-build /project/target/roomsync-2.0.0.jar ./roomsync.jar
COPY ml-service ./ml-service
COPY deploy/entrypoint.sh ./entrypoint.sh
RUN chmod +x entrypoint.sh && groupadd -r roomsync && useradd -r -g roomsync -d /app roomsync && chown -R roomsync:roomsync /app
USER roomsync
ENV PORT=10000 BIND_ADDRESS=0.0.0.0 ML_BIND=127.0.0.1 ML_PORT=8091 ML_URL=http://127.0.0.1:8091 JAVA_TOOL_OPTIONS="-Xmx180m -XX:MaxMetaspaceSize=130m -XX:+UseSerialGC -Djava.awt.headless=true"
EXPOSE 10000
HEALTHCHECK --interval=30s --timeout=4s --start-period=60s CMD curl --fail --silent http://127.0.0.1:${PORT}/api/health || exit 1
ENTRYPOINT ["./entrypoint.sh"]
