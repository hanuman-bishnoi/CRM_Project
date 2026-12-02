#!/usr/bin/env bash
set -euo pipefail
umask 077

root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
backup_dir="${CRM_BACKUP_DIR:?Set CRM_BACKUP_DIR to a backup directory}"
retention_days="${CRM_BACKUP_RETENTION_DAYS:-14}"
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
trap 'rm -f -- "$work/database.dump" "$work/files.tar.gz"; rmdir -- "$work" 2>/dev/null || true' EXIT

docker compose exec -T postgres pg_dump --username=crm --format=custom crm > "$work/database.dump"
docker compose exec -T backend tar -czf - -C /data/crm-files . > "$work/files.tar.gz"
test -s "$work/database.dump"
test -s "$work/files.tar.gz"
mv -T -- "$work" "$backup_dir/crm-backup-$stamp"
trap - EXIT

find "$backup_dir" -mindepth 1 -maxdepth 1 -type d \
    -name 'crm-backup-????????T??????Z' -mtime "+$retention_days" \
    -exec sh -c '
        rm -f -- "$1/database.dump" "$1/files.tar.gz"
        rmdir -- "$1"
    ' sh {} \;
