package com.zsigab.alerttool.service.ingest.fetcher;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Severity;
import com.zsigab.alerttool.model.SourceKind;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the NWS active alerts API (GeoJSON). All alerts are for the US, so the country code is
 * USA. The region codes are the UGC zone codes, then the state
 * codes (US- and the first two letters of the UGC code, no duplicates). For a marine zone the
 * two letters are the marine area, for example US-PZ. The alert has an area, not a point, so the
 * location is empty.
 */
@Component
public class NwsFetcher implements SourceFetcher {

    static final String COUNTRY = "USA";
    /** Prefix of the state codes in the region codes, for example US-TX. */
    static final String STATE_PREFIX = "US-";

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final Clock clock;

    public NwsFetcher() {
        this(Clock.systemUTC());
    }

    NwsFetcher(Clock clock) {
        this.clock = clock;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.NWS;
    }

    @Override
    public List<Alert> parse(String body) {
        JsonNode root = mapper.readTree(TextUtil.stripBom(body));
        JsonNode features = root.path("features");
        if (!features.isArray()) {
            throw new IllegalArgumentException("NWS feed has no features array");
        }
        List<Alert> result = new ArrayList<>();
        for (JsonNode feature : features) {
            JsonNode props = feature.path("properties");
            String id = props.path("id").asString(null);
            if (id == null) {
                id = feature.path("id").asString(null);
            }
            String title = TextUtil.blankToNull(props.path("headline").asString(null));
            if (title == null) {
                title = TextUtil.blankToNull(props.path("event").asString(null));
            }
            if (id == null || title == null) {
                continue;
            }
            List<String> regions = new ArrayList<>();
            Set<String> states = new LinkedHashSet<>();
            for (JsonNode code : props.path("geocode").path("UGC")) {
                String ugc = code.asString();
                regions.add(ugc);
                if (ugc.length() >= 2) {
                    states.add(STATE_PREFIX + ugc.substring(0, 2).toUpperCase(Locale.ROOT));
                }
            }
            regions.addAll(states);
            Instant published = parseTime(props.path("sent").asString(null));
            if (published == null) {
                published = parseTime(props.path("effective").asString(null));
            }
            String link = props.path("@id").asString(null);
            result.add(new Alert(id, title,
                TextUtil.plainText(props.path("description").asString(null)),
                link == null ? feature.path("id").asString(null) : link,
                Severity.fromNws(props.path("severity").asString(null)),
                published == null ? clock.instant() : published,
                null, null, List.of(COUNTRY), regions));
        }
        return result;
    }

    private static Instant parseTime(String text) {
        if (text == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
