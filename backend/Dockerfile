# Backend image for Render (owner: Ahmed). Render has no Java runtime, so it builds this Dockerfile.
# Build:  docker build -t resort-clinic-backend backend
# Run:    docker run -p 8080:8080 --env-file backend/.env resort-clinic-backend

# ---- 1) build the jar ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q package -DskipTests
# Unpacked (app.jar + lib/), the app starts faster than from one big jar
RUN cp target/*.jar app.jar && java -Djarmode=tools -jar app.jar extract --destination unpacked

# ---- 2) small runtime image ----
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/unpacked/ ./
# Render tells the app which port to use in $PORT
ENV PORT=8080
# The resort's clock (the app also sets it itself; APP_TIME_ZONE overrides it)
ENV TZ=Africa/Cairo
EXPOSE 8080
# Render's free server sleeps when nobody uses it, so the start has to be short: light compiler, small collector, and an
# archive of the loaded classes, made here by one start with an empty in-memory database (no secrets, no real data).
# Without the archive the app starts too, only slower.
ENV START_FLAGS="-XX:TieredStopAtLevel=1 -XX:+UseSerialGC"
RUN DB_URL="jdbc:h2:mem:start;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH" DB_USERNAME=sa DB_PASSWORD= \
    JWT_SECRET=only-for-building-the-image-0123456789 APP_MEDICAL_UPDATES_LIVE=false DRUG_CATALOG_LIVE=false \
    java $START_FLAGS -XX:ArchiveClassesAtExit=app.jsa -Dspring.context.exit=onRefresh -jar app.jar > /tmp/start.log 2>&1 \
    || (tail -30 /tmp/start.log; echo "No class archive: the app will start more slowly")
# Secrets (DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET, CORS_ORIGINS) come from Render's environment variables
ENTRYPOINT ["sh", "-c", "exec java $START_FLAGS -XX:SharedArchiveFile=app.jsa -jar app.jar --server.port=${PORT}"]
