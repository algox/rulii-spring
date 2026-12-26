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
import org.rulii.bind.Binding;
import org.rulii.bind.NamedScope;
import org.rulii.bind.ReservedBindings;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.lib.spring.core.NestedExceptionUtils;
import org.rulii.model.UnrulyException;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.rule.RuleListener;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.RuleFlowListener;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.ruleset.RuleSetListener;
import org.rulii.validation.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Turns the events of runs into meters. What is running on a thread is kept on a stack there, for its time and to know
 * the rows of a decision table from other rules; the stack goes when the last run on the thread ends. A run that was
 * under way when the metrics started has no place on it and is left out.
 *
 * <p>Not a {@code RuliiListener}: rulii-spring puts a bean of that type on the tracer of the application, and each run
 * would be counted twice.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class MetricsListener implements RuleListener, RuleSetListener, RuleFlowListener {

    static final String RULE_SET_TIME = "rulii.ruleset.time";
    static final String TABLE_TIME = "rulii.decisiontable.time";
    static final String FLOW_TIME = "rulii.ruleflow.time";
    static final String RULE_RUNS = "rulii.rule.runs";
    static final String RULE_TIME = "rulii.rule.time";
    static final String ROWS = "rulii.decisiontable.rows";
    static final String NONE = "none";
    /** The exception of a run an Error went through: which one is not known. */
    static final String BROKEN = "Error";

    private static final Logger LOGGER = LoggerFactory.getLogger(MetricsListener.class);

    /** Something that is running: a rule set or flow known by its scope, or a rule. */
    private static final class Running {

        private final Object key;
        /** The table this is a run of; null for anything else. */
        private final DecisionTable table;
        /** Its rows; null when they are not counted, or have no meters of their own past the limit of names. */
        private final RowMeters rows;
        private final long started = System.nanoTime();
        /** Whether something in it ended with an Error, which no event reports. */
        private boolean broken;
        private Exception error;

        private Running(Object key, DecisionTable table, RowMeters rows) {
            super();
            this.key = key;
            this.table = table;
            this.rows = rows;
        }

        /** Whether the rule is a row of the table that is running. */
        private boolean hasRow(Rule rule) {
            if (table == null) return false;
            return rows != null ? rows.row(rule.getName()) != null : rule.getName().startsWith(table.getName() + "_");
        }
    }

    private final boolean countRules;
    private final boolean timeRules;
    private final int maxNames;
    private final MeterRegistry registry;
    private final NamedMeters<RunMeters> ruleSets;
    private final NamedMeters<RunMeters> tables;
    private final NamedMeters<RunMeters> flows;
    private final NamedMeters<RuleMeters> rules;
    private final NamedMeters<Timer> ruleTimes;
    private final Map<String, RowMeters> rows = new ConcurrentHashMap<>();
    private final AtomicBoolean moreRows = new AtomicBoolean();
    /** The stack of a thread, in a holder that close() can empty from another. Classes of the JDK only: what may stay on a pooled thread is an empty holder. */
    private final ThreadLocal<AtomicReference<Deque<Running>>> running = new ThreadLocal<>();
    /** The holders of the threads on which something is running. */
    private final Set<AtomicReference<Deque<Running>>> busy = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    MetricsListener(MeterRegistry registry, boolean countRules, boolean timeRules, int maxNames) {
        super();
        this.registry = registry;
        this.countRules = countRules;
        this.timeRules = timeRules;
        this.maxNames = maxNames;
        this.ruleSets = new NamedMeters<>(RULE_SET_TIME, maxNames, name -> new RunMeters(registry, RULE_SET_TIME, name));
        this.tables = new NamedMeters<>(TABLE_TIME, maxNames, name -> new RunMeters(registry, TABLE_TIME, name));
        this.flows = new NamedMeters<>(FLOW_TIME, maxNames, name -> new RunMeters(registry, FLOW_TIME, name));
        this.rules = new NamedMeters<>(RULE_RUNS, maxNames, name -> new RuleMeters(registry, name));
        this.ruleTimes = new NamedMeters<>(RULE_TIME, maxNames, name -> Timer.builder(RULE_TIME)
                .description("Time of a rule").tag("name", name).register(registry));
    }

    // Rules

    @Override
    public void onRuleStart(Rule rule) {
        if (timeRules && !isRow(rule)) push(new Running(rule, null, null));
    }

    @Override
    public void onRuleError(Rule rule, Exception e) {
        // The time of the table has the error of a row.
        if (countRules && !isRow(rule)) rules.get(rule.getName()).error(exception(e));
    }

    @Override
    public void onRuleEnd(Rule rule, RuleResult result) {
        Running around = peek();

        if (around != null && around.hasRow(rule)) {
            if (result == null) around.broken = true;
            else if (around.rows != null && result.status() == RuleExecutionStatus.PASS) around.rows.row(rule.getName()).increment();
            return;
        }

        if (timeRules) {
            Running run = pop(rule);
            if (run != null) ruleTimes.get(rule.getName()).record(System.nanoTime() - run.started, TimeUnit.NANOSECONDS);
        }

        if (result == null) breaks();
        else if (countRules) rules.get(rule.getName()).count(result.status());
    }

    private boolean isRow(Rule rule) {
        Running around = peek();
        return around != null && around.hasRow(rule);
    }

    // Rule sets and decision tables

    @Override
    public void onRuleSetStart(RuleSet<?> ruleSet, NamedScope ruleSetScope) {
        DecisionTable table = ruleSet instanceof DecisionTable t ? t : null;
        push(new Running(ruleSetScope, table, countRules && table != null ? rows(table) : null));
    }

    @Override
    public void onRuleSetError(RuleSet<?> ruleSet, RuleSetExecutionStatus status, Exception e) {
        Running run = peek();
        if (run != null) run.error = e;
    }

    @Override
    public void onRuleSetEnd(RuleSet<?> ruleSet, NamedScope ruleSetScope, RuleSetExecutionStatus status) {
        Running run = pop(ruleSetScope);
        if (run == null) return;

        long nanos = System.nanoTime() - run.started;
        if (run.rows != null && status.size() == ((DecisionTable) ruleSet).getRows().size() && status.isAllFailOrSkip()) run.rows.noRow();
        RunMeters meters = (ruleSet instanceof DecisionTable ? tables : ruleSets).get(ruleSet.getName());
        Exception thrown = thrown(ruleSetScope);
        if (run.error != null) meters.record(RunMeters.ERROR, exception(run.error), nanos);
        else if (thrown == null && run.broken) meters.record(RunMeters.ERROR, BROKEN, nanos);
        else if (thrown == null) meters.record(status.isPreConditionCheck() ? RunMeters.SUCCESS : RunMeters.SKIPPED, NONE, nanos);
        else if (isInvalid(thrown)) meters.record(RunMeters.INVALID, NONE, nanos);
        else meters.record(RunMeters.HANDLED, exception(thrown), nanos);
        if (thrown == null && run.broken) breaks();
    }

    /**
     * What went wrong in a rule set, which the engine binds in its scope for the error handler; null when nothing did.
     * The event of an error comes from the engine's own handler only, and not for input that is not valid.
     */
    private static Exception thrown(NamedScope ruleSetScope) {
        Binding<Exception> binding = ruleSetScope.getBindings().getBinding(ReservedBindings.EXCEPTION.getName());
        return binding == null ? null : binding.getValue();
    }

    private RowMeters rows(DecisionTable table) {
        RowMeters result = rows.get(table.getName());
        if (result != null && result.areOf(table)) return result;
        String name = tables.get(table.getName()).getName();
        // Past the limit of names, tables have no rows of their own to count.
        if (name.equals(NamedMeters.OTHER)) return null;
        if (table.getRows().size() > maxNames && moreRows.compareAndSet(false, true)) {
            LOGGER.warn("The decision table [{}] has more than {} rows. Those after are counted together as [{}]. "
                    + "See maxNames (rulii.metrics.maxNames).", table.getName(), maxNames, NamedMeters.OTHER);
        }
        result = new RowMeters(registry, name, table, maxNames);
        rows.put(table.getName(), result);
        return result;
    }

    // Rule flows

    @Override
    public void onRuleFlowStart(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
        push(new Running(ruleFlowScope, null, null));
    }

    @Override
    public void onRuleFlowError(RuleFlow<?> ruleFlow, Exception e) {
        Running run = peek();
        if (run != null) run.error = e;
    }

    @Override
    public void onRuleFlowEnd(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
        Running run = pop(ruleFlowScope);
        if (run == null) return;

        long nanos = System.nanoTime() - run.started;
        RunMeters meters = flows.get(ruleFlow.getName());
        if (run.error == null && run.broken) {
            meters.record(RunMeters.ERROR, BROKEN, nanos);
            breaks();
        } else if (run.error == null) meters.record(RunMeters.SUCCESS, NONE, nanos);
        else if (isInvalid(run.error)) meters.record(RunMeters.INVALID, NONE, nanos);
        else meters.record(RunMeters.ERROR, exception(run.error), nanos);
    }

    // What is running on this thread

    private Deque<Running> stack() {
        AtomicReference<Deque<Running>> holder = running.get();
        return holder == null ? null : holder.get();
    }

    private void push(Running run) {
        Deque<Running> stack = stack();

        if (stack == null) {
            stack = new ArrayDeque<>();
            AtomicReference<Deque<Running>> holder = new AtomicReference<>(stack);
            running.set(holder);
            busy.add(holder);
            // Closed in the meantime: nobody else would empty it.
            if (closed) empty(holder);
        }
        stack.push(run);
    }

    private Running peek() {
        Deque<Running> stack = stack();
        return stack == null ? null : stack.peek();
    }

    /** An Error goes through what is running around. */
    private void breaks() {
        Running around = peek();
        if (around != null) around.broken = true;
    }

    /** Lets go of the runs that are under way: their end will not be heard. */
    void close() {
        closed = true;
        busy.forEach(this::empty);
    }

    private void empty(AtomicReference<Deque<Running>> holder) {
        holder.set(null);
        busy.remove(holder);
    }

    /** Takes the run off the stack, with anything above it that did not report its end; null when it is not there. */
    private Running pop(Object key) {
        Deque<Running> stack = stack();
        if (stack == null) return null;
        Running run = stack.peek();
        if (run.key != key && stack.stream().noneMatch(r -> r.key == key)) return null;
        do run = stack.pop(); while (run.key != key);
        if (stack.isEmpty()) {
            busy.remove(running.get());
            running.remove();
        }
        return run;
    }

    /** The class of what went wrong, below the exceptions the engine puts around it. */
    private static String exception(Throwable e) {
        List<Throwable> chain = NestedExceptionUtils.getCauseChain(e);
        Throwable cause = chain.stream().filter(c -> c.getClass() != UnrulyException.class).findFirst().orElse(chain.get(chain.size() - 1));
        String name = cause.getClass().getName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    /** Whether it comes from input that is not valid, as the engine itself decides it. */
    private static boolean isInvalid(Throwable e) {
        List<Throwable> chain = NestedExceptionUtils.getCauseChain(e);
        return chain.get(chain.size() - 1) instanceof ValidationException;
    }

    /** Whether nothing is held for this thread, for the tests. */
    boolean isIdle() {
        return stack() == null;
    }

    /** On how many threads something is under way, for the tests. */
    int underWay() {
        return busy.size();
    }
}
