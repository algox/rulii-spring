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

/**
 * The entry point of {@link RuleMetrics#builder()}: name the registry the meters go to.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleMetricsBuilderBuilder {

    private static final RuleMetricsBuilderBuilder instance = new RuleMetricsBuilderBuilder();

    private RuleMetricsBuilderBuilder() {
        super();
    }

    /**
     * @return the single instance.
     */
    public static RuleMetricsBuilderBuilder getInstance() {
        return instance;
    }

    /**
     * @param meterRegistry where the meters go; must not be null.
     * @return a builder.
     */
    public RuleMetricsBuilder with(MeterRegistry meterRegistry) {
        return new RuleMetricsBuilder(meterRegistry);
    }
}
