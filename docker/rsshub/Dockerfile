ARG RSSHUB_BASE_IMAGE=diygod/rsshub@sha256:35f0de12bad7250c90aa8416081dc8b3eb87903306e81c1a5f5cc112ae860212
FROM ${RSSHUB_BASE_IMAGE} AS builder

WORKDIR /app

# The upstream image keeps the exact Git objects and build dependencies used by
# its runtime bundle. Restore that matching source tree, add the Pip Studio route,
# then rebuild so the extension stays compatible with the pinned upstream image.
RUN git checkout HEAD -- lib scripts assets/build
COPY routes/weibo/search/news.ts /app/lib/routes/weibo/search/news.ts
COPY routes/twitter/user.ts /app/lib/routes/twitter/user.ts
RUN corepack pnpm install --frozen-lockfile --prod=false --ignore-scripts
RUN npm run build \
    && test -n "$(find dist -maxdepth 1 -type f -name 'weibo-news-*.mjs' -print -quit)" \
    && test -n "$(find dist -maxdepth 1 -type f -name 'twitter-user-*.mjs' -print -quit)"

FROM ${RSSHUB_BASE_IMAGE}

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY --from=builder /app/dist /app/dist
COPY --from=builder /app/assets/build /app/assets/build
