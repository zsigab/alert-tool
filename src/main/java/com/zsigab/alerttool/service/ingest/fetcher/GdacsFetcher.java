package com.zsigab.alerttool.service.ingest.fetcher;

import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Severity;
import com.zsigab.alerttool.model.SourceKind;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.jdom2.Element;
import org.springframework.stereotype.Component;

/**
 * Reads the GDACS RSS feed. Rome reads the RSS part. The GDACS fields (alert level, ISO3 code)
 * and the point (georss:point) come from the foreign markup of the entry.
 */
@Component
public class GdacsFetcher implements SourceFetcher {

    private static final String GDACS_NS = "http://www.gdacs.org";
    private static final String GEORSS_NS = "http://www.georss.org/georss";

    private final Clock clock;

    public GdacsFetcher() {
        this(Clock.systemUTC());
    }

    GdacsFetcher(Clock clock) {
        this.clock = clock;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.GDACS;
    }

    @Override
    public List<Alert> parse(String body) {
        return convert(TextUtil.readFeed(body, "GDACS feed"));
    }

    @Override
    public List<Alert> parse(FeedResponse response) {
        return convert(TextUtil.readFeed(response, "GDACS feed"));
    }

    private List<Alert> convert(SyndFeed feed) {
        List<Alert> result = new ArrayList<>();
        for (SyndEntry entry : feed.getEntries()) {
            String title = TextUtil.blankToNull(entry.getTitle());
            String guid = TextUtil.blankToNull(entry.getUri());
            if (title == null || guid == null) {
                continue;
            }
            Double lat = null;
            Double lon = null;
            String iso3 = null;
            String level = null;
            String episodeId = null;
            for (Element element : entry.getForeignMarkup()) {
                String ns = element.getNamespaceURI();
                String name = element.getName();
                if (GDACS_NS.equals(ns) && "alertlevel".equals(name)) {
                    level = element.getTextTrim();
                } else if (GDACS_NS.equals(ns) && "episodeid".equals(name)) {
                    episodeId = TextUtil.blankToNull(element.getTextTrim());
                } else if (GDACS_NS.equals(ns) && "iso3".equals(name)) {
                    iso3 = TextUtil.blankToNull(element.getTextTrim());
                } else if (GEORSS_NS.equals(ns) && "point".equals(name)) {
                    String[] parts = element.getTextTrim().split("\\s+");
                    if (parts.length == 2) {
                        lat = parseDouble(parts[0]);
                        lon = parseDouble(parts[1]);
                    }
                }
            }
            // The guid is the event. A new episode of the same event can have a higher alert level.
            // The episode ID in the external ID makes each episode a new alert.
            String externalId = episodeId == null ? guid : guid + ":" + episodeId;
            if (lat == null || lon == null) {
                lat = null;
                lon = null;
            }
            java.util.Date date = entry.getPublishedDate() != null ? entry.getPublishedDate() : entry.getUpdatedDate();
            String summary = entry.getDescription() == null ? null : TextUtil.plainText(entry.getDescription().getValue());
            result.add(new Alert(externalId, title, summary, TextUtil.blankToNull(entry.getLink()),
                Severity.fromGdacsLevel(level),
                date == null ? clock.instant() : date.toInstant(),
                lat, lon,
                iso3 == null ? List.of() : List.of(iso3), List.of()));
        }
        return result;
    }

    private static Double parseDouble(String text) {
        try {
            return Double.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
