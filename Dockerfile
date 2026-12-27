# Stage 1: Build React 19 + Vite frontend
FROM node:22-alpine AS frontend-build
WORKDIR /frontend
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ .
# Empty = same-origin /api/v1 and /ws
ENV VITE_API_BASE_URL=/api/v1
ENV VITE_WS_URL=/ws
RUN npm run build

# Stage 2: Build Spring Boot backend with bundled frontend static files
FROM eclipse-temurin:21-jdk-alpine AS backend-build
RUN apk add --no-cache maven
WORKDIR /app
COPY backend/pom.xml .
COPY backend/src ./src
COPY --from=frontend-build /frontend/dist ./src/main/resources/static
RUN mvn -B package -DskipTests

# Stage 3: Minimal production runtime image
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S nexchat && adduser -S nexchat -G nexchat
COPY --from=backend-build /app/target/*.jar app.jar
RUN mkdir -p /data/uploads && chown -R nexchat:nexchat /app /data/uploads
USER nexchat
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --retries=3 CMD wget -qO- http://127.0.0.1:${PORT:-8080}/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
