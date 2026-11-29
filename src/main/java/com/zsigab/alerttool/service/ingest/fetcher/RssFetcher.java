package com.zsigab.alerttool.service.ingest.fetcher;

import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.SourceKind;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Reads RSS and Atom feeds with Rome. Used for market, news, and custom RSS sources. */
@Component
public class RssFetcher implements SourceFetcher {

    private final Clock clock;

    public RssFetcher() {
        this(Clock.systemUTC());
    }

    RssFetcher(Clock clock) {
        this.clock = clock;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.RSS;
    }

    @Override
    public List<Alert> parse(String body) {
        return convert(TextUtil.readFeed(body, "Feed"));
    }

    @Override
    public List<Alert> parse(FeedResponse response) {
        return convert(TextUtil.readFeed(response, "Feed"));
    }

    private List<Alert> convert(SyndFeed feed) {
        Instant now = clock.instant();
        List<Alert> result = new ArrayList<>();
        for (SyndEntry entry : feed.getEntries()) {
            String title = TextUtil.blankToNull(entry.getTitle());
            String link = TextUtil.blankToNull(entry.getLink());
            String externalId = TextUtil.blankToNull(entry.getUri());
            if (externalId == null) {
                externalId = link != null ? link : title;
            }
            if (title == null || externalId == null) {
                continue;
            }
            java.util.Date date = entry.getPublishedDate() != null ? entry.getPublishedDate() : entry.getUpdatedDate();
            String summary = entry.getDescription() == null ? null : TextUtil.plainText(entry.getDescription().getValue());
            result.add(new Alert(externalId, title, summary, link, null,
                date == null ? now : date.toInstant(), null, null, List.of(), List.of()));
        }
        return result;
    }
}
