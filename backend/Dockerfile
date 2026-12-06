# Service Hub API: two-stage build.
#   1. "build": full JDK + Maven wrapper compile the app into one jar.
#   2. runtime: only a Java 21 runtime and that jar (smaller image, no compiler,
#      no source code, runs as a normal user instead of root).
# Tests are NOT run here; GitHub Actions runs them before any deploy.

FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
# Dependencies first, so Docker reuses this layer when only the code changes.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src/ src/
RUN ./mvnw -B -q -DskipTests package && cp target/servicehub-backend-*.jar /workspace/app.jar

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER app

# Memory for Render's free instance (512 MB in total for everything in the box):
#   heap                45% of RAM  ~ 230 MB  (MaxRAMPercentage; the JVM reads the container limit)
#   class metadata      up to 140 MB          (Spring Boot needs ~100 MB)
#   compiled code       up to 48 MB           (C1 compiler only: less memory, faster start)
#   thread stacks       512 KB each, few threads (Tomcat capped in render.yaml)
# SerialGC has the smallest overhead for one small CPU. If memory runs out, the
# process exits (and Render restarts it) instead of limping on.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=45 -XX:InitialRAMPercentage=20 -XX:+UseSerialGC -Xss512k -XX:MaxMetaspaceSize=140m -XX:ReservedCodeCacheSize=48m -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/urandom"

# Render sets PORT; application.yml reads it (default 8080).
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
