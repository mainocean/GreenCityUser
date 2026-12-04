# syntax=docker/dockerfile:1
# GC-21: same shape as the GreenCity image. The jar is built inside Docker, the
# runtime image has only a JRE and runs as a non-root user.

# ---- build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
# ldm-spring-boot-starter comes from GitHub Packages; the token reaches the build
# only as a BuildKit secret, never as a build arg or an image layer.
RUN --mount=type=cache,target=/root/.m2 \
    --mount=type=secret,id=gh_token,required=true \
    GITHUB_ACTOR=docker GITHUB_TOKEN="$(cat /run/secrets/gh_token)" \
    mvn -B -q -C -s .mvn/ci-settings.xml -DskipTests package

# ---- runtime ----
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /src/core/target/*.jar app.jar
USER 10001
EXPOSE 8060
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
