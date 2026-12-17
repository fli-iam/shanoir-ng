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

# Run by rotate-passwords.sh with bash inside a container of the 'database' or the
# 'keycloak-database' service, with the values of .env. Sets the passwords and the rights of its
# accounts as a new install would have them:
#  - root: password MARIADB_ROOT_PASSWORD
#  - each account of a service: its password, no global privilege, only its own schema(s),
#    only as '<user>'@'%' (other host variants, eg 'keycloak'@'localhost', are dropped)
# The accounts are those of 2_add_users.sh ('database') or MARIADB_USER on MARIADB_DATABASE
# ('keycloak-database'). They must exist: an account renamed in .env is an error.
#
# Two steps, given as first argument:
#  set    in a one-off container started with --skip-grant-tables --skip-networking: no
#         password is needed, so the current ones do not matter
#  check  in the service started normally: every account logs in with its new password, over
#         the network like the services, and has no global privilege
# Exit status 2: the server did not start (its logs tell why).

set -eo pipefail

step=${1:?usage: mariadb.sh set|check}

# escape a value for a single-quoted SQL string / a backquoted SQL identifier
sql_string() { printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e "s/'/''/g"; }
# shellcheck disable=SC2016 # literal backquotes
sql_identifier() { printf '%s' "$1" | sed -e 's/`/``/g'; }

# accounts: "user<TAB>password<TAB>schema schema..."
accounts()
{
	if [ -n "${MARIADB_USER:-}" ] ; then
		# keycloak-database
		printf '%s\t%s\t%s\n' "$MARIADB_USER" "$MARIADB_PASSWORD" "$MARIADB_DATABASE"
		return
	fi
	# database: same accounts and schemas as 2_add_users.sh
	local services="studies users import datasets preclinical migrations" s S var user pw schemas
	for s in $services ; do
		S=$(echo "$s" | tr '[:lower:]' '[:upper:]')
		var="SHANOIR_${S}_DB_USER";     user="${!var}"
		var="SHANOIR_${S}_DB_PASSWORD"; pw="${!var}"
		if [ -z "$user" ] || [ -z "$pw" ] ; then
			echo "error: SHANOIR_${S}_DB_USER or SHANOIR_${S}_DB_PASSWORD is not set" >&2
			return 1
		fi
		if [ "$s" = migrations ] ; then
			schemas=
			for t in $services ; do
				var="SHANOIR_$(echo "$t" | tr '[:lower:]' '[:upper:]')_DB_NAME"
				schemas="$schemas ${!var:-$t}"
			done
		else
			var="SHANOIR_${S}_DB_NAME"; schemas="${!var:-$s}"
		fi
		printf '%s\t%s\t%s\n' "$user" "$pw" "$schemas"
	done
}

list="$(accounts)"

set_passwords()
{
	# wait for the server itself: before it, the image entrypoint may run a temporary server on
	# the same socket (upgrade of an older install)
	for _ in $(seq 300) ; do
		[ "$(cat /proc/1/comm)" = mariadbd ] && mariadb -uroot -e 'SELECT 1' >/dev/null 2>&1 && break
		sleep 1
	done
	if ! mariadb -uroot -e 'SELECT 1' >/dev/null 2>&1 ; then
		echo "error: the database server did not start" >&2
		return 2
	fi

	# all accounts must exist before changing anything
	local user pw schemas n u host schema
	while IFS="$(printf '\t')" read -r user pw schemas ; do
		n=$(mariadb -uroot -N -e "SELECT COUNT(*) FROM mysql.global_priv WHERE User='$(sql_string "$user")'")
		if [ "$n" = 0 ] ; then
			echo "error: the account '$user' does not exist in this database. Was it renamed in .env?" \
				"Put back the existing name (accounts cannot be renamed)." >&2
			return 1
		fi
	done <<< "$list"

	# built first (the queries need the grants still skipped), then run in one session: after
	# FLUSH PRIVILEGES, a new connection would need a password
	local sql
	sql=$(
		echo "FLUSH PRIVILEGES;"
		while IFS="$(printf '\t')" read -r user pw schemas ; do
			u="$(sql_string "$user")"
			for host in $(mariadb -uroot -N -e "SELECT Host FROM mysql.global_priv WHERE User='$u' AND Host<>'%'") ; do
				echo "DROP USER '$u'@'$(sql_string "$host")';"
			done
			echo "CREATE USER IF NOT EXISTS '$u'@'%' IDENTIFIED BY '$(sql_string "$pw")';"
			echo "ALTER USER '$u'@'%' IDENTIFIED BY '$(sql_string "$pw")';"
			echo "REVOKE ALL PRIVILEGES, GRANT OPTION FROM '$u'@'%';"
			for schema in $schemas ; do
				echo "GRANT ALL ON \`$(sql_identifier "$schema")\`.* TO '$u'@'%';"
			done
		done <<< "$list"
		for host in $(mariadb -uroot -N -e "SELECT Host FROM mysql.global_priv WHERE User='root'") ; do
			echo "ALTER USER 'root'@'$(sql_string "$host")' IDENTIFIED BY '$(sql_string "$MARIADB_ROOT_PASSWORD")';"
		done
	)
	printf '%s\n' "$sql" | mariadb -uroot

	while IFS="$(printf '\t')" read -r user pw schemas ; do
		# shellcheck disable=SC2086 # one word per schema
		echo "    $user: password set, rights limited to:$(printf ' %s' $schemas)"
	done <<< "$list"
	echo "    root: password set"
}

check_passwords()
{
	local ip user pw schemas global failed=0
	ip=$(hostname -i | awk '{print $1}')
	while IFS="$(printf '\t')" read -r user pw schemas ; do
		if ! global=$(MYSQL_PWD="$pw" mariadb -h"$ip" -u"$user" -N -e 'SHOW GRANTS' 2>/dev/null) ; then
			echo "error: $user cannot log in with its new password" >&2
			failed=1
		elif echo "$global" | grep 'ON \*\.\*' | grep -vq '^GRANT USAGE ON' ; then
			echo "error: $user still has global privileges" >&2
			failed=1
		fi
	done <<< "$list"
	if ! MYSQL_PWD="$MARIADB_ROOT_PASSWORD" mariadb -uroot -e 'SELECT 1' >/dev/null 2>&1 ; then
		echo "error: root cannot log in with its new password" >&2
		failed=1
	fi
	[ "$failed" = 0 ] && echo "    checked: new passwords accepted, no global privileges"
	return "$failed"
}

case "$step" in
	set) set_passwords ;;
	check) check_passwords ;;
	*) echo "usage: mariadb.sh set|check" >&2; exit 1 ;;
esac
