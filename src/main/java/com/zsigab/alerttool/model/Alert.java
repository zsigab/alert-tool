package com.zsigab.alerttool.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

/**
 * A row of the table {@code alert}. A fetcher makes a new alert from a source item. The ingest
 * service then sets the source, the alert type and the fetch time, and saves it. The location is
 * null if the source gives no point. Country codes are ISO 3166-1 alpha-3. Region codes come from
 * the source.
 */
@Entity
@Table(name = "alert")
public class Alert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    @Column(name = "alert_type", nullable = false)
    private String alertType;

    @Column(name = "external_id", nullable = false)
    private String externalId;

    @Column(nullable = false)
    private String title;

    private String summary;

    private String link;

    @Enumerated(EnumType.STRING)
    private Severity severity;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(columnDefinition = "geography(Point,4326)")
    private Point location;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "country_codes", nullable = false, columnDefinition = "text[]")
    private List<String> countryCodes = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "region_codes", nullable = false, columnDefinition = "text[]")
    private List<String> regionCodes = new ArrayList<>();

    protected Alert() {
    }

    /** Makes a new alert from a source item. Null code lists become empty lists. */
    public Alert(String externalId, String title, String summary, String link, Severity severity,
                 Instant publishedAt, Double latitude, Double longitude,
                 List<String> countryCodes, List<String> regionCodes) {
        this.externalId = externalId;
        this.title = title;
        this.summary = summary;
        this.link = link;
        this.severity = severity;
        this.publishedAt = publishedAt;
        this.location = GeoPoints.of(latitude, longitude);
        this.countryCodes = countryCodes == null ? new ArrayList<>() : new ArrayList<>(countryCodes);
        this.regionCodes = regionCodes == null ? new ArrayList<>() : new ArrayList<>(regionCodes);
    }

    /** Sets the fields that the source gives: the source ID, the alert type and the fetch time. */
    public void assignSource(long sourceId, String alertType, Instant fetchedAt) {
        this.sourceId = sourceId;
        this.alertType = alertType;
        this.fetchedAt = fetchedAt;
    }

    public Long getId() {
        return id;
    }

    public Long getSourceId() {
        return sourceId;
    }

    public String getAlertType() {
        return alertType;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getTitle() {
        return title;
    }

    public String getSummary() {
        return summary;
    }

    public String getLink() {
        return link;
    }

    public Severity getSeverity() {
        return severity;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }

    public Point getLocation() {
        return location;
    }

    /** The latitude of the location, or null if the alert has no point. */
    public Double getLatitude() {
        return GeoPoints.latitude(location);
    }

    /** The longitude of the location, or null if the alert has no point. */
    public Double getLongitude() {
        return GeoPoints.longitude(location);
    }

    public List<String> getCountryCodes() {
        return List.copyOf(countryCodes);
    }

    public List<String> getRegionCodes() {
        return List.copyOf(regionCodes);
    }
}
