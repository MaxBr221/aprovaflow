#!/bin/sh
set -eu

if [ -z "${DB_URL:-}" ] && [ -n "${DATABASE_URL:-}" ]; then
  case "${DATABASE_URL}" in
    postgres://*|postgresql://*)
      stripped="${DATABASE_URL#*://}"
      creds="${stripped%%@*}"
      host_and_db="${stripped#*@}"
      if [ "${creds}" != "${stripped}" ]; then
        if [ -z "${DB_USERNAME:-}" ]; then
          export DB_USERNAME="${creds%%:*}"
        fi
        if [ -z "${DB_PASSWORD:-}" ]; then
          export DB_PASSWORD="${creds#*:}"
        fi
      fi
      host_port="${host_and_db%%/*}"
      db_path="${host_and_db#*/}"
      case "${host_port}" in
        *:*) ;;
        *) host_port="${host_port}:5432" ;;
      esac
      export DB_URL="jdbc:postgresql://${host_port}/${db_path}"
      ;;
    jdbc:postgresql://*)
      export DB_URL="${DATABASE_URL}"
      ;;
  esac
fi

exec java ${JAVA_OPTS:-} -jar /app/app.jar "$@"
