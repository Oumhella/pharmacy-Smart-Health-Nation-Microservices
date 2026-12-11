package ma.healthnation.pharmacy.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("pharmacy.integration")
public record PharmacyIntegrationSettings(String apiToken) {
    public String apiTokenOrEmpty() {
        return apiToken == null ? "" : apiToken;
    }
}
