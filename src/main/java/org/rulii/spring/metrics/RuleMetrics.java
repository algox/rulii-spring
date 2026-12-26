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

import org.rulii.rule.RuleListener;
import org.rulii.ruleflow.RuleFlowListener;
import org.rulii.ruleset.RuleSetListener;
import org.rulii.trace.ContextTracer;

/**
 * Metrics of the rules an application runs, through Micrometer: how often each rule set, decision table, rule flow and
 * rule ran, how it turned out and how long it took, and which rows of a decision table matched.
 *
 * <pre>{@code
 * try (RuleMetrics metrics = RuleMetrics.builder().with(meterRegistry).start()) {
 *     ... run rules ...
 * }
 * }</pre>
 *
 * <p>With Spring Boot, {@code rulii.metrics.enabled=true} starts it with the application's {@code MeterRegistry}.
 *
 * <table>
 *   <caption>The meters. A tag that says nothing is {@code none}.</caption>
 *   <tr><th>Name</th><th>What</th><th>Tags</th></tr>
 *   <tr><td>{@code rulii.ruleset.time}</td><td>runs and time of a rule set</td><td>{@code name}, {@code outcome}, {@code exception}</td></tr>
 *   <tr><td>{@code rulii.decisiontable.time}</td><td>the same of a decision table</td><td>the same</td></tr>
 *   <tr><td>{@code rulii.ruleflow.time}</td><td>the same of a rule flow</td><td>the same</td></tr>
 *   <tr><td>{@code rulii.rule.runs}</td><td>runs of a rule</td><td>{@code name}, {@code outcome} (pass, fail, skipped, error), {@code exception}</td></tr>
 *   <tr><td>{@code rulii.decisiontable.rows}</td><td>how often a row matched, {@code none} for no row at all</td><td>{@code name}, {@code row} (its id, else its number)</td></tr>
 *   <tr><td>{@code rulii.rule.time}</td><td>time of a rule (not of a row), only when asked for</td><td>{@code name}</td></tr>
 * </table>
 *
 * <p>The outcome of a run is {@code success}; {@code skipped} when the pre-condition of a rule set said no;
 * {@code invalid} when what it was given did not pass validation; {@code handled} when something went wrong and an error
 * handler the application gave the rule set took over, whether it returned a value or threw; or {@code error}. The
 * exception's class comes with the last two. Names are all that is recorded, with that class: no value, input or
 * message.
 *
 * <p>Things to know:
 * <ul>
 *   <li>It hears every run in the JVM, through a {@link ContextTracer#addGlobalListener global listener}, whichever
 *       context, tracer or thread the run uses. Two of them each count every run.</li>
 *   <li>Times are inclusive: that of a flow holds those of the rule sets it runs.</li>
 *   <li>A run refused because an input is missing does not start, and is not counted.</li>
 *   <li>Past {@link RuleMetricsBuilder#maxNames(int) a number of names}, further ones are counted together as
 *       {@code other}, so what is kept stays bounded when names are made up at run time. The limit comes before the
 *       filters of the registry: a name they deny takes a place too.</li>
 *   <li>Meters are looked up once. After {@code MeterRegistry.clear()} or {@code remove(...)}, start new metrics.</li>
 * </ul>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleMetrics implements AutoCloseable {

    private final MetricsListener listener;
    private final boolean hearsRules;
    private boolean running;

    RuleMetrics(MetricsListener listener, boolean hearsRules) {
        super();
        this.listener = listener;
        this.hearsRules = hearsRules;
    }

    /**
     * Starts building metrics: name the registry with {@code with(...)}.
     *
     * @return the builder's entry point.
     */
    public static RuleMetricsBuilderBuilder builder() {
        return RuleMetricsBuilderBuilder.getInstance();
    }

    synchronized RuleMetrics start() {
        ContextTracer.addGlobalListener((RuleSetListener) listener);
        ContextTracer.addGlobalListener((RuleFlowListener) listener);
        if (hearsRules) ContextTracer.addGlobalListener((RuleListener) listener);
        running = true;
        return this;
    }

    /**
     * Whether it is counting.
     *
     * @return true until closed.
     */
    public synchronized boolean isRunning() {
        return running;
    }

    /** Stops counting. What was counted stays in the registry. */
    @Override
    public synchronized void close() {
        if (!running) return;
        running = false;
        ContextTracer.removeGlobalListener((RuleListener) listener);
        ContextTracer.removeGlobalListener((RuleSetListener) listener);
        ContextTracer.removeGlobalListener((RuleFlowListener) listener);
        listener.close();
    }

    @Override
    public String toString() {
        return "RuleMetrics{running=" + isRunning() + "}";
    }
}
