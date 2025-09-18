# Multi-stage build for SWF Workflow Service
FROM maven:3.9.5-eclipse-temurin-17 AS build

WORKDIR /app

# Copy pom.xml and download dependencies
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Copy source code and build application
COPY src ./src
RUN mvn clean package -DskipTests -B

# Runtime stage
FROM eclipse-temurin:17-jre-alpine

# Add application user
RUN addgroup -g 1001 swfuser && adduser -D -s /bin/sh -u 1001 -G swfuser swfuser

WORKDIR /app

# Copy JAR from build stage
COPY --from=build /app/target/swf-workflow-service-*.jar app.jar

# Change ownership to application user
RUN chown -R swfuser:swfuser /app

# Switch to application user
USER swfuser

# Health check
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
  CMD curl -f http://localhost:8080/actuator/health || exit 1

# Expose port
EXPOSE 8080

# JVM tuning for container environment
ENV JAVA_OPTS="-Xmx512m -Xms256m -XX:+UseG1GC -XX:+UseContainerSupport"

# Run application
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
