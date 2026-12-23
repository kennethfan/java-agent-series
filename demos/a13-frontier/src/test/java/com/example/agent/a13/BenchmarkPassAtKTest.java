package com.example.agent.a13;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BenchmarkPassAtKTest {

    @Test
    void catalogContainsThreeDistinctBenchmarksWithRequiredFields() {
        List<BenchmarkCatalog.BenchmarkCard> cards = BenchmarkCatalog.ALL;
        assertEquals(3, cards.size());
        assertEquals(Set.of("swe-bench-verified", "tau-bench", "webarena"),
                new HashSet<>(cards.stream().map(BenchmarkCatalog.BenchmarkCard::id).toList()));
        assertEquals("tau-bench", BenchmarkCatalog.byId("tau-bench").orElseThrow().id());
        assertFalse(BenchmarkCatalog.byId("missing").isPresent());
        assertFalse(BenchmarkCatalog.byId(null).isPresent());
        assertTrue(BenchmarkCatalog.byId("webarena").orElseThrow().primaryMetric().contains("成功率"));
        assertThrows(IllegalArgumentException.class, () -> new BenchmarkCatalog.BenchmarkCard(
                "", "n", "d", "u", "m", "w", "l"));
        assertThrows(UnsupportedOperationException.class,
                () -> BenchmarkCatalog.ALL.add(BenchmarkCatalog.TAU_BENCH));
    }

    @Test
    void passAtKEstimatorMatchesCombinatorialFormulaAndRejectsInvalidInputs() {
        assertEquals(0.3, PassAtK.estimate(10, 3, 1), 1e-9);
        double expected = 1.0 - (7.0 / 10.0) * (6.0 / 9.0);
        assertEquals(expected, PassAtK.estimate(10, 3, 2), 1e-9);
        assertEquals(0.0, PassAtK.estimate(10, 0, 3), 1e-9);
        assertEquals(1.0, PassAtK.estimate(10, 10, 3), 1e-9);
        assertEquals(1.0, PassAtK.estimate(5, 4, 2), 1e-9);
        assertEquals(0.5, PassAtK.estimate(2, 1, 1), 1e-9);
        assertTrue(PassAtK.estimate(10, 3, 2) > PassAtK.estimate(10, 3, 1));
        assertThrows(IllegalArgumentException.class, () -> PassAtK.estimate(0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> PassAtK.estimate(5, 6, 1));
        assertThrows(IllegalArgumentException.class, () -> PassAtK.estimate(5, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> PassAtK.estimate(5, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> PassAtK.estimate(5, 1, 6));
    }
}
