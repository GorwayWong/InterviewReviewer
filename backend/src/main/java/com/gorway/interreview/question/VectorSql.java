package com.gorway.interreview.question;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class VectorSql {

    public String toVectorLiteral(List<Double> vector) {
        if (vector == null || vector.isEmpty()) {
            throw new IllegalArgumentException("Vector must not be empty");
        }
        return vector.stream()
            .map(value -> BigDecimal.valueOf(value).stripTrailingZeros().toPlainString())
            .collect(Collectors.joining(",", "[", "]"));
    }
}
