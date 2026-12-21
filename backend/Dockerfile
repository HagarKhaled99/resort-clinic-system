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

# ---- 2) small runtime image ----
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
# Render tells the app which port to use in $PORT
ENV PORT=8080
# The resort's clock (the app also sets it itself; APP_TIME_ZONE overrides it)
ENV TZ=Africa/Cairo
EXPOSE 8080
# Secrets (DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET, CORS_ORIGINS) come from Render's environment variables
# DB_URL may be given directly (e.g. Neon) or built from DB_HOST/DB_PORT/DB_NAME (Render PostgreSQL)
ENTRYPOINT ["sh", "-c", "if [ -z \"$DB_URL\" ] && [ -n \"$DB_HOST\" ]; then export DB_URL=\"jdbc:postgresql://${DB_HOST}:${DB_PORT:-5432}/${DB_NAME}\"; fi; exec java -jar app.jar --server.port=${PORT}"]
