package com.agency.crm;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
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
    }

    @Test
    void consultationLinkIsSingleUseAndNotesAreEncrypted() {
        long doctorId = jdbc.sql("""
                with account as (
                    insert into users (tenant_id, name, email, phone, password_hash, role_id)
                    select tenant_id, 'Synthetic doctor', 'integration-doctor@example.test', '6000000024', :hash, id
                    from roles where code = 'DOCTOR' returning tenant_id, id
                )
                insert into doctors (tenant_id, user_id, name, registration_no, is_verified, consultation_fee, payout_percent)
                select tenant_id, id, 'Synthetic doctor', 'TEST-INTEGRATION', true, 400, 50 from account returning id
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
