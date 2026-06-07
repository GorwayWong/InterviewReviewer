package com.gorway.interreview.question;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class VectorSqlTest {

    private final VectorSql vectorSql = new VectorSql();

    @Test
    void formatsPgvectorLiteral() {
        String literal = vectorSql.toVectorLiteral(List.of(0.1, -0.25, 1.0));

        assertThat(literal).isEqualTo("[0.1,-0.25,1]");
    }

    @Test
    void rejectsEmptyVector() {
        assertThatThrownBy(() -> vectorSql.toVectorLiteral(List.of()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("must not be empty");
    }
}
