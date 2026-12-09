package ma.smarthealth.g5.discharge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
@ConfigurationProperties(prefix = "discharge")
public class DischargeProperties {

    private G4Properties g4 = new G4Properties();
    private BillingProperties billing = new BillingProperties();
    private KafkaProperties kafka = new KafkaProperties();

    public G4Properties getG4() {
        return g4;
    }

    public void setG4(G4Properties g4) {
        this.g4 = g4;
    }

    public BillingProperties getBilling() {
        return billing;
    }

    public void setBilling(BillingProperties billing) {
        this.billing = billing;
    }

    public KafkaProperties getKafka() {
        return kafka;
    }

    public void setKafka(KafkaProperties kafka) {
        this.kafka = kafka;
    }

    public static class G4Properties {
        private String baseUrl = "http://localhost:8012";
        private boolean useLocalAdapter = true;
        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 5000;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public boolean isUseLocalAdapter() {
            return useLocalAdapter;
        }

        public void setUseLocalAdapter(boolean useLocalAdapter) {
            this.useLocalAdapter = useLocalAdapter;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }
    }

    public static class BillingProperties {
        private String currency = "MAD";
        private BigDecimal defaultHospitalDayRate = new BigDecimal("850.00");
        private BigDecimal defaultConsultationRate = new BigDecimal("300.00");
        private BigDecimal defaultProcedureRate = new BigDecimal("450.00");

        public String getCurrency() {
            return currency;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }

        public BigDecimal getDefaultHospitalDayRate() {
            return defaultHospitalDayRate;
        }

        public void setDefaultHospitalDayRate(BigDecimal defaultHospitalDayRate) {
            this.defaultHospitalDayRate = defaultHospitalDayRate;
        }

        public BigDecimal getDefaultConsultationRate() {
            return defaultConsultationRate;
        }

        public void setDefaultConsultationRate(BigDecimal defaultConsultationRate) {
            this.defaultConsultationRate = defaultConsultationRate;
        }

        public BigDecimal getDefaultProcedureRate() {
            return defaultProcedureRate;
        }

        public void setDefaultProcedureRate(BigDecimal defaultProcedureRate) {
            this.defaultProcedureRate = defaultProcedureRate;
        }
    }

    public static class KafkaProperties {
        private boolean enabled = false;
        private String topic = "discharge.dossier.updated";
        private int schemaVersion = 1;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getTopic() {
            return topic;
        }

        public void setTopic(String topic) {
            this.topic = topic;
        }

        public int getSchemaVersion() {
            return schemaVersion;
        }

        public void setSchemaVersion(int schemaVersion) {
            this.schemaVersion = schemaVersion;
        }
    }
}
