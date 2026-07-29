FROM node:22-alpine3.22 AS frontend-build

WORKDIR /workspace/frontend

COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm \
    npm ci

COPY frontend/ ./
RUN npm run build

FROM maven:3.9.11-eclipse-temurin-21 AS backend-build

WORKDIR /workspace

COPY pom.xml ./
COPY docker/app/settings.xml /opt/maven/settings.xml

COPY src/ ./src/
RUN rm -rf ./src/main/resources/static \
    && mkdir -p ./src/main/resources/static
COPY --from=frontend-build /workspace/frontend/dist/ ./src/main/resources/static/

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -s /opt/maven/settings.xml -DskipTests \
    -Dmaven.wagon.http.retryHandler.count=3 \
    package

FROM eclipse-temurin:21-jre-jammy

ENV TZ=Asia/Shanghai

WORKDIR /opt/pip-studio

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 pipstudio \
    && useradd --uid 10001 --gid pipstudio --create-home pipstudio \
    && mkdir -p /opt/pip-studio/logs \
    && chown -R pipstudio:pipstudio /opt/pip-studio

COPY --from=backend-build --chown=pipstudio:pipstudio /workspace/target/pip-studio-1.0.0.jar ./app.jar

USER pipstudio

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/opt/pip-studio/app.jar"]
