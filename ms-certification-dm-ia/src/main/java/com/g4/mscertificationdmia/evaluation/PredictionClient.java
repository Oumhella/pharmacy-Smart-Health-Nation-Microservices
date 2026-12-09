package com.g4.mscertificationdmia.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.mscertificationdmia.config.S2Properties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Calls the researcher's prediction endpoint (option B, spec 4.2 contract):
 * <pre>
 * POST {url}  {"records": [{"id": "r1", "features": {...}}]}
 * 200         {"predictions": [{"id": "r1", "label": "positive", "score": 0.87}]}
 * </pre>
 * Never follows redirects, 10 s per call, response size capped. Errors are reported with safe messages only.
 */
@Component
public class PredictionClient {

    private final HttpClient http;
    private final ObjectMapper mapper;
    private final S2Properties.Prediction props;

    public PredictionClient(ObjectMapper mapper, S2Properties.Evaluation evaluation) {
        this.mapper = mapper;
        this.props = evaluation.prediction();
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofMillis(props.timeoutMs()))
                .build();
    }

    public record Record(String id, Map<String, Object> features) {}

    /** Returns predicted label by record id. Every record of the batch must be answered. */
    public Map<String, String> predict(URI endpoint, String apiKey, List<Record> batch) {
        byte[] body;
        try {
            body = mapper.writeValueAsBytes(Map.of("records", batch.stream()
                    .map(r -> Map.of("id", r.id(), "features", r.features())).toList()));
        } catch (IOException e) {
            throw new EvaluationRunException("The test records could not be serialized.");
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofMillis(props.timeoutMs()))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        if (apiKey != null && !apiKey.isBlank()) request.header("X-Api-Key", apiKey);

        HttpResponse<InputStream> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpTimeoutException e) {
            throw new EvaluationRunException("The prediction endpoint did not answer within "
                    + props.timeoutMs() / 1000 + " s.");
        } catch (IOException e) {
            throw new EvaluationRunException("The prediction endpoint could not be reached.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EvaluationRunException("The evaluation was interrupted.");
        }

        try (InputStream in = response.body()) {
            int status = response.statusCode();
            if (status / 100 == 3) throw new EvaluationRunException("The prediction endpoint answered with a redirect.");
            if (status != 200) throw new EvaluationRunException("The prediction endpoint answered HTTP " + status + ".");
            byte[] bytes = in.readNBytes(props.maxResponseBytes() + 1);
            if (bytes.length > props.maxResponseBytes()) {
                throw new EvaluationRunException("The prediction endpoint response is too large.");
            }
            return parse(bytes, batch);
        } catch (IOException e) {
            throw new EvaluationRunException("The prediction endpoint response could not be read.");
        }
    }

    private Map<String, String> parse(byte[] bytes, List<Record> batch) throws IOException {
        JsonNode root;
        try {
            root = mapper.readTree(bytes);
        } catch (IOException e) {
            throw new EvaluationRunException("The prediction endpoint did not return valid JSON.");
        }
        JsonNode predictions = root == null ? null : root.get("predictions");
        if (predictions == null || !predictions.isArray()) {
            throw new EvaluationRunException("The prediction endpoint response has no 'predictions' array.");
        }
        Map<String, String> byId = new HashMap<>();
        for (JsonNode p : predictions) {
            JsonNode id = p.get("id"), label = p.get("label");
            if (id == null || label == null || label.isNull()) {
                throw new EvaluationRunException("Every prediction needs an id and a label.");
            }
            byId.put(id.asText(), label.asText());
        }
        Map<String, String> ordered = new LinkedHashMap<>();
        for (Record r : batch) {
            String label = byId.get(r.id());
            if (label == null) throw new EvaluationRunException("The prediction endpoint skipped some records.");
            ordered.put(r.id(), label);
        }
        return ordered;
    }
}
