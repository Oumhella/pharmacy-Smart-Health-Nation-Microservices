# space-selector-ui: built once, then served as static files by nginx (no Node at run time).
# The VITE_* values are baked into the JavaScript at build time: pass them as build args
# (deploy-compose.yml does, with the shared deployment plan's addresses).

FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# Public URL of the platform (api-gateway): login, token and logout go there.
ARG VITE_GATEWAY_URL
# Login client of the G1 frontends in ms-identite-ins.
ARG VITE_OIDC_CLIENT_ID=g1-portal
# Where the "Inspecteur AMO" tile opens g1-portal-ui.
ARG VITE_G1_PORTAL_URL
RUN test -n "$VITE_GATEWAY_URL" || { echo "build arg VITE_GATEWAY_URL is required" >&2; exit 1; }
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
