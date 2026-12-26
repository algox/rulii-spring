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
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.rulii.context.RuleContext;
import org.rulii.context.RuleContextOptions;
import org.rulii.rule.Rule;
import org.rulii.ruleset.RuleSet;
import org.rulii.spring.config.RuleConfig;
import org.rulii.validation.beans.BeanValidator;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.LazyInitializationBeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.condition.Conditions.condition;

/** The switch, its settings, and that a run is counted once, for as long as the application runs. */
@ExtendWith(OutputCaptureExtension.class)
class MetricsConfigTest {

    private static final String ENABLED = "rulii.metrics.enabled=true";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RuleConfig.class, MetricsConfig.class, MetricsDependencyCheck.class));
    private final ApplicationContextRunner withRegistry = runner.withBean(MeterRegistry.class, SimpleMeterRegistry::new);

    private static Rule rule(String name) {
        return Rule.builder().name(name).given(condition(() -> true)).build();
    }

    private static double passed(MeterRegistry registry, String name) {
        Counter counter = registry.find("rulii.rule.runs").tags("name", name, "outcome", "pass").counter();
        return counter == null ? -1 : counter.count();
    }

    @Test
    void offUnlessAskedFor() {
        withRegistry.run(context -> {
            assertEquals(0, context.getBeansOfType(RuleMetrics.class).size());
            rule("Quiet").run();
            assertEquals(0, context.getBean(MeterRegistry.class).getMeters().size());
        });
    }

    @Test
    void aRunIsCountedOnceWhicheverContextItUses() {
        withRegistry.withPropertyValues(ENABLED).run(context -> {
            MeterRegistry registry = context.getBean(MeterRegistry.class);
            rule("Spring").run(RuleContext.builder().with(context.getBean(RuleContextOptions.class)).build());
            assertEquals(1, passed(registry, "Spring"), "with the application's options and tracer");
            rule("Plain").run();
            assertEquals(1, passed(registry, "Plain"), "with neither");
        });
    }

    @Test
    void stopsWithTheApplication() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        runner.withBean(MeterRegistry.class, () -> registry).withPropertyValues(ENABLED).run(context -> rule("Once").run());
        rule("Once").run();
        assertEquals(1, passed(registry, "Once"));
    }

    @Test
    void theSettings() {
        withRegistry.withPropertyValues(ENABLED, "rulii.metrics.ruleTimes=true", "rulii.metrics.maxNames=1").run(context -> {
            MeterRegistry registry = context.getBean(MeterRegistry.class);
            rule("First").run();
            rule("Second").run();
            assertEquals(1, registry.get("rulii.rule.time").tag("name", "First").timer().count());
            assertEquals(1, passed(registry, "other"));
        });
        withRegistry.withPropertyValues(ENABLED, "rulii.metrics.rules=false").run(context -> {
            MeterRegistry registry = context.getBean(MeterRegistry.class);
            RuleSet.builder().with("Checks").rule(rule("Uncounted")).build().run();
            assertNotNull(registry.find("rulii.ruleset.time").timer());
            assertNull(registry.find("rulii.rule.runs").counter());
        });
    }

    @Test
    void lazyInitializationDoesNotTurnItOff() {
        withRegistry.withPropertyValues(ENABLED).withInitializer(c -> c.addBeanFactoryPostProcessor(new LazyInitializationBeanFactoryPostProcessor())).run(context -> {
            rule("Lazy").run();
            assertEquals(1, passed(context.getBean(MeterRegistry.class), "Lazy"));
        });
    }

    @Test
    void withoutARegistryTheApplicationDoesNotStart() {
        runner.withPropertyValues(ENABLED).run(context -> {
            Throwable cause = context.getStartupFailure();
            while (cause.getCause() != null) cause = cause.getCause();
            assertInstanceOf(NoSuchBeanDefinitionException.class, cause);
            assertTrue(cause.getMessage().contains("MeterRegistry"), cause.getMessage());
        });
    }

    @Test
    void withoutMicrometerItSaysSo(CapturedOutput output) {
        runner.withClassLoader(new FilteredClassLoader("io.micrometer")).withPropertyValues(ENABLED).run(context -> {
            assertNull(context.getStartupFailure());
            assertTrue(output.getAll().contains(MetricsDependencyCheck.MESSAGE), output.getAll());
        });
    }

    @Test
    void withoutMicrometerAndNotAskedForNothingIsSaid(CapturedOutput output) {
        runner.withClassLoader(new FilteredClassLoader("io.micrometer")).run(context -> {
            assertNull(context.getStartupFailure());
            assertFalse(output.getAll().contains("rulii.metrics"), output.getAll());
        });
    }

    @Test
    void theApplicationsOwnIsKept() {
        SimpleMeterRegistry own = new SimpleMeterRegistry();
        RuleMetrics metrics = RuleMetrics.builder().with(own).start();
        withRegistry.withBean(RuleMetrics.class, () -> metrics).withPropertyValues(ENABLED).run(context -> {
            assertSame(metrics, context.getBean(RuleMetrics.class));
            rule("Own").run();
            assertEquals(1, passed(own, "Own"));
        });
        assertFalse(metrics.isRunning(), "closed with the application");
    }

    static class Account {
        @NotNull
        private final String owner;

        Account(String owner) {
            super();
            this.owner = owner;
        }
    }

    /** Predefined constraints skip the engine; the rule behind each is counted all the same. */
    @Test
    void theConstraintsOfABeanAreCounted() {
        withRegistry.withPropertyValues(ENABLED).run(context -> {
            BeanValidator validator = BeanValidator.builder().build();
            assertEquals(0, validator.validate(new Account("Ann")).size());
            assertEquals(1, validator.validate(new Account(null)).size());
            MeterRegistry registry = context.getBean(MeterRegistry.class);
            assertEquals(1, registry.find("rulii.rule.runs").tag("outcome", "pass").counters().stream().mapToDouble(Counter::count).sum());
            assertEquals(1, registry.find("rulii.rule.runs").tag("outcome", "fail").counters().stream().mapToDouble(Counter::count).sum());
        });
    }

    @Test
    void howTheyReadInPrometheus() {
        PrometheusMeterRegistry prometheus = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        runner.withBean(MeterRegistry.class, () -> prometheus).withPropertyValues(ENABLED).run(context -> {
            RuleSet.builder().with("Checks").rule(rule("Adult")).build().run();
            String text = prometheus.scrape();
            assertTrue(text.contains("rulii_rule_runs_total{exception=\"none\",name=\"Adult\",outcome=\"pass\"} 1.0"), text);
            assertTrue(text.contains("rulii_ruleset_time_seconds_count{exception=\"none\",name=\"Checks\",outcome=\"success\"} 1"), text);
        });
    }
}
