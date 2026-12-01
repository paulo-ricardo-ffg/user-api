# syntax=docker/dockerfile:1
# Build em múltiplos estágios (R001-15 CA-02). Tags conferidas no Docker Hub em 28/11/2026.
# Variante noble (Ubuntu 24.04, glibc): base padrão e mantida do Temurin, evita diferenças da musl do Alpine.

# ---------- Estágio 1: build ----------
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace

# unzip só no estágio de build: sem ele, o mvnw baixa o .tar.gz do Maven e o compara com o distributionSha256Sum,
# que é o do .zip (o mesmo usado pelo mvnw.cmd no Windows), e a validação falha. A imagem final não o contém.
RUN apt-get update \
    && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*

# Wrapper e pom primeiro: a camada de dependências fica em cache enquanto o pom não mudar.
COPY mvnw pom.xml ./
COPY .mvn/ .mvn/
RUN sh mvnw -B -q dependency:go-offline

# Código-fonte e empacotamento. Os testes rodam em ".\mvnw.cmd verify" e no CI, não no build da imagem.
COPY src/ src/
RUN sh mvnw -B -DskipTests package

# ---------- Estágio 2: runtime ----------
FROM eclipse-temurin:21-jre-noble AS runtime

# Usuário e grupo de sistema sem privilégios, sem shell de login.
RUN groupadd --system app \
    && useradd --system --gid app --home-dir /app --no-create-home --shell /usr/sbin/nologin app

WORKDIR /app
COPY --from=build --chown=app:app /workspace/target/user-api-0.0.1-SNAPSHOT.jar /app/app.jar

USER app:app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
