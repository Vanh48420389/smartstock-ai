FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY src ./src

RUN sed -i 's/\r$//' gradlew && chmod +x gradlew && ./gradlew bootJar -x test --no-daemon

FROM eclipse-temurin:21-jre-alpine AS runtime
RUN addgroup -S smartstock && adduser -S smartstock -G smartstock

WORKDIR /app
RUN mkdir -p /app/uploads && chown -R smartstock:smartstock /app

COPY --from=builder --chown=smartstock:smartstock /app/build/libs/*.jar /app/app.jar

EXPOSE 8080
ENV JAVA_OPTS="-Xmx384m -XX:+UseSerialGC"

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health | grep -q UP || exit 1

USER smartstock
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
