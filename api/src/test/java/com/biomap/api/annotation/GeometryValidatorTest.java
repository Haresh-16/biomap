package com.biomap.api.annotation;

import com.biomap.api.common.ApiException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GeometryValidatorTest {
    @Test
    void acceptsValidMapGeometry() {
        assertThatCode(() -> GeometryValidator.validate(Annotation.Kind.MAP,
                Map.of("type", "Point", "coordinates", List.of(80.27, 13.08)))).doesNotThrowAnyException();
        assertThatCode(() -> GeometryValidator.validate(Annotation.Kind.MAP, Map.of("type", "Polygon", "coordinates",
                List.of(List.of(List.of(0.0, 0.0), List.of(1.0, 0.0), List.of(1.0, 1.0), List.of(0.0, 0.0))))))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsProjectedCoordinatesAndOpenRings() {
        assertThatThrownBy(() -> GeometryValidator.validate(Annotation.Kind.MAP,
                Map.of("type", "Point", "coordinates", List.of(8935000.0, 1460000.0)))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> GeometryValidator.validate(Annotation.Kind.MAP, Map.of("type", "Polygon", "coordinates",
                List.of(List.of(List.of(0.0, 0.0), List.of(1.0, 0.0), List.of(1.0, 1.0), List.of(0.5, 0.5))))))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void modelAnnotationsNeedXyz() {
        assertThatCode(() -> GeometryValidator.validate(Annotation.Kind.MODEL,
                Map.of("type", "Point", "coordinates", List.of(12.5, -3.0, 40.2)))).doesNotThrowAnyException();
        assertThatThrownBy(() -> GeometryValidator.validate(Annotation.Kind.MODEL,
                Map.of("type", "Point", "coordinates", List.of(1.0, 2.0)))).isInstanceOf(ApiException.class);
    }
}
