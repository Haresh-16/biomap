package com.biomap.api.annotation;

import com.biomap.api.common.ApiException;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Structural checks so bad GeoJSON is a 400 here, not a PostGIS error in the trigger. */
final class GeometryValidator {
    private static final Set<String> MAP_TYPES = Set.of("Point", "LineString", "Polygon", "MultiPoint", "MultiPolygon");
    private static final int MAX_VERTICES = 10_000;

    private GeometryValidator() {}

    static void validate(Annotation.Kind kind, Map<String, Object> geometry) {
        if (geometry == null) throw ApiException.badRequest("geometry is required");
        Object type = geometry.get("type");
        Object coords = geometry.get("coordinates");
        if (!(type instanceof String t) || !(coords instanceof List<?> c)) {
            throw ApiException.badRequest("geometry needs a type and coordinates");
        }
        if (kind == Annotation.Kind.MODEL) {
            if (!"Point".equals(t) || c.size() != 3 || !c.stream().allMatch(GeometryValidator::finite)) {
                throw ApiException.badRequest("3D annotations must be a Point with [x, y, z]");
            }
            return;
        }
        if (!MAP_TYPES.contains(t)) throw ApiException.badRequest("Unsupported geometry type " + t);
        int[] count = {0};
        walk(c, count);
        switch (t) {
            case "Point" -> requirePosition(c);
            case "LineString" -> { if (c.size() < 2) throw ApiException.badRequest("LineString needs 2+ positions"); }
            case "Polygon" -> c.forEach(ring -> requireRing((List<?>) ring));
            default -> {}
        }
    }

    private static void walk(List<?> node, int[] count) {
        if (!node.isEmpty() && node.get(0) instanceof Number) {
            requirePosition(node);
            if (++count[0] > MAX_VERTICES) throw ApiException.badRequest("Geometry has too many vertices");
            return;
        }
        for (Object child : node) {
            if (!(child instanceof List<?> l)) throw ApiException.badRequest("Malformed coordinates");
            walk(l, count);
        }
    }

    private static void requirePosition(List<?> p) {
        if (p.size() < 2 || p.size() > 3 || !p.stream().allMatch(GeometryValidator::finite)) {
            throw ApiException.badRequest("Positions must be [lon, lat]");
        }
        double lon = ((Number) p.get(0)).doubleValue();
        double lat = ((Number) p.get(1)).doubleValue();
        if (lon < -180 || lon > 180 || lat < -90 || lat > 90) {
            throw ApiException.badRequest("Coordinates must be EPSG:4326 lon/lat");
        }
    }

    private static void requireRing(List<?> ring) {
        if (ring.size() < 4 || !ring.get(0).equals(ring.get(ring.size() - 1))) {
            throw ApiException.badRequest("Polygon rings need 4+ positions and must be closed");
        }
    }

    private static boolean finite(Object o) {
        return o instanceof Number n && Double.isFinite(n.doubleValue());
    }
}
