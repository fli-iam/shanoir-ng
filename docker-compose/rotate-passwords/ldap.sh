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

# Run by rotate-passwords.sh with sh inside a container of the 'ldap' service, with the values of
# .env. Sets the passwords of the two LDAP admin accounts:
#  - cn=admin,cn=config            LDAP_CONFIGPASS
#  - cn=admin,<base dn>            LDAP_ROOTPASS (also used by dcm4chee-arc)
# Both are the olcRootPW of their database in cn=config.
#
# Two steps, given as first argument:
#  set    in a one-off container where slapd is not running: cn=config is changed offline
#         (slapmodify), so the current passwords do not matter
#  check  in the service started normally: both accounts log in with their new password

set -e
umask 077

step=${1:?usage: ldap.sh set|check}
config_dir=/etc/openldap/slapd.d

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# passwords go through files (-y, -T), not the command line
pwfile() { printf '%s' "$2" > "$tmp/$1"; echo "$tmp/$1"; }

set_passwords()
{
	if [ ! -f "$config_dir/cn=config.ldif" ] ; then
		echo "error: no LDAP configuration in $config_dir" >&2
		return 1
	fi
	# databases with an admin account: "dn<TAB>root dn"
	dbs=$(slapcat -n0 -F "$config_dir" -o ldif_wrap=no -a '(olcRootDN=*)' 2>/dev/null \
		| awk '/^dn: /{dn=substr($0,5)} /^olcRootDN: /{printf "%s\t%s\n", dn, substr($0,12)}')
	config_db=$(printf '%s\n' "$dbs" | awk -F '\t' '$2 == "cn=admin,cn=config" {print $1}')
	data_db=$(printf '%s\n' "$dbs" | awk -F '\t' '$2 != "cn=admin,cn=config" {print $1}')
	root_dn=$(printf '%s\n' "$dbs" | awk -F '\t' '$2 != "cn=admin,cn=config" {print $2}')
	if [ -z "$config_db" ] || [ -z "$data_db" ] || [ "$(printf '%s\n' "$data_db" | wc -l)" != 1 ] ; then
		echo "error: cannot find the LDAP databases of cn=config and of the base dn" >&2
		return 1
	fi

	root_hash=$(slappasswd -T "$(pwfile root "$LDAP_ROOTPASS")")
	config_hash=$(slappasswd -T "$(pwfile config "$LDAP_CONFIGPASS")")
	cat > "$tmp/modify.ldif" <<EOF
dn: $data_db
changetype: modify
replace: olcRootPW
olcRootPW: $root_hash

dn: $config_db
changetype: modify
replace: olcRootPW
olcRootPW: $config_hash
EOF
	# the files keep the owner slapd runs as
	owner=$(stat -c %u:%g "$config_dir/cn=config.ldif")
	slapmodify -n0 -F "$config_dir" -l "$tmp/modify.ldif" >/dev/null
	chown -R "$owner" "$config_dir"
	echo "    $root_dn: password set"
	echo "    cn=admin,cn=config: password set"
}

check_passwords()
{
	for _ in $(seq 60) ; do
		ldapsearch -x -H ldap://localhost -s base -b '' >/dev/null 2>&1 && break
		sleep 1
	done
	pwfile root "$LDAP_ROOTPASS" >/dev/null
	pwfile config "$LDAP_CONFIGPASS" >/dev/null
	if ! ldapwhoami -x -H ldap://localhost -D cn=admin,cn=config -y "$tmp/config" >/dev/null 2>&1 ; then
		echo "error: cn=admin,cn=config cannot bind with its new password" >&2
		return 1
	fi
	root_dn=$(ldapsearch -LLL -o ldif_wrap=no -x -H ldap://localhost -D cn=admin,cn=config -y "$tmp/config" \
			-b cn=config '(olcRootDN=*)' olcRootDN \
		| awk '/^olcRootDN: /{dn=substr($0,12); if (dn != "cn=admin,cn=config") print dn}')
	if [ -z "$root_dn" ] || ! ldapwhoami -x -H ldap://localhost -D "$root_dn" -y "$tmp/root" >/dev/null 2>&1 ; then
		echo "error: the LDAP root account ($root_dn) cannot bind with its new password" >&2
		return 1
	fi
	echo "    checked: new passwords accepted"
}

case "$step" in
	set) set_passwords ;;
	check) check_passwords ;;
	*) echo "usage: ldap.sh set|check" >&2; exit 1 ;;
esac
