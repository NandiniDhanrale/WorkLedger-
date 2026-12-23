package com.workledger.common.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CsvUtilsTest {

    @Test
    void escapesFormulaInjectionPrefixes() {
        assertThat(CsvUtils.escape("=1+1")).isEqualTo("'=1+1");
        assertThat(CsvUtils.escape("+43")).isEqualTo("'+43");
        assertThat(CsvUtils.escape("-99")).isEqualTo("'-99");
        assertThat(CsvUtils.escape("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(CsvUtils.escape("\t=2")).startsWith("'");
    }

    @Test
    void quotesValuesContainingSeparators() {
        assertThat(CsvUtils.escape("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvUtils.escape("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(CsvUtils.escape("line1\nline2")).isEqualTo("\"line1\nline2\"");
    }

    @Test
    void leavesPlainValuesUntouched() {
        assertThat(CsvUtils.escape("Priya Nair")).isEqualTo("Priya Nair");
        assertThat(CsvUtils.escape("EMP-2001")).isEqualTo("EMP-2001");
        assertThat(CsvUtils.escape(null)).isEqualTo("");
    }

    @Test
    void buildsRows() {
        assertThat(CsvUtils.row("a", "b,c", "=x")).isEqualTo("a,\"b,c\",'=x");
    }
}
