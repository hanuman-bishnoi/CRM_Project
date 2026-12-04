package com.agency.crm;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.FileService;
import com.agency.crm.system.service.StorageService;
import com.agency.crm.telecaller.service.RecordingArchiveService;
import com.agency.crm.workplace.service.CelebrationService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "crm.jobs.enabled=false",
        "crm.bootstrap.admin-email=integration-admin@example.test",
        "crm.bootstrap.admin-phone=6000000020",
        "crm.bootstrap.admin-password=Initial!Integration2",
        "crm.storage.local.root=./target/integration-files"
})
@EnabledIfEnvironmentVariable(named = "CRM_TEST_DB_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WorkflowIntegrationTest {
    private static final String ADMIN = "integration-admin@example.test";
    private static final String INITIAL = "Initial!Integration2";
    private static final String ADMIN_PASSWORD = "Changed!Integration3";
    private static final String STAFF_PASSWORD = "Staff!Integration4";

    @Autowired private TestRestTemplate http;
    @Autowired private JdbcClient jdbc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private FileService files;
    @Autowired private StorageService storage;
    @Autowired private RecordingArchiveService recordingArchive;
    @Autowired private CelebrationService celebrations;
    @Autowired private CrmProperties properties;
    @Autowired private JwtService jwtService;
    @LocalServerPort private int port;

    private Session admin;
    private Session staff;
    private Session outsider;

    @DynamicPropertySource
    static void dependencies(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("CRM_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> env("CRM_TEST_DB_USER", "crm"));
        registry.add("spring.datasource.password", () -> env("CRM_TEST_DB_PASSWORD", "crm"));
        registry.add("spring.data.redis.host", () -> env("CRM_TEST_REDIS_HOST", "localhost"));
        registry.add("spring.data.redis.port", () -> env("CRM_TEST_REDIS_PORT", "6379"));
        registry.add("spring.data.redis.database", () -> env("CRM_TEST_REDIS_DATABASE", "0"));
    }

    @BeforeAll
    void signIn() {
        http.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
        Session initial = login(ADMIN, INITIAL);
        assertThat(request(HttpMethod.POST, "/auth/change-password", initial,
                Map.of("currentPassword", INITIAL, "newPassword", ADMIN_PASSWORD)).getStatusCode().is2xxSuccessful()).isTrue();
        admin = login(ADMIN, ADMIN_PASSWORD);
        staff = createStaff("integration-staff@example.test", "6000000021");
        outsider = createStaff("integration-outsider@example.test", "6000000022");
    }

    @Test
    void chatMessageReachesMemberAndOtherUserCannotReadIt() throws Exception {
        JsonNode room = require(HttpStatus.OK,
                request(HttpMethod.POST, "/chat/rooms/direct/" + staff.id(), admin, null));
        String path = "/chat/rooms/" + room.path("id").asLong() + "/messages";
        assertThat(request(HttpMethod.GET, path, outsider, null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        WebSocket socket = connect(inbox);
        try {
            send(socket, "CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer " + staff.token() + "\n\n");
            assertThat(inbox.poll(5, TimeUnit.SECONDS)).startsWith("CONNECTED");
            send(socket, "SUBSCRIBE\nid:integration-chat\ndestination:/user/queue/chat\n\n");
            // The simple broker processes the subscription asynchronously.
            Thread.sleep(250);

            var message = require(HttpStatus.CREATED, request(HttpMethod.POST, path, admin,
                    Map.of("body", "Synthetic private message", "clientMsgId", "integration-1")));
            assertThat(message.path("body").asText()).isEqualTo("Synthetic private message");
            assertThat(inbox.poll(5, TimeUnit.SECONDS)).startsWith("MESSAGE").contains("Synthetic private message");
            assertThat(require(HttpStatus.OK, request(HttpMethod.GET, path, staff, null)).size()).isEqualTo(1);

            var retried = require(HttpStatus.CREATED, request(HttpMethod.POST, path, admin,
                    Map.of("body", "Synthetic private message", "clientMsgId", "integration-1")));
            assertThat(retried.path("id").asLong()).isEqualTo(message.path("id").asLong());
        } finally {
            socket.abort();
        }
    }

    @Test
    void authenticatedWebSocketClosesWhenItsAccessTokenExpires() throws Exception {
        var claims = jwtService.parse(staff.token(), JwtService.TYPE_ACCESS).orElseThrow();
        var key = Keys.hmacShaKeyFor(properties.getSecurity().getJwt().getSecret().getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .claims(claims)
                .expiration(Date.from(Instant.now().plusSeconds(4)))
                .signWith(key, Jwts.SIG.HS512)
                .compact();
        BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        WebSocket socket = connect(inbox);
        try {
            send(socket, "CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer " + token + "\n\n");
            assertThat(inbox.poll(5, TimeUnit.SECONDS)).startsWith("CONNECTED");
            assertThat(inbox.poll(6, TimeUnit.SECONDS)).isEqualTo("CLOSED 1008 Access token expired");
        } finally {
            socket.abort();
        }
    }

    @Test
    void hrCanToggleDeduplicatedCelebrationAnnouncements() {
        String email = "integration-hr@example.test";
        jdbc.sql("""
                insert into users (tenant_id, name, email, phone, password_hash, role_id)
                select tenant_id, 'Synthetic HR', :email, '6000000035', :hash, id
                from roles where code = 'HR' and deleted_at is null
                """).param("email", email).param("hash", passwordEncoder.encode(STAFF_PASSWORD)).update();
        Session hr = login(email, STAFF_PASSWORD);
        var now = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        long tenantId = jdbc.sql("select id from tenants where code = 'default'").query(Long.class).single();
        long employee = jdbc.sql("""
                insert into employees (tenant_id, user_id, employee_code, first_name, joined_on, date_of_birth)
                values (:tenant, :user, 'INTEGRATION-BIRTHDAY', 'Synthetic birthday', :joined, :birthday)
                returning id
                """).param("tenant", tenantId).param("user", hr.id()).param("joined", now)
                .param("birthday", now.minusYears(35)).query(Long.class).single();
        String settingsPath = "/celebrations/settings/auto-announcement";
        assertThat(request(HttpMethod.PUT, settingsPath, staff, Map.of("enabled", false)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        require(HttpStatus.OK, request(HttpMethod.PUT, settingsPath, hr, Map.of("enabled", false)));
        assertThat(TenantContext.callWith(tenantId, () -> celebrations.notifyToday(now))).isEqualTo(1);
        require(HttpStatus.OK, request(HttpMethod.PUT, settingsPath, hr, Map.of("enabled", true)));
        assertThat(TenantContext.callWith(tenantId, () -> celebrations.notifyToday(now))).isEqualTo(1);
        assertThat(TenantContext.callWith(tenantId, () -> celebrations.notifyToday(now))).isZero();
        assertThat(jdbc.sql("""
                select body from announcements where tenant_id = :tenant and auto_employee_id = :employee
                """).param("tenant", tenantId).param("employee", employee).query(String.class).single())
                .isEqualTo("Happy birthday, Synthetic birthday!");
    }

    @Test
    void prescriptionUploadAndLegacyBackfillProtectFilesAtRest() throws Exception {
        long patient = jdbc.sql("""
                insert into patients (tenant_id, patient_code, name, phone)
                select id, 'INTEGRATION-FILE', 'Synthetic patient', '6000000034' from tenants where code = 'default'
                returning id
                """).query(Long.class).single();
        byte[] original = "%PDF-1.4\nSynthetic prescription fixture\n%%EOF".getBytes(StandardCharsets.US_ASCII);
        HttpHeaders metaHeaders = new HttpHeaders();
        metaHeaders.setContentType(MediaType.APPLICATION_JSON);
        var parts = new LinkedMultiValueMap<String, Object>();
        parts.add("meta", new HttpEntity<>(Map.of("patientId", patient, "doctorNameRaw", "Synthetic doctor",
                "doctorRegNoRaw", "SYNTHETIC", "issuedOn", LocalDate.now().toString()), metaHeaders));
        parts.add("file", new ByteArrayResource(original) {
            @Override
            public String getFilename() {
                return "prescription.pdf";
            }
        });
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(admin.token());
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        var prescription = require(HttpStatus.CREATED, http.exchange("/api/v1/prescriptions",
                HttpMethod.POST, new HttpEntity<>(parts, headers), JsonNode.class));
        long fileId = prescription.path("fileId").asLong();
        var file = jdbc.sql("select tenant_id, storage_key, is_encrypted from file_uploads where id = :id")
                .param("id", fileId).query().singleRow();
        String key = (String) file.get("storage_key");
        assertThat(file.get("is_encrypted")).isEqualTo(true);
        try (var content = storage.read(key)) {
            assertThat(content.readNBytes(7)).isEqualTo("CRMENC1".getBytes(StandardCharsets.US_ASCII));
        }

        // Simulate a file uploaded by the release before encryption.
        storage.replace(new ByteArrayInputStream(original), key);
        jdbc.sql("update file_uploads set is_encrypted = false where id = :id").param("id", fileId).update();
        long tenantId = ((Number) file.get("tenant_id")).longValue();
        assertThat(TenantContext.callWith(tenantId, files::encryptExistingPrescriptions)).isEqualTo(1);
        assertThat(TenantContext.callWith(tenantId, files::encryptExistingPrescriptions)).isZero();

        String path = "/prescriptions/" + prescription.path("id").asLong() + "/file";
        assertThat(request(HttpMethod.GET, path, staff, null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        headers.remove(HttpHeaders.CONTENT_TYPE);
        var downloaded = http.exchange("/api/v1" + path, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
        assertThat(downloaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(downloaded.getBody()).isEqualTo(original);
        try (var content = storage.read(key)) {
            byte[] tampered = content.readAllBytes();
            tampered[tampered.length - 1] ^= 1;
            storage.replace(new ByteArrayInputStream(tampered), key);
        }
        assertThat(request(HttpMethod.GET, path, admin, null).getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void oldRecordingIsArchivedAndPlaybackRetainsTheOriginalAudio() {
        long tenantId = jdbc.sql("select id from tenants where code = 'default'").query(Long.class).single();
        byte[] audio = new byte[2048];
        byte[] header = "RIFF0000WAVE".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, audio, 0, header.length);
        long fileId = TenantContext.callWith(tenantId, () -> files.storeGenerated(audio, "fixture.wav", "wav",
                "audio/wav", FileUpload.Category.RECORDING, "CALL_LOG", null).getId());
        long callId = jdbc.sql("""
                with saved as (insert into call_recordings (tenant_id, file_id, size_bytes, uploaded_at, consent_captured)
                    values (:tenant, :file, :size, now() - interval '91 days', true) returning id)
                insert into call_logs (tenant_id, user_id, started_at, status, recording_id)
                select :tenant, :user, now() - interval '91 days', 'CONNECTED', saved.id from saved returning id
                """).param("tenant", tenantId).param("file", fileId).param("user", admin.id())
                .param("size", audio.length).query(Long.class).single();
        jdbc.sql("update file_uploads set purge_after = current_date - 1 where id = :id")
                .param("id", fileId).update();

        TenantContext.callWith(tenantId, () -> files.purgeExpired(LocalDate.now()));
        assertThat(TenantContext.callWith(tenantId, recordingArchive::archiveDue)).isEqualTo(1);
        assertThat(TenantContext.callWith(tenantId, recordingArchive::archiveDue)).isZero();
        var metadata = TenantContext.callWith(tenantId, () -> files.getMetadata(fileId));
        assertThat(metadata.getArchivedAt()).isNotNull();
        assertThat(metadata.getPurgeAfter()).isNull();

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(admin.token());
        String uri = "/api/v1/calls/" + callId + "/recording";
        var playback = http.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
        assertThat(playback.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(playback.getBody()).isEqualTo(audio);
        assertThat(request(HttpMethod.GET, "/calls/" + callId + "/recording", staff, null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void duplicateCheckDoesNotRevealAnotherUsersLeadDetails() {
        long leadId = jdbc.sql("""
                insert into leads (tenant_id, name, phone, status_id, assigned_to)
                select tenant_id, 'Private lead', '6000000031', id, :owner from lead_statuses
                where is_default order by id limit 1 returning id
                """).param("owner", admin.id()).query(Long.class).single();
        String path = "/leads/check-duplicate?phone=6000000031";
        JsonNode ownCheck = require(HttpStatus.OK, request(HttpMethod.GET, path, admin, null));
        assertThat(ownCheck.path("matches").get(0).path("id").asLong()).isEqualTo(leadId);
        JsonNode scopedCheck = require(HttpStatus.OK, request(HttpMethod.GET, path, staff, null));
        assertThat(scopedCheck.path("duplicate").asBoolean()).isTrue();
        assertThat(scopedCheck.path("matches").size()).isZero();
    }

    @Test
    void leadImportPreviewMatchesCommitAndErrorWorkbook() {
        var parts = new LinkedMultiValueMap<String, Object>();
        parts.add("file", new ByteArrayResource(("Name,Phone,Email\n"
                + "Synthetic imported lead,6000000051,import@example.test\n"
                + "Wrong phone,123,person@example.test\n"
                + "Repeated lead,6000000051,repeat@example.test\n").getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return "leads.csv";
            }
        });
        var headers = new HttpHeaders();
        headers.setBearerAuth(admin.token());
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        var upload = require(HttpStatus.OK, http.exchange("/api/v1/leads/import", HttpMethod.POST,
                new HttpEntity<>(parts, headers), JsonNode.class));
        long id = upload.path("batchId").asLong();
        var mapping = Map.of("batchId", id, "columnMapping", Map.of("Name", "name", "Phone", "phone", "Email", "email"),
                "skipDuplicates", true);
        var preview = require(HttpStatus.OK, request(HttpMethod.POST, "/leads/import/validate", admin, mapping));
        assertThat(preview.path("validRows").asInt()).isEqualTo(1);
        assertThat(preview.path("invalidRows").asInt()).isEqualTo(1);
        assertThat(preview.path("duplicateRows").asInt()).isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from leads where import_batch_id = :id").param("id", id).query(Long.class).single())
                .isZero();
        var result = require(HttpStatus.OK, request(HttpMethod.POST, "/leads/import/process", admin, mapping));
        assertThat(result.path("successRows").asInt()).isEqualTo(1);
        assertThat(result.path("failedRows").asInt()).isEqualTo(1);
        assertThat(result.path("duplicateRows").asInt()).isEqualTo(1);
        assertThat(request(HttpMethod.POST, "/leads/import/process", admin, mapping).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        headers.remove(HttpHeaders.CONTENT_TYPE);
        var report = http.exchange("/api/v1/leads/import/" + id + "/errors.xlsx", HttpMethod.GET,
                new HttpEntity<>(headers), byte[].class);
        assertThat(report.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(report.getBody()).startsWith((byte)'P', (byte)'K');
        var exported = http.exchange("/api/v1/leads/export?format=csv&fields=name,phone&query=Synthetic+imported",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(exported.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exported.getBody()).contains("\"Name\",\"Phone\"");
    }

    @Test
    void duplicateReviewCanKeepBothOrMergeWhileRetainingNotes() {
        long source = jdbc.sql("select id from lead_sources where code = 'MANUAL' and deleted_at is null")
                .query(Long.class).single();
        var base = Map.of("name", "Synthetic duplicate", "phone", "6000000052", "sourceId", source);
        var canonical = require(HttpStatus.CREATED, request(HttpMethod.POST, "/leads", admin, base));
        assertThat(request(HttpMethod.POST, "/leads", admin, base).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        var force = new java.util.HashMap<String, Object>(base);
        force.put("forceCreate", true);
        long kept = require(HttpStatus.CREATED, request(HttpMethod.POST, "/leads", admin, force)).path("id").asLong();
        long canonicalId = canonical.path("id").asLong();
        assertThat(require(HttpStatus.OK, request(HttpMethod.GET, "/leads/duplicates", admin, null)).findValuesAsText("rightId"))
                .doesNotContain(Long.toString(kept));
        require(HttpStatus.CREATED, request(HttpMethod.POST, "/leads/" + kept + "/notes", admin, Map.of("note", "Keep this note")));
        require(HttpStatus.OK, request(HttpMethod.POST, "/leads/duplicates/merge", admin, Map.of("keepId", canonicalId, "otherId", kept)));
        assertThat(jdbc.sql("select merged_into_id from leads where id = :id and deleted_at is not null")
                .param("id", kept).query(Long.class).single()).isEqualTo(canonicalId);
        assertThat(require(HttpStatus.OK, request(HttpMethod.GET, "/leads/" + canonicalId + "/notes", admin, null))
                .findValuesAsText("note")).containsExactly("Keep this note");
        assertThat(request(HttpMethod.POST, "/leads/" + kept + "/restore", admin, null).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void taskActivityAndAttachmentAreScopedToTheTask() {
        var task = require(HttpStatus.CREATED, request(HttpMethod.POST, "/tasks", admin,
                Map.of("title", "Synthetic task attachment", "assignedTo", staff.id())));
        String base = "/tasks/" + task.path("id").asLong();
        byte[] contents = "%PDF-1.4\nSynthetic task file\n%%EOF".getBytes(StandardCharsets.US_ASCII);
        var parts = new LinkedMultiValueMap<String, Object>();
        parts.add("file", new ByteArrayResource(contents) {
            @Override
            public String getFilename() {
                return "task.pdf";
            }
        });
        var headers = new HttpHeaders();
        headers.setBearerAuth(admin.token());
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        var attachment = require(HttpStatus.CREATED, http.exchange("/api/v1" + base + "/attachments",
                HttpMethod.POST, new HttpEntity<>(parts, headers), JsonNode.class));
        String download = base + "/attachments/" + attachment.path("id").asLong() + "/download";
        assertThat(request(HttpMethod.GET, download, outsider, null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(request(HttpMethod.GET, base + "/activity", outsider, null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        headers.remove(HttpHeaders.CONTENT_TYPE);
        headers.setBearerAuth(staff.token());
        var response = http.exchange("/api/v1" + download, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(contents);
        var activity = require(HttpStatus.OK, request(HttpMethod.GET, base + "/activity", staff, null));
        assertThat(activity.path("content").findValuesAsText("description")).contains("Added task attachment");
    }

    @Test
    void patientCanUploadOnceAndFileIsEncrypted() {
        long patient = jdbc.sql("""
                insert into patients (tenant_id, patient_code, name, phone)
                select id, 'INTEGRATION-PUBLIC-RX', 'Synthetic upload patient', '6000000053' from tenants
                where code = 'default' returning id
                """).query(Long.class).single();
        String issuePath = "/prescriptions/patient/" + patient + "/upload-link";
        assertThat(request(HttpMethod.POST, issuePath, staff, null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        String token = require(HttpStatus.OK, request(HttpMethod.POST, issuePath, admin, null)).path("token").asText();
        var parts = new LinkedMultiValueMap<String, Object>();
        parts.add("token", token);
        parts.add("file", new ByteArrayResource("%PDF-1.4\nSynthetic prescription\n%%EOF".getBytes(StandardCharsets.US_ASCII)) {
            @Override
            public String getFilename() {
                return "prescription.pdf";
            }
        });
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        String path = "/api/v1/public/prescription-upload";
        var request = new HttpEntity<>(parts, headers);
        assertThat(http.exchange(path, HttpMethod.POST, request, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(http.exchange(path, HttpMethod.POST, request, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(jdbc.sql("""
                select count(*) from prescriptions r join file_uploads f on f.tenant_id = r.tenant_id and f.id = r.file_id
                where r.patient_id = :patient and r.upload_channel = 'PATIENT' and f.is_encrypted
                """).param("patient", patient).query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    void bulkUserStatusReportsIndividualFailuresWithoutRollingBackSuccessfulRecords() {
        var target = createStaff("integration-bulk-target@example.test", "6000000054");
        String path = "/users/bulk/status";
        var result = require(HttpStatus.OK, request(HttpMethod.PATCH, path, admin,
                Map.of("ids", java.util.List.of(admin.id(), target.id(), target.id()), "status", "INACTIVE")));
        assertThat(result.path("succeeded").size()).isEqualTo(1);
        assertThat(result.path("succeeded").get(0).asLong()).isEqualTo(target.id());
        assertThat(result.path("failed").get(0).path("code").asText()).isEqualTo("SELF_DEACTIVATION");
        assertThat(jdbc.sql("select status from users where id = :id").param("id", target.id()).query(String.class).single())
                .isEqualTo("INACTIVE");
    }

    @Test
    void scriptRevisionKeepsThePreviousBody() {
        String endpoint = "/telecaller/scripts";
        var created = require(HttpStatus.CREATED, request(HttpMethod.POST, endpoint, admin,
                Map.of("title", "Synthetic calling script", "bodyHtml", "<p>Version one</p>", "active", true)));
        String script = endpoint + "/" + created.path("id").asLong();
        require(HttpStatus.OK, request(HttpMethod.PUT, script, admin,
                Map.of("title", "Synthetic calling script", "bodyHtml", "<p>Version two</p>", "active", true)));
        var revisions = require(HttpStatus.OK, request(HttpMethod.GET, script + "/revisions", admin, null));
        assertThat(revisions.findValuesAsText("versionNo")).containsExactly("2", "1");
        assertThat(require(HttpStatus.OK, request(HttpMethod.GET, script + "/revisions/1", admin, null))
                .path("bodyHtml").asText()).isEqualTo("<p>Version one</p>");
    }

    @Test
    void tokenIsRequiredForStompConnect() throws Exception {
        BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        WebSocket socket = connect(inbox);
        try {
            send(socket, "CONNECT\naccept-version:1.2\nhost:localhost\n\n");
            assertThat(inbox.poll(5, TimeUnit.SECONDS)).startsWith("ERROR");
        } finally {
            socket.abort();
        }
    }

    @Test
    void privateSavedReportRequiresOwnerAndScopedReportPermission() {
        JsonNode saved = require(HttpStatus.CREATED, request(HttpMethod.POST, "/reports/saved", admin,
                Map.of("name", "Integration private MIS", "visibility", "PRIVATE")));
        String path = "/reports/saved/" + saved.path("id").asLong();
        assertThat(request(HttpMethod.GET, path, staff, null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        JsonNode run = require(HttpStatus.OK, request(HttpMethod.POST, path + "/run", admin, null));
        assertThat(run.path("snapshot").asBoolean()).isFalse();
        assertThat(run.path("date").asText()).isEqualTo(LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
    }

    @Test
    void assetCanHaveOnlyOneOpenAssignment() {
        long employee = jdbc.sql("""
                insert into employees (tenant_id, user_id, employee_code, first_name, joined_on)
                select tenant_id, id, 'INTEGRATION-EMP', 'Synthetic', current_date from users where id = :id
                returning id
                """).param("id", staff.id()).query(Long.class).single();
        JsonNode category = require(HttpStatus.CREATED, request(HttpMethod.POST, "/assets/categories", admin,
                Map.of("name", "Integration hardware", "active", true)));
        JsonNode asset = require(HttpStatus.CREATED, request(HttpMethod.POST, "/assets", admin,
                Map.of("assetTag", "INTEGRATION-1", "name", "Integration device",
                        "categoryId", category.path("id").asLong())));
        String path = "/assets/" + asset.path("id").asLong() + "/assignments";
        require(HttpStatus.CREATED, request(HttpMethod.POST, path, admin, Map.of("employeeId", employee)));
        assertThat(request(HttpMethod.POST, path, admin, Map.of("employeeId", employee)).getStatusCode().is4xxClientError()).isTrue();
        assertThat(require(HttpStatus.OK, request(HttpMethod.GET, path, admin, null)).size()).isEqualTo(1);
    }

    @Test
    void voiceCallRejectsNonParticipantsAndPersistsDecline() {
        long room = require(HttpStatus.OK, request(HttpMethod.POST, "/chat/rooms/direct/" + staff.id(),
                admin, null)).path("id").asLong();
        var started = require(HttpStatus.CREATED, request(HttpMethod.POST, "/rtc/calls", admin,
                Map.of("roomId", room, "calleeId", staff.id(), "callType", "VOICE")));
        String path = "/rtc/calls/" + started.path("id").asLong();
        assertThat(started.path("status").asText()).isEqualTo("RINGING");
        assertThat(request(HttpMethod.PATCH, path + "/status", outsider,
                Map.of("action", "ACCEPT")).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        var declined = require(HttpStatus.OK, request(HttpMethod.PATCH, path + "/status", staff,
                Map.of("action", "REJECT")));
        assertThat(declined.path("status").asText()).isEqualTo("REJECTED");
        assertThat(require(HttpStatus.OK, request(HttpMethod.GET, path, admin, null))
                .path("endReason").asText()).isEqualTo("DECLINED");
    }

    @Test
    void scheduleH1DispatchRecordsRegisterEntryAndReducesStockOnce() {
        long order = jdbc.sql("""
                with t as (select id from tenants where code = 'default'),
                p as (insert into patients (tenant_id, patient_code, name, phone)
                      select id, 'INTEGRATION-PAT', 'Synthetic patient', '6000000023' from t returning id, tenant_id),
                r as (insert into prescriptions (tenant_id, patient_id, prescription_no, doctor_name_raw,
                      doctor_reg_no_raw, issued_on, valid_till, status, has_schedule_h1)
                      select tenant_id, id, 'INTEGRATION-RX', 'Synthetic prescriber', 'TEST',
                            current_date, current_date + 30, 'APPROVED', true from p returning id, patient_id, tenant_id),
                m as (insert into medicines (tenant_id, sku, brand_name, schedule_type, is_prescription_required)
                      select id, 'INTEGRATION-H1', 'Synthetic medicine', 'SCHEDULE_H1', true from t returning id, tenant_id),
                b as (insert into medicine_batches (tenant_id, medicine_id, batch_no, expiry_date, qty_available,
                      qty_reserved, warehouse_id)
                      select m.tenant_id, m.id, 'TEST-BATCH', current_date + 90, 5, 2, w.id
                      from m join warehouses w on w.tenant_id = m.tenant_id and w.is_default
                      returning id, tenant_id, medicine_id, warehouse_id),
                o as (insert into orders (tenant_id, order_no, patient_id, prescription_id, warehouse_id,
                      status, stock_reserved, requires_prescription)
                      select r.tenant_id, 'INTEGRATION-ORDER', r.patient_id, r.id, b.warehouse_id,
                            'PACKED', true, true from r join b on b.tenant_id = r.tenant_id returning id, tenant_id)
                insert into order_items (tenant_id, order_id, medicine_id, batch_id, medicine_name, batch_no, quantity, unit_price)
                select o.tenant_id, o.id, b.medicine_id, b.id, 'Synthetic medicine', 'TEST-BATCH', 2, 1
                from o join b on o.tenant_id = b.tenant_id returning order_id
                """).query(Long.class).single();
        String path = "/orders/" + order + "/status";
        for (int retry = 0; retry < 2; retry++) {
            assertThat(require(HttpStatus.OK, request(HttpMethod.PATCH, path, admin,
                    Map.of("status", "SHIPPED"))).path("status").asText()).isEqualTo("SHIPPED");
        }
        assertThat(jdbc.sql("select count(*) from controlled_drug_register where order_id = :order")
                .param("order", order).query(Long.class).single()).isEqualTo(1L);
        assertThat(jdbc.sql("select qty_available from medicine_batches where batch_no = 'TEST-BATCH'")
                .query(Integer.class).single()).isEqualTo(3);
        jdbc.sql("update orders set paid_amount = 2 where id = :id").param("id", order).update();
        long orderItem = jdbc.sql("select id from order_items where order_id = :id").param("id", order).query(Long.class).single();
        for (int expected = 4; expected <= 5; expected++) {
            long refundId = require(HttpStatus.CREATED, request(HttpMethod.POST, "/orders/" + order + "/refunds", admin,
                    Map.of("amount", 1, "refundType", "PARTIAL", "reason", "Synthetic return", "reasonCode", "OTHER",
                            "mode", "CASH", "restock", true, "returnLines", java.util.List.of(Map.of("orderItemId", orderItem, "quantity", 1)))))
                    .path("id").asLong();
            require(HttpStatus.OK, request(HttpMethod.PATCH, "/refunds/" + refundId + "/approve", admin, null));
            require(HttpStatus.OK, request(HttpMethod.PATCH, "/refunds/" + refundId + "/process", admin, null));
            assertThat(jdbc.sql("select qty_available from medicine_batches where batch_no = 'TEST-BATCH'")
                    .query(Integer.class).single()).isEqualTo(expected);
        }
    }

    @Test
    void consultationLinkIsSingleUseAndNotesAreEncrypted() {
        long doctorId = jdbc.sql("""
                with account as (
                    insert into users (tenant_id, name, email, phone, password_hash, role_id)
                    select tenant_id, 'Synthetic doctor', 'integration-doctor@example.test', '6000000024', :hash, id
                    from roles where code = 'DOCTOR' returning tenant_id, id
                )
                insert into doctors (tenant_id, user_id, name, registration_no, is_verified, can_e_prescribe,
                    consultation_fee, payout_percent)
                select tenant_id, id, 'Synthetic doctor', 'TEST-INTEGRATION', true, true, 400, 50 from account returning id
                """).param("hash", passwordEncoder.encode(STAFF_PASSWORD)).query(Long.class).single();
        Session doctor = login("integration-doctor@example.test", STAFF_PASSWORD);
        long patient = jdbc.sql("""
                insert into patients (tenant_id, patient_code, name, phone)
                select id, 'INTEGRATION-CONSULT', 'Synthetic consult patient', '6000000025' from tenants
                where code = 'default' returning id
                """).query(Long.class).single();
        var local = java.time.ZonedDateTime.now(ZoneId.of("Asia/Kolkata")).plusMinutes(3).withSecond(0).withNano(0);
        if (local.toLocalTime().isAfter(java.time.LocalTime.of(23, 50))) {
            local = local.toLocalDate().plusDays(1).atStartOfDay(local.getZone());
        }
        require(HttpStatus.CREATED, request(HttpMethod.POST, "/teleconsultations/doctors/" + doctorId + "/availability",
                doctor, Map.of("specificDate", local.toLocalDate().toString(), "startTime", local.toLocalTime().toString(),
                        "endTime", local.toLocalTime().plusMinutes(5).toString(), "slotMinutes", 5, "consultMode", "VIDEO")));
        var booking = Map.of("doctorId", doctorId, "patientId", patient, "consultMode", "VIDEO",
                "scheduledAt", local.toOffsetDateTime().toString());
        JsonNode appointment = require(HttpStatus.CREATED, request(HttpMethod.POST, "/teleconsultations", admin, booking));
        assertThat(request(HttpMethod.POST, "/teleconsultations", admin, booking).getStatusCode().is4xxClientError()).isTrue();
        String path = "/teleconsultations/" + appointment.path("id").asLong();
        require(HttpStatus.OK, request(HttpMethod.PATCH, path + "/status", admin, Map.of("action", "CONFIRM")));
        var link = require(HttpStatus.OK, request(HttpMethod.POST, path + "/join-link", admin, null));
        var oneTime = Map.of("token", link.path("token").asText());
        String join = "/public/teleconsultation/join";
        var guest = require(HttpStatus.OK, request(HttpMethod.POST, join, null, oneTime));
        assertThat(request(HttpMethod.POST, join, null, oneTime).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        require(HttpStatus.OK, request(HttpMethod.PATCH, path + "/status", doctor, Map.of("action", "START")));
        Session guestSession = new Session(0, guest.path("sessionToken").asText());
        assertThat(request(HttpMethod.POST, path + "/signals", doctor,
                Map.of("kind", "OFFER", "data", Map.of("sdp", "synthetic"))).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        var queue = require(HttpStatus.OK, request(HttpMethod.POST, "/public/teleconsultation/signals/poll", guestSession, null));
        assertThat(queue.get(0).path("kind").asText()).isEqualTo("OFFER");
        require(HttpStatus.OK, request(HttpMethod.PUT, path + "/notes", doctor,
                Map.of("chiefComplaint", "Synthetic note", "lock", true)));
        assertThat(jdbc.sql("select chief_complaint_enc from consultation_notes where appointment_id = :id")
                .param("id", appointment.path("id").asLong()).query(String.class).single()).startsWith("enc:v1:");
        assertThat(request(HttpMethod.GET, path + "/notes", admin, null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        var prescription = Map.of("patientId", patient, "doctorId", doctorId, "source", "E_PRESCRIPTION",
                "issuedOn", LocalDate.now().toString(), "items", java.util.List.of(Map.of("medicineNameRaw", "Synthetic")));
        assertThat(request(HttpMethod.POST, "/prescriptions", admin, prescription).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        var created = require(HttpStatus.CREATED, request(HttpMethod.POST, "/prescriptions", doctor, prescription));
        assertThat(created.path("doctorId").asLong()).isEqualTo(doctorId);
        assertThat(request(HttpMethod.GET, "/patients/" + patient + "/conditions", doctor, null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        var visible = require(HttpStatus.OK, request(HttpMethod.GET, "/prescriptions?status=UPLOADED", doctor, null));
        assertThat(visible.path("content").size()).isEqualTo(1);
        assertThat(visible.path("content").get(0).path("id").asLong()).isEqualTo(created.path("id").asLong());
        long unrelatedPatient = jdbc.sql("""
                insert into patients (tenant_id, patient_code, name, phone)
                select id, 'INTEGRATION-OTHER-CLINIC', 'Synthetic unrelated patient', '6000000039' from tenants
                where code = 'default' returning id
                """).query(Long.class).single();
        assertThat(request(HttpMethod.GET, "/patients/" + unrelatedPatient + "/conditions", doctor, null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(request(HttpMethod.GET, "/prescriptions/patient/" + unrelatedPatient, doctor, null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private WebSocket connect(BlockingQueue<String> inbox) {
        return HttpClient.newHttpClient().newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws/websocket"), new WebSocket.Listener() {
                    private final StringBuilder frame = new StringBuilder();

                    @Override
                    public java.util.concurrent.CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
                        frame.append(data);
                        if (last) {
                            if (!frame.toString().isBlank()) {
                                inbox.add(frame.toString());
                            }
                            frame.setLength(0);
                        }
                        socket.request(1);
                        return null;
                    }

                    @Override
                    public java.util.concurrent.CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
                        inbox.add("CLOSED " + code + " " + reason);
                        return null;
                    }
                }).join();
    }

    private void send(WebSocket socket, String frame) {
        socket.sendText(frame + "\u0000", true).join();
    }

    private Session createStaff(String email, String phone) {
        jdbc.sql("""
                insert into users (tenant_id, name, email, phone, password_hash, role_id)
                select tenant_id, 'Synthetic staff', :email, :phone, :hash, id
                from roles where code = 'TEAM_LEADER' and deleted_at is null
                """).param("email", email).param("phone", phone)
                .param("hash", passwordEncoder.encode(STAFF_PASSWORD)).update();
        return login(email, STAFF_PASSWORD);
    }

    private Session login(String email, String password) {
        JsonNode body = require(HttpStatus.OK, request(HttpMethod.POST, "/auth/login", null,
                Map.of("identifier", email, "password", password)));
        return new Session(body.path("userId").asLong(), body.path("accessToken").asText());
    }

    private ResponseEntity<JsonNode> request(HttpMethod method, String path, Session caller, Object body) {
        HttpHeaders headers = new HttpHeaders();
        if (caller != null) {
            headers.setBearerAuth(caller.token());
        }
        return http.exchange("/api/v1" + path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private JsonNode require(HttpStatus expected, ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).as("response error code %s",
                response.getBody() == null ? "" : response.getBody().path("code").asText()).isEqualTo(expected);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    private static String env(String key, String fallback) {
        return System.getenv().getOrDefault(key, fallback);
    }

    private record Session(long id, String token) {}
}
