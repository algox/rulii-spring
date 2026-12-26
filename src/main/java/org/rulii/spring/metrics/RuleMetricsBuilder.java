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

import io.micrometer.core.instrument.MeterRegistry;
import org.rulii.lib.spring.util.Assert;

/**
 * Builds and starts {@link RuleMetrics}: where the meters go, and how much is counted.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleMetricsBuilder {

    /** How many names each kind of meter has unless told otherwise: {@value}. */
    public static final int DEFAULT_MAX_NAMES = 1000;

    private final MeterRegistry meterRegistry;
    private boolean rules = true;
    private boolean ruleTimes = false;
    private int maxNames = DEFAULT_MAX_NAMES;

    RuleMetricsBuilder(MeterRegistry meterRegistry) {
        super();
        Assert.notNull(meterRegistry, "meterRegistry cannot be null.");
        this.meterRegistry = meterRegistry;
    }

    /**
     * Whether the runs of single rules and the rows of decision tables are counted. Default: yes.
     *
     * @param rules false to count rule sets, decision tables and rule flows only.
     * @return this builder.
     */
    public RuleMetricsBuilder rules(boolean rules) {
        this.rules = rules;
        return this;
    }

    /**
     * Whether single rules are timed too; the rows of a decision table are not. Default: no, it adds to the cost of
     * every rule.
     *
     * @param ruleTimes true to time them.
     * @return this builder.
     */
    public RuleMetricsBuilder ruleTimes(boolean ruleTimes) {
        this.ruleTimes = ruleTimes;
        return this;
    }

    /**
     * How many different names each kind of meter keeps; further ones are counted together as {@code other}, which is
     * logged once. Default: {@value #DEFAULT_MAX_NAMES}.
     *
     * @param maxNames the number; at least 1.
     * @return this builder.
     */
    public RuleMetricsBuilder maxNames(int maxNames) {
        Assert.isTrue(maxNames > 0, "maxNames must be at least 1.");
        this.maxNames = maxNames;
        return this;
    }

    /**
     * Starts counting.
     *
     * @return the running metrics; close them to stop.
     */
    public RuleMetrics start() {
        return new RuleMetrics(new MetricsListener(meterRegistry, rules, ruleTimes, maxNames), rules || ruleTimes).start();
    }

    @Override
    public String toString() {
        return "RuleMetricsBuilder{rules=" + rules + ", ruleTimes=" + ruleTimes + ", maxNames=" + maxNames + "}";
    }
}
