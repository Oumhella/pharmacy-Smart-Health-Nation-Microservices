# Frontend S1 (ms-ai-grc) + S2 (ms-certification-dm-ia), served by nginx.
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .

ARG VITE_G1_ISSUER=http://172.16.1.241:8080
ARG VITE_G1_CLIENT_ID=g1-portal
ARG VITE_G1_REDIRECT_URI=http://172.16.1.224:5175/auth/callback
ARG VITE_G1_LOGOUT_REDIRECT_URI=http://172.16.1.224:5175/
ARG VITE_G1_TOKEN_ENDPOINT=/oauth2/token
ARG VITE_G1_REVOKE_ENDPOINT=/oauth2/revoke

ENV VITE_G1_ISSUER=$VITE_G1_ISSUER \
    VITE_G1_CLIENT_ID=$VITE_G1_CLIENT_ID \
    VITE_G1_REDIRECT_URI=$VITE_G1_REDIRECT_URI \
    VITE_G1_LOGOUT_REDIRECT_URI=$VITE_G1_LOGOUT_REDIRECT_URI \
    VITE_G1_TOKEN_ENDPOINT=$VITE_G1_TOKEN_ENDPOINT \
    VITE_G1_REVOKE_ENDPOINT=$VITE_G1_REVOKE_ENDPOINT

RUN npm run build

FROM nginx:1.27-alpine
ENV GATEWAY_URL=http://172.16.1.241:8080
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
