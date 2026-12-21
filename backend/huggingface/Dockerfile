# The Dockerfile of the free Hugging Face Space that runs the backend (copy of what is in the Space).
# It builds the backend from this GitHub repository; PostgreSQL runs in the same container (see start.sh).
FROM eclipse-temurin:21-jdk
RUN apt-get update && apt-get install -y --no-install-recommends git postgresql && rm -rf /var/lib/apt/lists/*
ARG BRANCH=deploy/render-vercel
RUN git clone --depth 1 -b "$BRANCH" https://github.com/HagarKhaled99/resort-clinic-system.git /src \
 && cd /src/backend && chmod +x mvnw && ./mvnw -B -q package -DskipTests \
 && mkdir -p /app && cp target/*.jar /app/app.jar && cp huggingface/start.sh /app/start.sh && chmod 755 /app/start.sh \
 && rm -rf /src /root/.m2
ENV TZ=Africa/Cairo PORT=7860
USER 1000
EXPOSE 7860
CMD ["/app/start.sh"]
