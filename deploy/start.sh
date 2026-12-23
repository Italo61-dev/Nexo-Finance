#!/bin/sh
# Sobe o Spring (porta interna 8081) e o nginx (porta pública $PORT).
# Se um dos dois parar, o container para e o Heroku reinicia.
set -eu

PORT="${PORT:-8080}"
export PORT

# Heroku Postgres entrega DATABASE_URL=postgres://usuario:senha@host:porta/banco.
# O Spring precisa do formato JDBC, então convertemos (a menos que já venha SPRING_DATASOURCE_URL).
if [ -n "${DATABASE_URL:-}" ] && [ -z "${SPRING_DATASOURCE_URL:-}" ]; then
  rest="${DATABASE_URL#*://}"
  creds="${rest%%@*}"
  hostdb="${rest#*@}"
  export SPRING_DATASOURCE_USERNAME="${creds%%:*}"
  export SPRING_DATASOURCE_PASSWORD="${creds#*:}"
  export SPRING_DATASOURCE_URL="jdbc:postgresql://${hostdb}?sslmode=${DB_SSLMODE:-require}"
fi

# O Heroku liga o container com /tmp vazio e um usuário qualquer: tudo do nginx fica em /tmp.
mkdir -p /tmp/nginx
envsubst '${PORT}' < /app/nginx.conf.template > /tmp/nginx/nginx.conf

java -Dserver.port=8081 -jar /app/app.jar &
JAVA_PID=$!

nginx -p /tmp/nginx -e stderr -c /tmp/nginx/nginx.conf -g 'daemon off;' &
NGINX_PID=$!

trap 'kill -TERM "$JAVA_PID" "$NGINX_PID" 2>/dev/null' TERM INT

# Espera qualquer um terminar e derruba o outro.
while kill -0 "$JAVA_PID" 2>/dev/null && kill -0 "$NGINX_PID" 2>/dev/null; do
  sleep 2
done
kill -TERM "$JAVA_PID" "$NGINX_PID" 2>/dev/null || true
wait
exit 1
