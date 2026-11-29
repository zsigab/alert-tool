package com.zsigab.alerttool.model;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

/** Makes WGS 84 points (SRID 4326) for the geography columns. X is the longitude, Y is the latitude. */
final class GeoPoints {

    private static final GeometryFactory FACTORY = new GeometryFactory(new PrecisionModel(), 4326);

    private GeoPoints() {
    }

    /** Returns a point, or null if the latitude or the longitude is null. */
    static Point of(Double latitude, Double longitude) {
        if (latitude == null || longitude == null) {
            return null;
        }
        return FACTORY.createPoint(new Coordinate(longitude, latitude));
    }

    static Double latitude(Point point) {
        return point == null ? null : point.getY();
    }

    static Double longitude(Point point) {
        return point == null ? null : point.getX();
    }
}
