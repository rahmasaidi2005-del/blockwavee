# Image unique pour le serveur, les noeuds et le moniteur (le composant est choisi par la commande)
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -q package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/classes ./classes
COPY --from=build /app/target/lib ./lib
ENTRYPOINT ["java", "-cp", "/app/classes:/app/lib/*"]
