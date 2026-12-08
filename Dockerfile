FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml ./
COPY src/main ./src/main
RUN mvn -B -Dmaven.test.skip=true package

FROM eclipse-temurin:17-jre
EXPOSE 8080
WORKDIR /app
COPY --from=build /build/target/goldenticketnew-*.jar /app/cinema.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/cinema.jar"]
