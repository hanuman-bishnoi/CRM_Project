package com.agency.crm.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** Typed binding for everything under {@code crm.*} in application.yml. */
@ConfigurationProperties(prefix = "crm")
@Getter
@Setter
public class CrmProperties {

    private Tenant tenant = new Tenant();
    private Security security = new Security();
    private Crypto crypto = new Crypto();
    private Storage storage = new Storage();
    private Rtc rtc = new Rtc();
    private Jobs jobs = new Jobs();
    private Retention retention = new Retention();
    private Invoice invoice = new Invoice();

    @Getter
    @Setter
    public static class Tenant {
        private String defaultCode = "default";
        private String headerName = "X-Tenant";
        private boolean resolveFromSubdomain = false;
        private String baseDomain = "crm.local";
    }

    @Getter
    @Setter
    public static class Security {
        private Jwt jwt = new Jwt();
        private Login login = new Login();
        private RateLimit rateLimit = new RateLimit();
        private Cors cors = new Cors();
        private Cookie cookie = new Cookie();

        @Getter
        @Setter
        public static class Jwt {
            private String issuer = "agency-crm";
            private String secret;
            private int accessTokenMinutes = 15;
            private int refreshTokenDays = 7;
        }

        @Getter
        @Setter
        public static class Login {
            private int maxFailedAttempts = 5;
            private int lockMinutes = 15;
        }

        @Getter
        @Setter
        public static class RateLimit {
            private int loginPer15min = 20;
            private int apiPerMinute = 300;
        }

        @Getter
        @Setter
        public static class Cors {
            private List<String> allowedOrigins = List.of("http://localhost:5173");
        }

        @Getter
        @Setter
        public static class Cookie {
            private String refreshName = "crm_rt";
            private boolean secure = false;
            private String sameSite = "Lax";
            private String domain = "";
        }
    }

    @Getter
    @Setter
    public static class Crypto {
        /** Base64 encoded 32-byte key for AES-256-GCM column encryption. */
        private String aesKey;
    }

    @Getter
    @Setter
    public static class Storage {
        private String provider = "local";
        private Local local = new Local();
        private MaxSizeMb maxSizeMb = new MaxSizeMb();
        private List<String> allowedExtensions = List.of();

        @Getter
        @Setter
        public static class Local {
            private String root = "./data/crm-files";
        }

        @Getter
        @Setter
        public static class MaxSizeMb {
            private int defaultSize = 10;
            private int recording = 25;
            private int document = 10;
            private int image = 5;

            /** Maps {@code crm.storage.max-size-mb.default}. */
            public int getDefault() {
                return defaultSize;
            }

            public void setDefault(int value) {
                this.defaultSize = value;
            }
        }
    }

    @Getter
    @Setter
    public static class Rtc {
        private List<String> stunUrls = List.of();
        private List<String> turnUrls = List.of();
        private String turnStaticSecret = "";
        private long credentialTtlSeconds = 3600;
    }

    @Getter
    @Setter
    public static class Jobs {
        private int refillLeadDays = 3;
        private String misSnapshotCron = "0 15 23 * * *";
        private String refillTaskCron = "0 0 7 * * *";
        private String expiryAlertCron = "0 30 7 * * *";
        private String celebrationCron = "0 0 9 * * *";
        private String cleanupCron = "0 0 2 * * *";
    }

    @Getter
    @Setter
    public static class Retention {
        private int chatDays = 365;
        private int recordingDays = 90;
        private int auditDays = 1825;
    }

    @Getter
    @Setter
    public static class Invoice {
        private String prefix = "INV";
        private String placeOfSupplyStateCode = "27";
    }
}
