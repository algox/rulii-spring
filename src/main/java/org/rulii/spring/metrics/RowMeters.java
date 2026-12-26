/*
 * This software is licensed under the Apache 2 license, quoted below.
 *
 * Copyright (c) 1999-2026, Algorithmx Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.rulii.spring.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.rulii.decisiontable.DecisionRow;
import org.rulii.decisiontable.DecisionTable;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The counters of the rows of one decision table. All of them are there from its first run, at zero: a row that never
 * matches shows as one. Rows past the limit share the counter {@code other}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class RowMeters {

    /** The table they were made for, to know it again quickly; not to keep it. */
    private final WeakReference<DecisionTable> table;
    private final int size;
    private final Map<String, Counter> byRule = new HashMap<>();
    private final Counter none;

    RowMeters(MeterRegistry registry, String name, DecisionTable table, int maxRows) {
        super();
        this.table = new WeakReference<>(table);
        this.size = table.getRows().size();
        List<DecisionRow> rows = table.getRows();
        for (int i = 0; i < rows.size(); i++) {
            DecisionRow row = rows.get(i);
            byRule.put(row.getRuleName(), counter(registry, name, i >= maxRows ? NamedMeters.OTHER : label(row)));
        }
        this.none = counter(registry, name, MetricsListener.NONE);
    }

    /** The row's id, or its number: when it has none, and when its id would read as no row or as the rows past the limit. */
    private static String label(DecisionRow row) {
        String id = row.getId();
        return id == null || id.equals(MetricsListener.NONE) || id.equals(NamedMeters.OTHER) ? String.valueOf(row.getNumber()) : id;
    }

    /** Whether they are the rows of this table: the one they were made for, or another of its name with the same rows. */
    boolean areOf(DecisionTable table) {
        return this.table.refersTo(table)
                || table.getRows().size() == size && table.getRows().stream().allMatch(row -> byRule.containsKey(row.getRuleName()));
    }

    /** The counter of the row that runs as the rule of this name; null when it is no row of the table. */
    Counter row(String ruleName) {
        return byRule.get(ruleName);
    }

    void noRow() {
        none.increment();
    }

    private static Counter counter(MeterRegistry registry, String name, String row) {
        return Counter.builder(MetricsListener.ROWS).description("How often a row of a decision table matched")
                .tag("name", name).tag("row", row).register(registry);
    }
}
