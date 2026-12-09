# g1-portal-ui: built once, then served as static files by nginx (no Node at run time).
# The app calls the APIs with relative paths (/api/...): nginx forwards them to the api-gateway
# (GATEWAY_URL, read when the container starts). VITE_* values are baked in at build time.

FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# The space selector's URL: the only page allowed to hand this portal its session (postMessage).
ARG VITE_SPACE_SELECTOR_URL
RUN test -n "$VITE_SPACE_SELECTOR_URL" || { echo "build arg VITE_SPACE_SELECTOR_URL is required" >&2; exit 1; }
RUN npm run build

FROM nginx:1.27-alpine
# The nginx image fills ${GATEWAY_URL} in this template when the container starts.
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
ENV GATEWAY_URL=http://172.16.1.242:8080
EXPOSE 80
