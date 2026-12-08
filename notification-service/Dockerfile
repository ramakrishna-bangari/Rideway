FROM maven:3-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mkdir -p /app/secrets && ([ -f /app/src/main/resources/ca.pem ] && cp /app/src/main/resources/ca.pem /app/secrets/ca.pem || true) && mvn clean package -DskipTests -B

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
COPY --from=build /app/secrets/ /etc/secrets/
EXPOSE 8083
ENTRYPOINT ["sh", "-c", "java -Xms128m -Xmx256m -Dserver.port=${PORT:-8083} -jar app.jar"]
