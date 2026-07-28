FROM node:22-alpine3.22

ENV NODE_ENV=production

WORKDIR /opt/pip-readability

COPY package.json package-lock.json ./
RUN apk upgrade --no-cache \
    && npm ci --omit=dev --ignore-scripts \
    && npm cache clean --force

COPY server.mjs extractor.mjs ./

RUN addgroup -g 10001 pipworker \
    && adduser -D -u 10001 -G pipworker pipworker \
    && chown -R pipworker:pipworker /opt/pip-readability

USER pipworker

EXPOSE 8090

CMD ["node", "server.mjs"]
