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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

/**
 * Counts the application's rules in its {@link MeterRegistry}, see {@link RuleMetrics}.
 *
 * <p>Opt-in: {@code rulii.metrics.enabled=true}. The registry is the application's own bean, which Spring Boot
 * Actuator provides; without one the application does not start, since what was asked for cannot be done. What is
 * counted: {@code rulii.metrics.rules} (default {@code true}), {@code rulii.metrics.ruleTimes} (default
 * {@code false}) and {@code rulii.metrics.maxNames} (default 1000). An application that defines a {@link RuleMetrics}
 * bean of its own keeps it.</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
@AutoConfiguration
@ConditionalOnClass(name = MetricsConfig.METER_REGISTRY)
@ConditionalOnProperty(name = MetricsConfig.ENABLED_PROPERTY, havingValue = "true")
public class MetricsConfig {

    /**
     * The property that turns the metrics on; off when unset.
     */
    public static final String ENABLED_PROPERTY = "rulii.metrics.enabled";

    /**
     * Micrometer's registry class, by name: micrometer-core does not come with this module.
     */
    static final String METER_REGISTRY = "io.micrometer.core.instrument.MeterRegistry";

    public MetricsConfig() {
        super();
    }

    /**
     * The running metrics, stopped with the application context. Never lazy: nobody asks for the bean, so with
     * {@code spring.main.lazy-initialization=true} it would not be made.
     *
     * @param meterRegistry where the meters go.
     * @param rules         whether single rules and the rows of decision tables are counted.
     * @param ruleTimes     whether single rules are timed.
     * @param maxNames      how many names each kind of meter keeps.
     * @return the running metrics.
     */
    @Bean(destroyMethod = "close")
    @Lazy(false)
    @ConditionalOnMissingBean(RuleMetrics.class)
    public RuleMetrics ruleMetrics(MeterRegistry meterRegistry,
                                   @Value("${rulii.metrics.rules:true}") boolean rules,
                                   @Value("${rulii.metrics.ruleTimes:false}") boolean ruleTimes,
                                   @Value("${rulii.metrics.maxNames:" + RuleMetricsBuilder.DEFAULT_MAX_NAMES + "}") int maxNames) {
        return RuleMetrics.builder().with(meterRegistry).rules(rules).ruleTimes(ruleTimes).maxNames(maxNames).start();
    }
}
