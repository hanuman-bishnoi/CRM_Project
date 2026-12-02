#!/usr/bin/env bash
set -euo pipefail
umask 077

root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
backup_dir="${CRM_BACKUP_DIR:?Set CRM_BACKUP_DIR to a backup directory}"
recipient="${CRM_BACKUP_AGE_RECIPIENT:?Set CRM_BACKUP_AGE_RECIPIENT to the backup public key}"
retention_days="${CRM_BACKUP_RETENTION_DAYS:-30}"
if ! command -v age >/dev/null; then
    printf '%s\n' 'Install age on the backup host before running this script.' >&2
    exit 2
fi
if [[ ! "$retention_days" =~ ^[1-9][0-9]*$ ]]; then
    printf '%s\n' 'CRM_BACKUP_RETENTION_DAYS must be a positive integer.' >&2
    exit 2
fi
if [[ "$backup_dir" != /* || "$backup_dir" == / ]]; then
    printf '%s\n' 'CRM_BACKUP_DIR must be a dedicated absolute path.' >&2
    exit 2
fi
mkdir -p -- "$backup_dir"
backup_dir="$(cd -- "$backup_dir" && pwd -P)"
if [[ "$backup_dir" == / ]]; then
    exit 2
fi

cd -- "$root"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
work="$(mktemp -d "$backup_dir/.crm-backup.XXXXXXXX")"
trap 'rm -f -- "$work/database.dump.age" "$work/files.tar.gz.age"; rmdir -- "$work" 2>/dev/null || true' EXIT

docker compose exec -T postgres pg_dump --username=crm --format=custom crm \
    | age --encrypt --recipient "$recipient" > "$work/database.dump.age"
docker compose exec -T backend tar -czf - -C /data/crm-files . \
    | age --encrypt --recipient "$recipient" > "$work/files.tar.gz.age"
test -s "$work/database.dump.age"
test -s "$work/files.tar.gz.age"
mv -T -- "$work" "$backup_dir/crm-backup-$stamp"
trap - EXIT

find "$backup_dir" -mindepth 1 -maxdepth 1 -type d \
    -name 'crm-backup-????????T??????Z' -mtime "+$retention_days" \
    -exec sh -c '
        if [ -f "$1/database.dump.age" ] && [ -f "$1/files.tar.gz.age" ]; then
            rm -f -- "$1/database.dump.age" "$1/files.tar.gz.age"
            rmdir -- "$1"
        fi
    ' sh {} \;
