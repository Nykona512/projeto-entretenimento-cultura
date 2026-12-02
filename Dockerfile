# Etapa 1: compila o projeto com Maven 3.9.12 e Java 21.
FROM maven:3.9.12-eclipse-temurin-21-noble AS build
WORKDIR /app

# Copia primeiro o pom.xml para reaproveitar o cache de dependências.
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline

# Copia o código e gera o JAR executável do Spring Boot.
# Os testes devem ser executados separadamente; o build não depende de um banco ativo.
COPY src ./src
RUN mvn -B -ntp -DskipTests package

# Etapa 2: executa somente o JAR, sem Maven ou compilador na imagem final.
FROM eclipse-temurin:21-jre-noble AS runtime
WORKDIR /app
COPY --from=build /app/target/projeto-final-1.0-SNAPSHOT.jar /app/app.jar

# Executa a API sem privilégios de root.
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
