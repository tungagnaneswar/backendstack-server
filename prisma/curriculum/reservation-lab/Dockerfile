FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /lab
COPY pom.xml .
COPY src src
RUN mvn -B -DskipTests package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /lab/target/reservation-lab-1.0.0.jar lab.jar
USER 10001
ENV SERVER_ADDRESS=0.0.0.0
ENTRYPOINT ["java","-jar","lab.jar"]
