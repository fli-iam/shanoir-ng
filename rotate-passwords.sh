#!/bin/sh
# Shanoir NG - Import, manage and share neuroimaging data
# Copyright (C) 2009-2019 Inria - https://www.inria.fr/
# Contact us on https://project.inria.fr/shanoir/
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# You should have received a copy of the GNU General Public License
# along with this program. If not, see https://www.gnu.org/licenses/gpl-3.0.html

# Applies the passwords of .env to the accounts of an existing install, and limits the rights of
# the database accounts to their own schema, as a new install has them. The databases, RabbitMQ
# and LDAP only read these passwords when their volume is created: without this, an existing
# install keeps its old passwords (and its accounts with ALL ON *.*), and refuses the new ones.
#
#  - database           root, and the account of each microservice (own schema only)
#  - keycloak-database  root, and the account of Keycloak (keycloak schema only)
#  - rabbitmq           the account of the microservices
#  - dcm4chee-database  the PACS account                     } only when the configuration
#  - ldap               the LDAP root and config accounts    } has the PACS
#
# Usage, during a maintenance (see README, "CHANGE THE PASSWORDS OF AN EXISTING INSTALL"):
#   docker compose down               # NOT -v
#   (set the new values in .env)
#   ./rotate-passwords.sh
#   ./deploy.sh                       # recreates the other services with the new passwords
#
# The current passwords are not needed: the MariaDB databases are changed in a one-off container
# that skips the password checks and accepts no network connection, LDAP while slapd is stopped,
# RabbitMQ with rabbitmqctl (Erlang cookie), and the PACS database through its local connections,
# which are trusted. Running it again is harmless. The account names must not change.

set -e

cd "$(dirname "$0")"

./check-env.sh

services=$(docker compose config --services)
enabled() { echo "$services" | grep -qx "$1"; }

targets="database keycloak-database"
if enabled ldap ; then
	targets="$targets ldap dcm4chee-database"
fi

# two servers on the same volume would damage it
# shellcheck disable=SC2086 # targets is a list of services
if [ -n "$(docker compose ps -q $targets)" ] ; then
	echo "error: stop shanoir first, keeping the volumes: docker compose down (not -v)" >&2
	exit 1
fi

project=$(docker compose config --format json | sed -n 's/^ *"name": "\([^"]*\)".*/\1/p' | head -n 1)
volume_exists()
{
	[ -n "$(docker volume ls -q --filter "label=com.docker.compose.project=$project" \
		--filter "label=com.docker.compose.volume=$1")" ]
}

# one-off container of a service, removed on exit, also after an error
oneoff=""
cleanup() { [ -z "$oneoff" ] || docker rm -f "$oneoff" >/dev/null 2>&1 || true; }
trap cleanup EXIT
trap 'exit 1' INT TERM

# quiet: shows the output of a command only if it fails
quiet()
{
	if ! out=$("$@" 2>&1) ; then
		echo "$out" >&2
		return 1
	fi
}

# script <service> <shell> <script> <step>: runs a script of docker-compose/rotate-passwords in
# the started service (not on a command line: the passwords come from the environment of the
# container, ie from .env)
script()
{
	docker compose exec -T "$1" "$2" -c "$(cat "docker-compose/rotate-passwords/$3")" "$3" "$4"
}

start()
{
	if ! quiet docker compose up -d --wait "$1" ; then
		echo "error: $1 did not start" >&2
		exit 1
	fi
}

rotate_mariadb()
{
	service=$1 volume=$2
	echo "$service:"
	if ! volume_exists "$volume" ; then
		echo "    no volume: nothing to change (it is created with the passwords of .env)"
		return
	fi
	# with the image entrypoint, which upgrades an older install first (without password)
	oneoff="shanoir-rotate-$service-$$"
	quiet docker compose run -d --no-deps --name "$oneoff" "$service" \
		--skip-grant-tables --skip-networking
	status=0
	docker exec -i "$oneoff" bash -c "$(cat docker-compose/rotate-passwords/mariadb.sh)" \
		mariadb.sh set || status=$?
	if [ "$status" != 0 ] ; then
		[ "$status" != 2 ] || docker logs --tail 30 "$oneoff" >&2
		exit 1
	fi
	# SIGTERM: clean shutdown
	docker stop -t 300 "$oneoff" >/dev/null
	if [ "$(docker inspect -f '{{.State.ExitCode}}' "$oneoff")" != 0 ] ; then
		docker logs --tail 30 "$oneoff" >&2
		echo "error: the one-off database server did not stop cleanly" >&2
		exit 1
	fi
	docker rm "$oneoff" >/dev/null
	oneoff=""
	start "$service"
	script "$service" bash mariadb.sh check
}

rotate_ldap()
{
	echo "ldap:"
	if ! volume_exists dcm4chee-sldap-data ; then
		echo "    no volume: nothing to change (it is created with the passwords of .env)"
		return
	fi
	# slapd not started: cn=config is changed offline
	oneoff="shanoir-rotate-ldap-$$"
	docker compose --progress quiet run -T --no-deps --name "$oneoff" --entrypoint sh ldap \
		-c "$(cat docker-compose/rotate-passwords/ldap.sh)" ldap.sh set
	docker rm "$oneoff" >/dev/null
	oneoff=""
	start ldap
	script ldap sh ldap.sh check
}

rotate_rabbitmq()
{
	echo "rabbitmq:"
	if ! volume_exists rabbitmq-data ; then
		echo "    no volume: nothing to change (it is created with the password of .env)"
		return
	fi
	start rabbitmq
	# as the rabbitmq user, see rabbitmq.sh
	docker compose exec -T -u rabbitmq rabbitmq sh -c \
		"$(cat docker-compose/rotate-passwords/rabbitmq.sh)" rabbitmq.sh
}

rotate_postgres()
{
	echo "dcm4chee-database:"
	if ! volume_exists dcm4chee-database-data ; then
		echo "    no volume: nothing to change (it is created with the passwords of .env)"
		return
	fi
	start dcm4chee-database
	script dcm4chee-database sh postgres.sh set
}

rotate_mariadb database database-data
rotate_mariadb keycloak-database keycloak-database-data
rotate_rabbitmq
if enabled ldap ; then
	rotate_postgres
	rotate_ldap
else
	echo "(no PACS in the configuration: dcm4chee-database and ldap skipped)"
fi

echo "done: now run ./deploy.sh to start the other services with the new passwords"
