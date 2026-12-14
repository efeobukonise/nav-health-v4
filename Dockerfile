# Builds and runs the Nav Health Java server (used by Render, Railway, Fly.io, etc.)
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY src ./src
RUN mkdir out && javac -encoding UTF-8 -d out $(find src/main/java -name "*.java") && cp -r src/main/resources/* out/

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/out ./out
ENV PORT=8080 NAV_DATA_DIR=/app/data
EXPOSE 8080
CMD ["java", "-cp", "out", "com.nav.health.App"]
