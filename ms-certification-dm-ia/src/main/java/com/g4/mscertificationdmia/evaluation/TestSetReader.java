package com.g4.mscertificationdmia.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.mscertificationdmia.domain.TestSet;
import com.g4.mscertificationdmia.storage.StorageService;
import com.g4.mscertificationdmia.storage.StorageService.Bucket;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads a sealed test set for the evaluation runner only (never exposed by any endpoint, spec 10.3).
 * The stored object is checked against its SHA-256 before being parsed.
 *
 * Supported formats for automated evaluation:
 *  - CSV with a header row: an {@code id} column, a {@code label} column (expected class) and feature columns;
 *  - JSON array of {@code {"id": "...", "label": "...", "features": {...}}}.
 * Subgroup attributes (sex, age band, region...) are ordinary feature columns named in the test set metadata.
 */
@Component
public class TestSetReader {

    public record Row(String id, String label, Map<String, Object> features) {}

    private final StorageService storage;
    private final ObjectMapper mapper;

    public TestSetReader(StorageService storage, ObjectMapper mapper) {
        this.storage = storage;
        this.mapper = mapper;
    }

    public List<Row> read(TestSet testSet) {
        try (InputStream in = storage.openVerified(Bucket.TEST_SETS, testSet.getStorageKey(), testSet.getSha256())) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) text = text.substring(1);     // UTF-8 byte order mark
            text = text.stripLeading();
            if (text.startsWith("PK")) {
                throw new EvaluationRunException("ZIP test sets cannot be evaluated automatically; use a CSV or JSON test set.");
            }
            return text.startsWith("[") ? parseJson(text) : parseCsv(text);
        } catch (IOException e) {
            throw new EvaluationRunException("The test set could not be read.");
        }
    }

    List<Row> parseJson(String text) throws IOException {
        JsonNode root = mapper.readTree(text);
        if (!root.isArray()) throw new EvaluationRunException("The JSON test set must be an array of records.");
        List<Row> rows = new ArrayList<>();
        for (JsonNode node : root) {
            String id = text(node, "id");
            String label = text(node, "label");
            if (id == null || label == null) throw new EvaluationRunException("Every test record needs an id and a label.");
            Map<String, Object> features = new LinkedHashMap<>();
            JsonNode f = node.get("features");
            if (f != null && f.isObject()) {
                f.properties().forEach(e -> features.put(e.getKey(), mapper.convertValue(e.getValue(), Object.class)));
            }
            rows.add(new Row(id, label, features));
        }
        return rows;
    }

    static List<Row> parseCsv(String text) throws IOException {
        try (BufferedReader reader = new BufferedReader(new java.io.StringReader(text))) {
            String headerLine = reader.readLine();
            if (headerLine == null) throw new EvaluationRunException("The CSV test set is empty.");
            List<String> header = splitCsvLine(headerLine).stream().map(String::trim).toList();
            int idIdx = header.indexOf("id");
            int labelIdx = header.indexOf("label");
            if (idIdx < 0 || labelIdx < 0) {
                throw new EvaluationRunException("The CSV test set needs an 'id' and a 'label' column.");
            }
            List<Row> rows = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                List<String> cells = splitCsvLine(line);
                if (cells.size() != header.size()) {
                    throw new EvaluationRunException("Malformed CSV test set: wrong number of columns.");
                }
                Map<String, Object> features = new LinkedHashMap<>();
                for (int i = 0; i < header.size(); i++) {
                    if (i == idIdx || i == labelIdx) continue;
                    features.put(header.get(i), typed(cells.get(i).trim()));
                }
                rows.add(new Row(cells.get(idIdx).trim(), cells.get(labelIdx).trim(), features));
            }
            return rows;
        }
    }

    /** RFC 4180 line split: commas, quoted fields with doubled quotes. */
    static List<String> splitCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else if (ch == '"') quoted = false;
                else cur.append(ch);
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                cells.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        cells.add(cur.toString());
        return cells;
    }

    private static Object typed(String value) {
        if (value.isEmpty()) return null;
        try {
            if (value.matches("-?\\d+")) return Long.parseLong(value);
            if (value.matches("-?\\d*\\.\\d+([eE][-+]?\\d+)?")) return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            // keep it as text
        }
        return value;
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }
}
