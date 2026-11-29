package com.zsigab.alerttool.service.ingest.fetcher;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Severity;
import com.zsigab.alerttool.model.SourceKind;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the USGS earthquake GeoJSON feed. The severity comes from the magnitude. */
@Component
public class UsgsFetcher implements SourceFetcher {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Override
    public SourceKind kind() {
        return SourceKind.USGS;
    }

    @Override
    public List<Alert> parse(String body) {
        JsonNode root = mapper.readTree(TextUtil.stripBom(body));
        JsonNode features = root.path("features");
        if (!features.isArray()) {
            throw new IllegalArgumentException("USGS feed has no features array");
        }
        List<Alert> result = new ArrayList<>();
        for (JsonNode feature : features) {
            JsonNode props = feature.path("properties");
            String id = feature.path("id").asString(null);
            String title = props.path("title").asString(null);
            if (id == null || title == null || !props.path("time").isNumber()) {
                continue;
            }
            Double magnitude = props.path("mag").isNumber() ? props.path("mag").doubleValue() : null;
            JsonNode coordinates = feature.path("geometry").path("coordinates");
            Double lon = null;
            Double lat = null;
            if (coordinates.isArray() && coordinates.size() >= 2) {
                lon = coordinates.get(0).doubleValue();
                lat = coordinates.get(1).doubleValue();
            }
            String place = props.path("place").asString(null);
            String summary = place == null ? null : (magnitude == null ? place : "Magnitude " + magnitude + ", " + place);
            result.add(new Alert(id, title, summary, props.path("url").asString(null),
                Severity.fromMagnitude(magnitude),
                Instant.ofEpochMilli(props.path("time").longValue()),
                lat, lon, List.of(), List.of()));
        }
        return result;
    }
}
