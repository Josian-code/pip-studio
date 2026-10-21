ARG PLAYWRIGHT_BASE_IMAGE=mcr.microsoft.com/playwright:v1.61.1-noble
FROM ${PLAYWRIGHT_BASE_IMAGE}

ENV NODE_ENV=production \
    PLAYWRIGHT_BROWSERS_PATH=/ms-playwright

WORKDIR /opt/pip-browser

COPY package.json package-lock.json ./
RUN npm ci --omit=dev --ignore-scripts \
    && npm cache clean --force

COPY server.mjs security.mjs media-policy.mjs page-policy.mjs egress-proxy.mjs browser-runtime.mjs ./

RUN useradd --create-home --uid 10001 pipworker \
    && chown -R pipworker:pipworker /opt/pip-browser

USER pipworker

EXPOSE 8090

CMD ["node", "server.mjs"]
