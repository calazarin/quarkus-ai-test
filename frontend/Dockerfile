# Next.js front end, multi-stage build on the standalone output
# (next.config.ts: output "standalone"). Based on the official
# vercel/next.js examples/with-docker Dockerfile. Alpine in every stage, so
# the musl builds npm installs are the ones that run. Keep the Node version
# in sync with .nvmrc.
ARG NODE_IMAGE=node:24.23.0-alpine

FROM ${NODE_IMAGE} AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci

FROM ${NODE_IMAGE} AS builder
WORKDIR /app
ENV NEXT_TELEMETRY_DISABLED=1
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN npm run build

FROM ${NODE_IMAGE} AS runner
WORKDIR /app
# Docker sets HOSTNAME to the container ID; the server must listen on all
# interfaces. The standalone server's port defaults to 3000.
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    HOSTNAME=0.0.0.0
# Writable prerender cache for the non-root user.
RUN mkdir .next && chown node:node .next
COPY --from=builder --chown=node:node /app/.next/standalone ./
COPY --from=builder --chown=node:node /app/.next/static ./.next/static
# When a public/ folder is added, also copy it:
# COPY --from=builder --chown=node:node /app/public ./public
USER node
EXPOSE 3000
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --start-interval=2s --retries=3 \
    CMD wget -qO /dev/null http://127.0.0.1:3000/ || exit 1
CMD ["node", "server.js"]
