UPDATE file_uploads SET purge_after = NULL
WHERE category = 'RECORDING' AND deleted_at IS NULL;

DELETE FROM role_permissions rp
USING roles r, permissions p
WHERE rp.role_id = r.id AND rp.tenant_id = r.tenant_id AND rp.permission_id = p.id
  AND r.is_system AND r.code IN ('MANAGER', 'TEAM_LEADER')
  AND p.code IN ('CALL_RECORDING_PLAY', 'CALL_RECORDING_DOWNLOAD');
