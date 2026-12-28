# syntax=docker/dockerfile:1

# ---- Step 1: build the JAR with the JDK. Nothing here reaches the final image, except what step 2 copies. ----
FROM eclipse-temurin:21-jdk-alpine-3.24 AS build
WORKDIR /build

# Only the files that choose the dependencies: this slow layer is reused until one of them changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN ./mvnw -B -ntp dependency:go-offline

COPY src src
# The tests need Docker, so the CI runs them before this build ("mvnw verify").
RUN ./mvnw -B -ntp -Dmaven.test.skip=true package \
    && cp target/campusbook-*.jar app.jar \
    && java -Djarmode=tools -jar app.jar extract --layers --destination layers

# ---- Step 2: the image that runs, with a JRE only. ----
# The Temurin image also contains gnupg, openssl, sqlite... The application does not use them, but their
# vulnerabilities would be ours. So we take only its Java folder, and put it in an empty Alpine.
FROM alpine:3.24
ENV JAVA_HOME=/opt/java/openjdk LANG=C.UTF-8
ENV PATH="$JAVA_HOME/bin:$PATH"
WORKDIR /app

# "upgrade": the security fixes published after the base image.
# A fixed user number, so the platform can check that it is not root without reading /etc/passwd.
RUN apk upgrade --no-cache \
    && addgroup -S -g 10001 campusbook \
    && adduser -S -D -H -u 10001 -G campusbook campusbook

COPY --from=eclipse-temurin:21-jre-alpine-3.24 /opt/java/openjdk /opt/java/openjdk

# From the least to the most often changed: a new version of our code only replaces the last small layer.
# The files belong to root, so the application cannot modify itself.
COPY --from=build /build/layers/dependencies/ ./
COPY --from=build /build/layers/spring-boot-loader/ ./
COPY --from=build /build/layers/snapshot-dependencies/ ./
COPY --from=build /build/layers/application/ ./

# Half of the container memory for the heap: the classes, the threads and the JIT need the rest.
# When the heap is full, the process stops and the platform restarts it, instead of staying half broken.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+ExitOnOutOfMemoryError"

USER 10001:10001
EXPOSE 8080

# No shell around it: Java is process 1 and receives SIGTERM, then Spring Boot finishes the current requests.
ENTRYPOINT ["java", "-jar", "app.jar"]
