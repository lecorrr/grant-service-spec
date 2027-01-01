# All images of this project. compose.yaml builds them; one alone: docker build --target service .
# The tests do not run here but in "make check", as in the pipeline. The images of others are named by their digest, too,
# so a build next year starts from the same ones. Dependabot proposes newer ones.

FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS build
WORKDIR /build
COPY . .
RUN --mount=type=cache,id=grants-maven,target=/root/.m2 \
    ./mvnw --batch-mode --no-transfer-progress package -Dmaven.test.skip=true
RUN java -Djarmode=tools -jar service/target/service.jar extract --destination /out/service && \
    java -Djarmode=tools -jar letters/target/letters.jar extract --destination /out/letters

FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70 AS runtime
RUN addgroup -g 10001 grants && adduser -u 10001 -G grants -D -H grants
WORKDIR /app
USER 10001:10001
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-XX:+ExitOnOutOfMemoryError", "-cp"]

# The two services, and with another command the migrations of their databases.
FROM runtime AS service
COPY --from=build /out/service /app/
CMD ["service.jar", "lab.grants.GrantServiceApplication"]

FROM runtime AS letters
COPY --from=build /out/letters /app/
CMD ["letters.jar", "lab.letters.LettersApplication"]

FROM runtime AS registers
COPY --from=build /build/registers/target/registers.jar /app/
CMD ["registers.jar", "lab.registers.Registers"]

# What checks the documents and plays the scenarios.
FROM node:26-alpine@sha256:5f34ae846dc28d3666d2929d94301a3cf79ca946c36f467525ee869dfb171e33 AS tools
# In the root the packages are also found from a checkout that is mounted at /repo.
WORKDIR /
COPY tools/package.json tools/package-lock.json tools/.npmrc /
RUN npm ci && npm cache clean --force
ENV PATH=/node_modules/.bin:$PATH
COPY tools /repo/tools
COPY postman /repo/postman
WORKDIR /repo
USER node

# What draws the processes: the browser that belongs to playwright-core in tools/package.json.
FROM mcr.microsoft.com/playwright:v1.66.1-noble@sha256:6e51ecafc37cbc4a35e851b5610767561f89e7f0de7d2e91032b74a24f854199 AS pictures
COPY --from=tools /node_modules /node_modules
WORKDIR /repo
USER pwuser

# Tools of others, just as they are. They stand here because Dependabot looks after this file.
FROM plantuml/plantuml:1.2026.10@sha256:2cf2f097652701319e29b9e6a809e68d4ddb06fbeeb696705c097da8fa6d0507 AS uml
FROM aquasec/trivy:0.77.0@sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36 AS trivy
FROM tufin/oasdiff:v1.46.0@sha256:67581554d27e2ea46d16723da327be473d4d5480541f57dabb91fee8a7ae06cf AS oasdiff
