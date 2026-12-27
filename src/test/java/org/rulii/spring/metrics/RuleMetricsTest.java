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

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.rulii.bind.Bindings;
import org.rulii.bind.NamedScope;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.HitPolicy;
import org.rulii.decisiontable.NoMatchPolicy;
import org.rulii.model.UnrulyException;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.Severity;
import org.rulii.validation.ValidationException;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.function.Functions.function;
import static org.rulii.validation.rules.Validators.binding;
import static org.rulii.validation.rules.Validators.notNull;

/** What each kind of run counts, by outcome; the limits; and that nothing is left behind. */
class RuleMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private RuleMetrics metrics = RuleMetrics.builder().with(registry).start();

    @AfterEach
    void stop() {
        metrics.close();
    }

    private void restart(RuleMetricsBuilder builder) {
        metrics.close();
        metrics = builder.start();
    }

    private double rule(String name, String outcome, String exception) {
        Counter counter = registry.find("rulii.rule.runs").tags("name", name, "outcome", outcome, "exception", exception).counter();
        return counter == null ? -1 : counter.count();
    }

    private double row(String table, String row) {
        Counter counter = registry.find("rulii.decisiontable.rows").tags("name", table, "row", row).counter();
        return counter == null ? -1 : counter.count();
    }

    private long runs(String kind, String name, String outcome, String exception) {
        Timer timer = registry.find("rulii." + kind + ".time").tags("name", name, "outcome", outcome, "exception", exception).timer();
        return timer == null ? -1 : timer.count();
    }

    private static Rule adult() {
        return Rule.builder().name("Adult").preCondition(condition((Integer age) -> age >= 0)).given(condition((Integer age) -> {
            if (age > 150) throw new IllegalStateException("too old");
            return age >= 18;
        })).build();
    }

    @Test
    void aRuleByOutcome() {
        Rule rule = adult();
        rule.run(age -> 20);
        rule.run(age -> 30);
        assertEquals(2, rule("Adult", "pass", "none"));
        assertEquals(0, rule("Adult", "fail", "none"), "there from the first run, so that one that never happens shows");
        assertEquals(0, rule("Adult", "skipped", "none"));
        rule.run(age -> 10);
        rule.run(age -> -1);
        assertThrows(UnrulyException.class, () -> rule.run(age -> 200));
        assertEquals(1, rule("Adult", "fail", "none"));
        assertEquals(1, rule("Adult", "skipped", "none"));
        assertEquals(1, rule("Adult", "error", "IllegalStateException"), "the class of what went wrong, not of what the engine puts around it");
        assertEquals(5, registry.find("rulii.rule.runs").tag("name", "Adult").counters().stream().mapToDouble(Counter::count).sum(), "each run once");
    }

    @Test
    void aRuleSetByOutcome() {
        RuleSet<?> ruleSet = RuleSet.builder().with("Checks").preCondition(condition((Integer age) -> age != 0)).rule(adult()).build();
        ruleSet.run(age -> 20);
        ruleSet.run(age -> 10);
        ruleSet.run(age -> 0);
        assertThrows(UnrulyException.class, () -> ruleSet.run(age -> 200));
        assertEquals(2, runs("ruleset", "Checks", "success", "none"), "a rule that fails is a result like any other");
        assertEquals(1, runs("ruleset", "Checks", "skipped", "none"));
        assertEquals(1, runs("ruleset", "Checks", "error", "IllegalStateException"));
        assertTrue(registry.get("rulii.ruleset.time").tag("outcome", "success").timer().totalTime(TimeUnit.NANOSECONDS) > 0);
    }

    /** Whether the handler returned a value or threw is not known, so neither success nor error is claimed. */
    @Test
    void anErrorHandlerOfItsOwnTookOver() {
        RuleSet<?> lenient = RuleSet.builder().with("Lenient").rule(adult()).errorHandler(function((Exception ex) -> "none")).build();
        assertEquals("none", lenient.run(age -> 200));
        lenient.run(age -> 20);
        assertEquals(1, runs("ruleset", "Lenient", "handled", "IllegalStateException"));
        assertEquals(1, runs("ruleset", "Lenient", "success", "none"));
        assertEquals(1, rule("Adult", "error", "IllegalStateException"));

        RuleSet<?> strict = RuleSet.builder().with("Strict").rule(adult()).errorHandler(function((Exception ex) -> { throw new IllegalArgumentException("translated"); })).build();
        assertThrows(UnrulyException.class, () -> strict.run(age -> 200));
        assertEquals(1, runs("ruleset", "Strict", "handled", "IllegalStateException"));

        RuleSet<?> early = RuleSet.builder().with("Early").preCondition(condition((Integer age) -> { throw new IllegalStateException(); }))
                .rule(adult()).errorHandler(function((Exception ex) -> "none")).build();
        early.run(age -> 20);
        assertEquals(1, runs("ruleset", "Early", "handled", "IllegalStateException"), "not skipped");
    }

    @Test
    void inputThatIsNotValid() {
        RuleSet<?> ruleSet = RuleSet.builder().with("Signup").validating().rule(notNull(binding("email")).name("EmailGiven").build()).build();
        ruleSet.run(email -> "a@b.c", ruleViolations -> new RuleViolations());
        assertThrows(ValidationException.class, () -> ruleSet.run(email -> null, ruleViolations -> new RuleViolations()));
        assertEquals(1, runs("ruleset", "Signup", "success", "none"));
        assertEquals(1, runs("ruleset", "Signup", "invalid", "none"));
        assertEquals(1, rule("EmailGiven", "fail", "none"), "the violations of a check");

        RuleSet<?> copy = RuleSet.builder().with(ruleSet).name("Copy").build();
        assertThrows(ValidationException.class, () -> copy.run(email -> null, ruleViolations -> new RuleViolations()));
        assertEquals(1, runs("ruleset", "Copy", "invalid", "none"), "a copy validates too, though its definition does not say so");

        Rule asks = Rule.builder().name("Asks").given(condition(() -> true)).then(action((RuleContext ruleContext) -> { ruleSet.run(ruleContext); })).build();
        assertThrows(ValidationException.class, () -> RuleSet.builder().with("Around").rule(asks).build().run(email -> null, ruleViolations -> new RuleViolations()));
        assertEquals(1, runs("ruleset", "Around", "invalid", "none"), "one that passes it on");

        RuleFlow<?> flow = RuleFlow.builder().name("Register").run(ruleSet).build();
        assertThrows(UnrulyException.class, () -> flow.run(email -> null, ruleViolations -> new RuleViolations()));
        assertEquals(1, runs("ruleflow", "Register", "invalid", "none"));
    }

    /** A warning is a violation that does not turn the input down. */
    @Test
    void aWarningIsNoFailure() {
        RuleSet<?> ruleSet = RuleSet.builder().with("Signup").validating()
                .rule(notNull(binding("email")).name("EmailGiven").severity(Severity.WARNING).build()).build();
        ruleSet.run(email -> null, ruleViolations -> new RuleViolations());
        assertEquals(1, runs("ruleset", "Signup", "success", "none"));
        assertEquals(1, rule("EmailGiven", "fail", "none"));
    }

    @Test
    void aFlowAndWhatItRuns() {
        RuleSet<?> ruleSet = RuleSet.builder().with("Inner").rule(adult()).build();
        RuleFlow<?> flow = RuleFlow.builder().name("Outer").run(ruleSet).run(ruleSet).build();
        flow.run(age -> 20);
        assertThrows(UnrulyException.class, () -> flow.run(age -> 200));
        assertEquals(1, runs("ruleflow", "Outer", "success", "none"));
        assertEquals(1, runs("ruleflow", "Outer", "error", "IllegalStateException"));
        assertEquals(2, runs("ruleset", "Inner", "success", "none"));
        double outer = registry.get("rulii.ruleflow.time").tags("outcome", "success").timer().totalTime(TimeUnit.NANOSECONDS);
        double inner = registry.get("rulii.ruleset.time").tags("outcome", "success").timer().totalTime(TimeUnit.NANOSECONDS);
        assertTrue(outer >= inner, "a flow's time holds that of what it runs");
    }

    @Test
    void theWaysOutOfAFlow() {
        Rule rule = adult();
        RuleFlow<?> exits = RuleFlow.builder().name("Exits").run(rule).when(condition(() -> true), then -> then.exit()).run(rule).build();
        exits.run(age -> 20);
        assertEquals(1, runs("ruleflow", "Exits", "success", "none"), "an early exit is no error");
        assertEquals(1, rule("Adult", "pass", "none"));
        RuleFlow<?> goesOn = RuleFlow.builder().name("GoesOn").run(rule).onException(UnrulyException.class, handler -> handler.execute(action(() -> { }))).build();
        goesOn.run(age -> 200);
        assertEquals(1, runs("ruleflow", "GoesOn", "success", "none"), "a handler took care of it");
        assertEquals(1, rule("Adult", "error", "IllegalStateException"));
    }

    /** Cannot be printed: the engine's message for a call that failed ends in an Error of its own. */
    private static class Unprintable {
        @Override
        public String toString() {
            throw new AssertionError("cannot be printed");
        }
    }

    /** An Error in the engine's own frames ends the runs it goes through, and nothing reports it. */
    @Test
    void anErrorThatGoesThroughIsNoSuccess() {
        Rule fails = Rule.builder().name("Fails").given(condition(() -> true))
                .then(action((Unprintable value) -> { throw new IllegalStateException("no"); })).build();
        RuleSet<?> ruleSet = RuleSet.builder().with("Broken").rule(fails).build();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("value", Unprintable.class, new Unprintable());
        assertThrows(AssertionError.class, () -> ruleSet.run(bindings));
        assertEquals(1, runs("ruleset", "Broken", "error", "Error"));
        assertEquals(0, runs("ruleset", "Broken", "success", "none"));
    }

    private static DecisionTable table(HitPolicy policy, NoMatchPolicy noMatch) {
        return DecisionTable.builder().with("Fee").hitPolicy(policy).noMatch(noMatch)
                .input("total", BigDecimal.class).output("fee", BigDecimal.class)
                .rows("""
                        | id    | total      | fee |
                        | small | [0..10)    | 5   |
                        |       | [10..50)   | 3   |
                        | gold  | [100..900) | 0   |
                        """).build();
    }

    @ParameterizedTest
    @CsvSource({"FIRST", "UNIQUE", "COLLECT"})
    void theRowsOfATable(HitPolicy policy) {
        DecisionTable table = table(policy, NoMatchPolicy.EMPTY);
        table.run(total -> new BigDecimal("5"));
        table.run(total -> new BigDecimal("20"));
        table.run(total -> new BigDecimal("21"));
        table.run(total -> new BigDecimal("70"));
        assertEquals(1, row("Fee", "small"));
        assertEquals(2, row("Fee", "2"), "by its number when it has no id");
        assertEquals(0, row("Fee", "gold"), "one that never matches shows");
        assertEquals(1, row("Fee", "none"));
        assertEquals(4, runs("decisiontable", "Fee", "success", "none"));
        assertNull(registry.find("rulii.ruleset.time").meter(), "a table is not a rule set as well");
        assertNull(registry.find("rulii.rule.runs").meter(), "nor a row a rule");
    }

    @Test
    void noMatchAsAnError() {
        assertThrows(UnrulyException.class, () -> table(HitPolicy.FIRST, NoMatchPolicy.ERROR).run(total -> new BigDecimal("70")));
        assertEquals(1, row("Fee", "none"));
        assertEquals(1, runs("decisiontable", "Fee", "error", "DecisionTableException"));
    }

    @Test
    void aRowThatFailsIsNoRule() {
        DecisionTable table = DecisionTable.builder().with("Fee").input("total", BigDecimal.class).output("fee", BigDecimal.class)
                .row(condition((BigDecimal total) -> { throw new IllegalStateException(); }), "1").row("> 5", "2").build();
        assertThrows(UnrulyException.class, () -> table.run(total -> new BigDecimal("9")));
        assertNull(registry.find("rulii.rule.runs").meter());
        assertEquals(0, row("Fee", "none"), "not every row was asked");
        assertEquals(1, registry.get("rulii.decisiontable.time").tag("outcome", "error").timer().count());
    }

    @Test
    void aTableThatIsSkippedHasNoRowNone() {
        DecisionTable table = DecisionTable.builder().with("Fee").preCondition(condition(() -> false))
                .input("total", BigDecimal.class).output("fee", BigDecimal.class).row("> 5", "2").build();
        table.run(total -> new BigDecimal("1"));
        assertEquals(1, runs("decisiontable", "Fee", "skipped", "none"));
        assertEquals(0, row("Fee", "none"));
    }

    @Test
    void anIdThatReadsAsSomethingElse() {
        DecisionTable table = DecisionTable.builder().with("Fee").input("total", BigDecimal.class).output("fee", BigDecimal.class)
                .rowWithId("none", null, "> 5", "2").build();
        table.run(total -> new BigDecimal("9"));
        table.run(total -> new BigDecimal("1"));
        assertEquals(1, row("Fee", "1"));
        assertEquals(1, row("Fee", "none"));
    }

    @Test
    void whatRunsInACellOfATable() {
        Rule rule = adult();
        DecisionTable inner = table(HitPolicy.FIRST, NoMatchPolicy.EMPTY);
        DecisionTable outer = DecisionTable.builder().with("Outer").input("total", BigDecimal.class).output("fee", BigDecimal.class)
                .row(condition((BigDecimal total) -> { rule.run(age -> 20); inner.run(total1 -> total, total2 -> total); return true; }), "1").build();
        assertThrows(UnrulyException.class, () -> outer.run(total -> new BigDecimal("5")), "the inner table does not find its input");
        assertEquals(1, rule("Adult", "pass", "none"), "a rule, though a table is running");
        assertEquals(1, runs("decisiontable", "Fee", "error", "DecisionTableException"));
        assertEquals(1, runs("decisiontable", "Outer", "error", "DecisionTableException"));
        assertEquals(0, row("Outer", "none"));
    }

    @Test
    void aTableBuiltAgainWithOtherRows() {
        table(HitPolicy.FIRST, NoMatchPolicy.EMPTY).run(total -> new BigDecimal("5"));
        DecisionTable.builder().with("Fee").input("total", BigDecimal.class).output("fee", BigDecimal.class)
                .rowWithId("small", null, "< 10", "5").rowWithId("large", null, ">= 10", "1").build().run(total -> new BigDecimal("70"));
        assertEquals(1, row("Fee", "small"));
        assertEquals(1, row("Fee", "large"));
        assertNull(registry.find("rulii.rule.runs").meter());
    }

    @Test
    void rulesAreCountedAndTimedAsAsked() {
        restart(RuleMetrics.builder().with(registry).ruleTimes(true));
        adult().run(age -> 20);
        table(HitPolicy.FIRST, NoMatchPolicy.EMPTY).run(total -> new BigDecimal("20"));
        assertEquals(1, registry.get("rulii.rule.time").tag("name", "Adult").timer().count());
        assertNull(registry.find("rulii.rule.time").tag("name", "Fee_small").timer(), "a row is no rule");
        assertEquals(1, row("Fee", "2"));

        registry.clear();
        restart(RuleMetrics.builder().with(registry).rules(false));
        RuleSet.builder().with("Checks").rule(adult()).build().run(age -> 20);
        table(HitPolicy.FIRST, NoMatchPolicy.EMPTY).run(total -> new BigDecimal("20"));
        assertEquals(List.of("rulii.decisiontable.time", "rulii.ruleset.time"),
                registry.getMeters().stream().map(m -> m.getId().getName()).distinct().sorted().toList());
    }

    @Test
    void namesAreLimitedWithOneWarning() {
        Logger logger = (Logger) LoggerFactory.getLogger(NamedMeters.class);
        ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        logger.addAppender(log);
        try {
            restart(RuleMetrics.builder().with(registry).maxNames(2));
            for (int i = 0; i < 5; i++) Rule.builder().name("Rule" + i).given(condition(() -> true)).build().run();
            Rule.builder().name("Rule0").given(condition(() -> true)).build().run();
        } finally {
            logger.detachAppender(log);
        }
        assertEquals(2, rule("Rule0", "pass", "none"), "one of the first keeps its own");
        assertEquals(3, rule("other", "pass", "none"));
        assertEquals(-1, rule("Rule3", "pass", "none"));
        assertEquals(1, log.list.size(), log.list.toString());
        assertTrue(log.list.get(0).getFormattedMessage().contains("rulii.rule.runs"));

    }

    @Test
    void rowsAndTablesPastTheLimit() {
        Logger logger = (Logger) LoggerFactory.getLogger(MetricsListener.class);
        ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        logger.addAppender(log);
        try {
            restart(RuleMetrics.builder().with(registry).maxNames(2).ruleTimes(true));
            for (int i = 0; i < 2; i++) table(HitPolicy.FIRST, NoMatchPolicy.EMPTY).run(total -> new BigDecimal("200"));
        } finally {
            logger.detachAppender(log);
        }
        assertEquals(2, row("Fee", "other"), "the third row");
        assertEquals(1, log.list.size(), log.list.toString());

        for (String name : List.of("Second", "Third")) {
            DecisionTable.builder().with(name).input("total", BigDecimal.class).output("fee", BigDecimal.class).row("> 5", "1").build().run(total -> new BigDecimal("9"));
        }
        assertEquals(1, runs("decisiontable", "other", "success", "none"));
        assertEquals(-1, row("Third", "1"));
        assertNull(registry.find("rulii.rule.runs").meter(), "its rows are no rules either");
        assertNull(registry.find("rulii.rule.time").meter());
    }

    @Test
    void everyMeterHasTheSameTagsAndNoValues() {
        aRuleByOutcome();
        aFlowAndWhatItRuns();
        noMatchAsAnError();
        registry.getMeters().stream().map(Meter::getId).forEach(id -> {
            List<String> keys = id.getTags().stream().map(t -> t.getKey()).toList();
            assertEquals(id.getName().equals("rulii.decisiontable.rows") ? List.of("name", "row") : List.of("exception", "name", "outcome"), keys, id.toString());
            assertFalse(id.toString().contains("too old"), id.toString());
        });
    }

    @Test
    void manyThreadsAndNothingLeftOnThem() throws Exception {
        metrics.close();
        MetricsListener listener = new MetricsListener(registry, true, true, 100);
        RuleMetrics own = new RuleMetrics(listener, true).start();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            RuleFlow<?> flow = RuleFlow.builder().name("Outer").run(RuleSet.builder().with("Inner").rule(adult()).build()).build();
            List<Future<Boolean>> idle = new ArrayList<>();
            for (int i = 0; i < 400; i++) {
                int years = i % 4 == 0 ? 200 : 20;
                idle.add(pool.submit(() -> {
                    try { flow.run(age -> years); } catch (UnrulyException e) { /* counted */ }
                    return listener.isIdle();
                }));
            }
            for (Future<Boolean> f : idle) assertTrue(f.get(10, TimeUnit.SECONDS), "no stack is left on the thread");
            assertEquals(0, listener.underWay());
        } finally {
            own.close();
            pool.shutdownNow();
        }
        assertEquals(300, runs("ruleflow", "Outer", "success", "none"));
        assertEquals(100, runs("ruleflow", "Outer", "error", "IllegalStateException"));
        assertEquals(300, rule("Adult", "pass", "none"));
        assertEquals(400, registry.get("rulii.rule.time").timer().count());
    }

    @Test
    void workInTheBackgroundIsCounted() throws Exception {
        RuleSet<?> ruleSet = RuleSet.builder().with("Later").rule(adult()).build();
        ruleSet.runAsync(RuleContext.builder().with(age -> 20).build()).get(10, TimeUnit.SECONDS);
        // The result is there a moment before the end is reported.
        for (int i = 0; i < 100 && runs("ruleset", "Later", "success", "none") < 1; i++) Thread.sleep(20);
        assertEquals(1, runs("ruleset", "Later", "success", "none"));
    }

    private static Rule waits(CountDownLatch inside, CountDownLatch goOn) {
        return Rule.builder().name("Waits").given(condition(() -> true)).then(action(() -> {
            inside.countDown();
            try { goOn.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        })).build();
    }

    @Test
    void aRunUnderWayAtTheStartIsLeftOut() throws Exception {
        metrics.close();
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        RuleSet<?> ruleSet = RuleSet.builder().with("Long").rule(waits(inside, goOn)).build();
        Thread thread = new Thread(() -> ruleSet.run());
        thread.start();
        assertTrue(inside.await(10, TimeUnit.SECONDS));
        metrics = RuleMetrics.builder().with(registry).start();
        goOn.countDown();
        thread.join(10_000);
        assertEquals(-1, runs("ruleset", "Long", "success", "none"));
        ruleSet.run();
        assertEquals(1, runs("ruleset", "Long", "success", "none"));
    }

    /** Closing lets go of what a run holds, whichever thread it is on. */
    @Test
    void aRunUnderWayAtTheCloseIsLetGo() throws Exception {
        metrics.close();
        MetricsListener listener = new MetricsListener(registry, true, true, 100);
        RuleMetrics own = new RuleMetrics(listener, true).start();
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        RuleSet<?> ruleSet = RuleSet.builder().with("Long").rule(waits(inside, goOn)).build();
        ExecutorService pool = Executors.newFixedThreadPool(1);
        try {
            Future<?> run = pool.submit(() -> ruleSet.run());
            assertTrue(inside.await(10, TimeUnit.SECONDS));
            assertEquals(1, listener.underWay());
            own.close();
            assertEquals(0, listener.underWay(), "nothing is held once closed");
            goOn.countDown();
            run.get(10, TimeUnit.SECONDS);
            assertTrue(pool.submit(listener::isIdle).get(10, TimeUnit.SECONDS), "nor on the thread it ran on");
        } finally {
            goOn.countDown();
            pool.shutdownNow();
        }
        assertEquals(-1, runs("ruleset", "Long", "success", "none"));
    }

    /** A rule that began before the metrics, inside a rule set that did not, takes nothing off the stack. */
    @Test
    void anEndWithoutAStartIsLeftOut() {
        MetricsListener listener = new MetricsListener(registry, true, true, 100);
        RuleSet<?> ruleSet = RuleSet.builder().with("Around").rule(adult()).build();
        NamedScope scope = new NamedScope("around", Bindings.builder().standard());
        listener.onRuleSetStart(ruleSet, scope);
        listener.onRuleEnd(adult(), new RuleResult(adult(), RuleExecutionStatus.PASS));
        listener.onRuleSetEnd(ruleSet, scope, new RuleSetExecutionStatus());
        assertEquals(1, registry.find("rulii.ruleset.time").tag("name", "Around").timers().stream().mapToLong(Timer::count).sum());
        assertNull(registry.find("rulii.rule.time").meter());
        assertTrue(listener.isIdle());
    }

    @Test
    void nothingIsCountedAfterClose() {
        adult().run(age -> 20);
        assertTrue(metrics.isRunning());
        metrics.close();
        metrics.close();
        assertFalse(metrics.isRunning());
        RuleSet<?> after = RuleSet.builder().with("After").rule(adult()).build();
        after.run(age -> 20);
        RuleFlow.builder().name("After").run(after).build().run(age -> 20);
        assertEquals(-1, runs("ruleset", "After", "success", "none"));
        assertEquals(-1, runs("ruleflow", "After", "success", "none"));
        assertEquals(1, rule("Adult", "pass", "none"));
    }

    @Test
    void whatIsAsked() {
        assertThrows(IllegalArgumentException.class, () -> RuleMetrics.builder().with(null));
        assertThrows(IllegalArgumentException.class, () -> RuleMetrics.builder().with(registry).maxNames(0));
    }
}
