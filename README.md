# CRM workspace

This repository contains the Java 21 and Spring Boot backend for the CRM technical blueprint. PostgreSQL stores CRM records and Flyway applies the schema. Redis supports authentication sessions, caching and presence.

The React workspace is in `frontend/`. Run `docker compose --profile ui up --build -d` to serve it on `http://127.0.0.1:5173` alongside the API. For development, start the backend and run `npm ci` and `npm run dev` in `frontend/`. Vite proxies API and WebSocket requests to port 8080 by default. Set `CRM_API_TARGET` if your backend uses another address. Sign in with the administrator configured for the backend and change the initial password when prompted.

## Run locally

1. Copy `.env.example` to `.env`. Set database and Redis passwords, a JWT secret of at least 64 bytes and a base64-encoded 32-byte AES key. Set all three initial administrator fields for the first startup.
2. Run `docker compose up --build -d`. Check `docker compose logs -f backend` while Flyway applies migrations.
3. Open `http://localhost:8080/swagger-ui.html` in the default development profile. Sign in through `POST /api/v1/auth/login` and change the initial password before using the protected APIs.
4. Run `mvn -B verify` from `backend/` with Java 21.

For integration tests, point `CRM_TEST_DB_URL` at an empty PostgreSQL test database and start Redis. Optional overrides include `CRM_TEST_DB_USER`, `CRM_TEST_DB_PASSWORD`, `CRM_TEST_REDIS_HOST`, `CRM_TEST_REDIS_PORT` and `CRM_TEST_REDIS_DATABASE`. The integration suite populates synthetic data, so use a dedicated database and Redis instance.

The test and development profiles expose Swagger when enabled. Production uses a secure refresh cookie and requires an HTTPS endpoint. The optional proxy profile provides a local HTTP reverse proxy and WebSocket forwarding. Supply a TLS-enabled reverse proxy and a certificate for your public deployment before exposing the service.

## Internal chat and calls

Create rooms and send messages through `/api/v1/chat`. Connect to STOMP at `/ws` with the bearer access token in the CONNECT frame. Subscribe to `/user/queue/chat` for room events and `/user/queue/signal` for call events. When the connection closes with code `1008` and reason `Access token expired`, refresh the access token before reconnecting. Call control and WebRTC offer, answer and ICE forwarding use `/api/v1/rtc`. Signaling is separate from the media transport.

A client obtains STUN/TURN settings from `GET /api/v1/rtc/ice`. To enable the coturn profile, configure the same `RTC_TURN_SECRET` in the backend and relay, set the public relay address, and open the configured listener and relay ports. The credential format follows the [coturn TURN REST authentication reference](https://github.com/coturn/coturn/blob/master/README.turnserver).

Staff manage appointments at `/api/v1/teleconsultations`. The patient client exchanges the appointment's one-time token at `POST /api/v1/public/teleconsultation/join` and uses the returned session token as a bearer token on the guest signaling and ICE endpoints. Doctor and guest clients can poll their respective signaling queues once the consultation starts.

## Password reset email

Set `CRM_PASSWORD_RESET_EMAIL_ENABLED=true` with the SMTP settings, `CRM_PASSWORD_RESET_FROM` and the HTTPS `CRM_PASSWORD_RESET_URL` served by your client. The backend sends a link containing the single-use token after the database transaction commits. The client submits that token and the new password to `POST /api/v1/auth/reset-password`.

## Lead and patient intake

Open **Leads → Import leads** to map spreadsheet columns, validate the rows, review the counts and then import. Use **Review duplicates** to compare, merge or keep matching records. Merge requires a common owner and stops if the records reference conflicting patient, customer, campaign or chat records.

Staff with prescription upload permission can generate a link from a patient record. The link expires after 30 minutes and accepts a single photo or PDF. The patient submits through the public upload screen, and the file goes to the pharmacist queue in encrypted storage.

## Backups

Install [age](https://github.com/FiloSottile/age) on the Docker host. Generate a backup key pair and store the recovery identity separately from the backup host. Set `CRM_BACKUP_AGE_RECIPIENT` to its public key and `CRM_BACKUP_DIR` to a dedicated absolute path. Schedule `bash infra/postgres/backup.sh` daily. The script encrypts the database dump and file archive as they are written. Backups created by this script expire after 30 days by default. `CRM_BACKUP_RETENTION_DAYS` overrides the default. Review any earlier plaintext backups separately.

Verify recovery using a sandbox database and an empty recovery directory. Stream the decrypted database archive into `pg_restore --exit-on-error --dbname=<sandbox-db>`. Stream the decrypted file archive into `tar -xzf - -C <recovery-directory>`. Use `age --decrypt -i <recovery-identity> <archive>` on the input side of each pipeline. Schedule backups during a quiet period if the database and uploaded files need to represent the same point in time.

## File retention

Call recordings are compressed after 90 days by default and stay available through the same playback API. The nightly cleanup job archives existing recordings and encrypts legacy prescription files. Prescription file downloads are audited and decrypt using the configured AES key. Preserve that key with your recovery material.

See [PROJECT_STATUS.md](PROJECT_STATUS.md) for verified workflows and remaining work.
