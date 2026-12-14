FROM oven/bun:1.3-alpine
LABEL app=wick-server
WORKDIR /app
COPY package.json bun.lock* ./
RUN bun install --production --frozen-lockfile || bun install --production
COPY src ./src
COPY public ./public
ENV PORT=7733
EXPOSE 7733
USER bun
CMD ["bun", "src/index.ts"]
