# AI-assisted.
# Packages the restaurant client jar as a linux/amd64 image for Cloud Run. Build the jar first.

FROM --platform=linux/amd64 eclipse-temurin:21-jre
RUN useradd --system --create-home --home-dir /home/stand stand
WORKDIR /app
COPY target/mocked-client.jar /app/mocked-client.jar
USER stand
ENV PORT=8080
EXPOSE 8080
# Cloud Run sets PORT. CLIENT_LABEL, CLIENT_LOCATION, CLIENT_INSTANCE_ID, and UPSTREAM_URL name
# this copy and its waitlist service.
ENTRYPOINT ["sh", "-c", "exec java -XX:MaxRAMPercentage=75.0 -jar /app/mocked-client.jar serve --mode gcp --host 0.0.0.0 --port ${PORT}"]
