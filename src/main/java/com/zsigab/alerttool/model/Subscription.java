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
import java.util.Locale;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

/**
 * A row of the table {@code subscription}. {@code sourceId} is set only for a custom RSS
 * subscription. Country and region codes are saved in upper case. Keywords are saved in lower case.
 * The constructor checks the location fields.
 */
@Entity
@Table(name = "subscription")
public class Subscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(nullable = false)
    private String name;

    @Column(name = "alert_type", nullable = false)
    private String alertType;

    @Column(name = "source_id")
    private Long sourceId;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> keywords = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "min_severity")
    private Severity minSeverity;

    @Enumerated(EnumType.STRING)
    @Column(name = "location_mode", nullable = false)
    private LocationMode locationMode = LocationMode.NONE;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "country_codes", nullable = false, columnDefinition = "text[]")
    private List<String> countryCodes = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "region_codes", nullable = false, columnDefinition = "text[]")
    private List<String> regionCodes = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(columnDefinition = "geography(Point,4326)")
    private Point center;

    @Column(name = "radius_km")
    private Double radiusKm;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Subscription() {
    }

    /**
     * Makes a new subscription. Throws {@link IllegalArgumentException} for an {@code AREA}
     * subscription without codes, or a {@code RADIUS} subscription without a valid center or a
     * positive radius.
     */
    public Subscription(long userId, String name, String alertType, Long sourceId, List<String> keywords,
                        Severity minSeverity, LocationMode locationMode, List<String> countryCodes,
                        List<String> regionCodes, Double centerLatitude, Double centerLongitude,
                        Double radiusKm, boolean enabled, Instant createdAt) {
        this.userId = userId;
        this.name = name;
        this.alertType = alertType;
        this.sourceId = sourceId;
        this.keywords = normalize(keywords, false);
        this.minSeverity = minSeverity;
        this.locationMode = locationMode == null ? LocationMode.NONE : locationMode;
        this.countryCodes = normalize(countryCodes, true);
        this.regionCodes = normalize(regionCodes, true);
        this.radiusKm = radiusKm;
        this.enabled = enabled;
        this.createdAt = createdAt;
        if (this.locationMode == LocationMode.RADIUS) {
            if (centerLatitude == null || centerLongitude == null || radiusKm == null) {
                throw new IllegalArgumentException("A radius subscription needs a center and a radius.");
            }
            if (radiusKm <= 0) {
                throw new IllegalArgumentException("The radius must be more than 0.");
            }
            if (centerLatitude < -90 || centerLatitude > 90 || centerLongitude < -180 || centerLongitude > 180) {
                throw new IllegalArgumentException("The center is not a valid point.");
            }
        }
        if (this.locationMode == LocationMode.AREA && this.countryCodes.isEmpty() && this.regionCodes.isEmpty()) {
            throw new IllegalArgumentException("An area subscription needs a country code or a region code.");
        }
        this.center = GeoPoints.of(centerLatitude, centerLongitude);
    }

    private static List<String> normalize(List<String> values, boolean upper) {
        if (values == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(values.stream()
            .filter(v -> v != null && !v.isBlank())
            .map(v -> upper ? v.trim().toUpperCase(Locale.ROOT) : v.trim().toLowerCase(Locale.ROOT))
            .distinct()
            .toList());
    }

    public Long getId() {
        return id;
    }

    public long getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getAlertType() {
        return alertType;
    }

    public Long getSourceId() {
        return sourceId;
    }

    public List<String> getKeywords() {
        return List.copyOf(keywords);
    }

    public Severity getMinSeverity() {
        return minSeverity;
    }

    public LocationMode getLocationMode() {
        return locationMode;
    }

    public List<String> getCountryCodes() {
        return List.copyOf(countryCodes);
    }

    public List<String> getRegionCodes() {
        return List.copyOf(regionCodes);
    }

    public Point getCenter() {
        return center;
    }

    public Double getCenterLatitude() {
        return GeoPoints.latitude(center);
    }

    public Double getCenterLongitude() {
        return GeoPoints.longitude(center);
    }

    public Double getRadiusKm() {
        return radiusKm;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
