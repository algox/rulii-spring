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
import org.rulii.rule.RuleExecutionStatus;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The counters of one rule. All but that of errors are there from its first run, at zero: a rule that never passes
 * shows as one.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class RuleMeters {

    private final MeterRegistry registry;
    private final String name;
    private final Counter pass;
    private final Counter fail;
    private final Counter skipped;
    private final Map<String, Counter> errors = new ConcurrentHashMap<>();

    RuleMeters(MeterRegistry registry, String name) {
        super();
        this.registry = registry;
        this.name = name;
        this.pass = counter("pass", MetricsListener.NONE);
        this.fail = counter("fail", MetricsListener.NONE);
        this.skipped = counter("skipped", MetricsListener.NONE);
    }

    void count(RuleExecutionStatus status) {
        switch (status) {
            case PASS -> pass.increment();
            case FAIL -> fail.increment();
            case SKIPPED -> skipped.increment();
            case ERROR -> { /* counted with its exception, see error(...) */ }
        }
    }

    void error(String exception) {
        errors.computeIfAbsent(exception, key -> counter("error", key)).increment();
    }

    private Counter counter(String outcome, String exception) {
        return Counter.builder(MetricsListener.RULE_RUNS).description("Runs of a rule")
                .tag("name", name).tag("outcome", outcome).tag("exception", exception).register(registry);
    }
}
