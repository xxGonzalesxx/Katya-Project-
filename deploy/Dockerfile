FROM eclipse-temurin:25-jre
WORKDIR /app
COPY Katya-Project-1.0-SNAPSHOT.jar /app/dormhub.jar
USER 10001:10001
ENTRYPOINT ["java","-XX:MaxRAMPercentage=65","-jar","/app/dormhub.jar"]
