# The tools of this project; one alone: docker build --target tools .
# The images of others are named by their digest, too, so a build next year starts from the same ones.

# What checks the documents.
FROM node:26-alpine@sha256:5f34ae846dc28d3666d2929d94301a3cf79ca946c36f467525ee869dfb171e33 AS tools
# In the root the packages are also found from a checkout that is mounted at /repo.
WORKDIR /
COPY tools/package.json tools/package-lock.json tools/.npmrc /
RUN npm ci && npm cache clean --force
ENV PATH=/node_modules/.bin:$PATH
COPY tools /repo/tools
WORKDIR /repo
USER node

# What draws the processes: the browser that belongs to playwright-core in tools/package.json.
FROM mcr.microsoft.com/playwright:v1.66.1-noble@sha256:6e51ecafc37cbc4a35e851b5610767561f89e7f0de7d2e91032b74a24f854199 AS pictures
COPY --from=tools /node_modules /node_modules
WORKDIR /repo
USER pwuser

# Tools of others, just as they are. They stand here because Dependabot looks after this file.
FROM plantuml/plantuml:1.2026.10@sha256:2cf2f097652701319e29b9e6a809e68d4ddb06fbeeb696705c097da8fa6d0507 AS uml
