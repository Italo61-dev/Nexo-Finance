# Nexo Finance em um container só (#137): o nginx entrega as telas e repassa /api para o Spring.
# Usado pelo Heroku (heroku.yml) e por qualquer servidor com Docker.

# 1) Telas (Angular)
FROM node:22-alpine AS frontend
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npx ng build --configuration production

# 2) Backend (Spring Boot)
FROM maven:3.9.9-eclipse-temurin-17-alpine AS backend
WORKDIR /app
COPY backend/pom.xml .
RUN mvn dependency:go-offline -B -q
COPY backend/src ./src
RUN mvn clean package -DskipTests -B -q

# 3) Imagem final
FROM eclipse-temurin:17-jre-alpine
RUN apk add --no-cache nginx gettext \
    && addgroup -S app && adduser -S app -G app \
    && mkdir -p /tmp/nginx && chown -R app:app /tmp/nginx /var/lib/nginx /var/log/nginx
WORKDIR /app
COPY --from=backend --chown=app:app /app/target/*.jar app.jar
COPY --from=frontend --chown=app:app /app/dist/nexo-finance-web/browser /app/public
COPY --chown=app:app deploy/nginx.conf.template deploy/start.sh /app/
RUN chmod +x /app/start.sh
USER app
ENV PORT=8080 \
    SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65 -XX:+UseSerialGC -Xss512k"
EXPOSE 8080
CMD ["/app/start.sh"]
