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

# Run by rotate-passwords.sh with sh inside the 'rabbitmq' container, as the 'rabbitmq' user (a
# CLI run as root before the node starts creates an Erlang cookie the node cannot read): sets the
# password of the account of the microservices (RABBITMQ_DEFAULT_USER) to the value the container
# was created with (.env). rabbitmqctl talks to the node with the Erlang cookie, so no old
# password is needed.

set -e

for _ in $(seq 120) ; do
	rabbitmq-diagnostics -q check_running >/dev/null 2>&1 && break
	sleep 1
done
if ! rabbitmq-diagnostics -q check_running >/dev/null 2>&1 ; then
	echo "error: RabbitMQ did not start" >&2
	exit 1
fi

if ! rabbitmqctl list_users -q --no-table-headers | cut -f1 | grep -qxF "$RABBITMQ_DEFAULT_USER" ; then
	echo "error: the account '$RABBITMQ_DEFAULT_USER' does not exist in RabbitMQ. Was it renamed in" \
		".env? Put back the existing name (accounts cannot be renamed)." >&2
	exit 1
fi

# the passwords go through stdin, not the command line
printf '%s' "$RABBITMQ_DEFAULT_PASS" | rabbitmqctl -q change_password "$RABBITMQ_DEFAULT_USER" >/dev/null
echo "    $RABBITMQ_DEFAULT_USER: password set"

if printf '%s' "$RABBITMQ_DEFAULT_PASS" | rabbitmqctl -q authenticate_user "$RABBITMQ_DEFAULT_USER" >/dev/null 2>&1 ; then
	echo "    checked: new password accepted"
else
	echo "error: $RABBITMQ_DEFAULT_USER cannot log in with its new password" >&2
	exit 1
fi
