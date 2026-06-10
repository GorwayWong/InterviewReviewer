package com.gorway.interreview.question;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * pgvector 字面量转换工具。
 *
 * <p>JDBC 参数需要以 {@code [0.1,0.2,...]::vector} 的形式传给数据库，
 * 这里负责把 Java List 转成稳定的小数字符串。</p>
 */
@Component
public class VectorSql {

    /**
     * 将向量转成 pgvector 可解析的字面量。
     */
    public String toVectorLiteral(List<Double> vector) {
        if (vector == null || vector.isEmpty()) {
            throw new IllegalArgumentException("Vector must not be empty");
        }
        return vector.stream()
            .map(value -> BigDecimal.valueOf(value).stripTrailingZeros().toPlainString())
            .collect(Collectors.joining(",", "[", "]"));
    }
}
