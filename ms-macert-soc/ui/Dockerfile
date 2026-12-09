# Front de S3 (maCERT-Santé) en mode réel, servi par nginx.
# Construction : docker build -t macert-soc-front .
# Lancement    : docker run -d -p 5176:80 -e GATEWAY_URL=http://192.168.1.10:8080 macert-soc-front

# 1. Construction (npm run build:reel). Les VITE_* sont figées dans le JavaScript à cette étape.
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# Adresses du déploiement Proxmox (gateway G1 sur 192.168.1.10, front sur la VM de G4 192.168.1.14).
# L'URL de retour doit être déclarée à l'identique chez G1 (client macert-soc).
ARG VITE_G1_AUTHORIZE_URL=http://192.168.1.10:8080/oauth2/authorize
ARG VITE_G1_REDIRECT_URI=http://192.168.1.14:5176/auth/callback
ARG VITE_G1_CLIENT_ID=macert-soc
ENV VITE_G1_AUTHORIZE_URL=$VITE_G1_AUTHORIZE_URL \
    VITE_G1_REDIRECT_URI=$VITE_G1_REDIRECT_URI \
    VITE_G1_CLIENT_ID=$VITE_G1_CLIENT_ID
RUN npm run build:reel

# 2. Service : fichiers statiques + relais vers la gateway (même origine, donc pas de CORS).
FROM nginx:1.27-alpine
# Adresse de la gateway G1, lue au démarrage du conteneur (modèle nginx, envsubst).
ENV GATEWAY_URL=http://192.168.1.10:8080
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
