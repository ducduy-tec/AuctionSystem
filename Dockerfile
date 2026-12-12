FROM maven:3-eclipse-temurin-25-noble AS build
WORKDIR /build

COPY . .
RUN mkdir -p releases && mvn --batch-mode --no-transfer-progress package

FROM eclipse-temurin:25-jre-noble
WORKDIR /app
COPY --from=build /build/releases/server.jar ./server.jar
RUN mkdir -p /var/data && \
    printf '%s\n' 'server.host=0.0.0.0' 'database.url=jdbc:sqlite:/var/data/auction.db' > config.properties

ENV PORT=10000
EXPOSE 10000
CMD ["sh", "-c", "exec java -jar /app/server.jar \"$PORT\""]
