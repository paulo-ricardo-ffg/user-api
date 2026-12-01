# syntax=docker/dockerfile:1
# Imagem do Spring Boot Admin (spec 006, R006-06 CA-04). Build em múltiplos estágios, mesmo padrão do Dockerfile da API.
# Contexto: raiz do repositório (wrapper único, Dúvida 8 = A). Exclusões em admin-server/Dockerfile.dockerignore.
# Build (na raiz): docker build -f admin-server/Dockerfile -t user-api-admin:local .
# Tags iguais às da API (conferidas no Docker Hub em 28/11/2026).

# ---------- Estágio 1: build ----------
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace

# unzip só no estágio de build: sem ele, o mvnw baixa o .tar.gz do Maven e o compara com o distributionSha256Sum,
# que é o do .zip (o mesmo usado pelo mvnw.cmd no Windows), e a validação falha. A imagem final não o contém.
RUN apt-get update \
    && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*

# Wrapper e pom primeiro: a camada de dependências fica em cache enquanto o pom não mudar.
COPY mvnw ./
COPY .mvn/ .mvn/
COPY admin-server/pom.xml admin-server/pom.xml
RUN sh mvnw -B -q -f admin-server/pom.xml dependency:go-offline

# Código-fonte e empacotamento. Os testes rodam em ".\mvnw.cmd -f admin-server/pom.xml verify" e no CI.
COPY admin-server/src/ admin-server/src/
RUN sh mvnw -B -f admin-server/pom.xml -DskipTests package

# ---------- Estágio 2: runtime ----------
FROM eclipse-temurin:21-jre-noble AS runtime

# Usuário e grupo de sistema sem privilégios, sem shell de login.
RUN groupadd --system admin \
    && useradd --system --gid admin --home-dir /app --no-create-home --shell /usr/sbin/nologin admin

WORKDIR /app
COPY --from=build --chown=admin:admin /workspace/admin-server/target/admin-server-0.0.1-SNAPSHOT.jar /app/app.jar

USER admin:admin
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
