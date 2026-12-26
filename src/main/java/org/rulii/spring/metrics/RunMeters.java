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
import io.micrometer.core.instrument.Timer;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * The timers of one rule set, decision table or rule flow: one per outcome and exception class.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class RunMeters {

    static final String SUCCESS = "success";
    static final String SKIPPED = "skipped";
    static final String INVALID = "invalid";
    static final String HANDLED = "handled";
    static final String ERROR = "error";

    private final MeterRegistry registry;
    private final String meter;
    private final String name;
    private final Timer success;
    private final Map<String, Timer> others = new ConcurrentHashMap<>();

    RunMeters(MeterRegistry registry, String meter, String name) {
        super();
        this.registry = registry;
        this.meter = meter;
        this.name = name;
        this.success = timer(SUCCESS, MetricsListener.NONE);
    }

    /** The name the meters carry, which is {@code other} past the limit of names. */
    String getName() {
        return name;
    }

    void record(String outcome, String exception, long nanos) {
        Timer timer = outcome.equals(SUCCESS) ? success
                : others.computeIfAbsent(exception.equals(MetricsListener.NONE) ? outcome : outcome + ' ' + exception, key -> timer(outcome, exception));
        timer.record(nanos, TimeUnit.NANOSECONDS);
    }

    private Timer timer(String outcome, String exception) {
        return Timer.builder(meter).description("Runs and their time")
                .tag("name", name).tag("outcome", outcome).tag("exception", exception).register(registry);
    }
}
