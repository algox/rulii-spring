---
name: new-xml-ruleflow
description: Guide for declaring rulii RuleFlows in Spring XML using the rulii namespace — covers the command grammar (run/bind/when/for-each/scope), async execution, exception handling, custom commands, terse attribute forms, and running flows
user-invocable: true
---

# Declaring RuleFlows in Spring XML

Use this guide when the user wants to define a rulii `RuleFlow` — a pipeline of commands composing Rules, RuleSets, and other RuleFlows — in a Spring XML context file using the `http://www.rulii.org/schema/rulii` namespace. The XML grammar mirrors the `RuleFlow.builder()` DSL, with script expressions substituting the builder's lambdas.

YAML can declare the same things with less to type; for a new project prefer it, `/new-yaml-rules`.

---

## 1. Namespace declaration (required boilerplate)

```xml
<?xml version="1.0" encoding="UTF-8"?>
<beans xmlns="http://www.springframework.org/schema/beans"
       xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
       xmlns:r="http://www.rulii.org/schema/rulii"
       xsi:schemaLocation="
           http://www.springframework.org/schema/beans
           https://www.springframework.org/schema/beans/spring-beans.xsd
           http://www.rulii.org/schema/rulii
           https://www.rulii.org/spring/rulii-spring.xsd">

    <r:scripting defaultLanguage="el"/>

    <!-- ... flows, rules, rulesets go here ... -->

</beans>
```

Load the file via `@RuleScan(xmlLocations = "classpath:rules/flows/")` like any other rulii XML. Flows are ordinary Spring beans: retrievable with `ruleRegistry.getRuleFlow("name")` and enumerable with `getRuleFlows()`.

---

## 2. Flow skeleton — element order matters

```xml
<r:ruleflow name="CheckoutFlow" description="...">
    <r:context ref="..."/>          <!-- optional, must be FIRST -->
    <r:param .../>                  <!-- optional, repeatable -->

    <!-- commands, in execution order -->

    <r:on-exception .../>           <!-- optional: flow-level (global) handler -->
    <r:finalizer .../>              <!-- optional: always runs, even on exit/error -->
    <r:returning .../>              <!-- optional: extracts the flow's return value -->
</r:ruleflow>
```

`<r:param>` uses the same grammar as rulesets: `<r:param name="order" type="com.example.Order" required="false"/>` with an optional `<r:default-value>` child.

---

## 3. The commands

| Element | Purpose |
|---|---|
| `<r:bind>` | Bind a value: literal `value=` (always a String; for a number write a script body, `<r:bind name="sum">0</r:bind>`), `ref=` (copies a Spring bean's contents into the bindings: a `Bindings` bean binding by binding, a `Map` by entry, any other bean by property; nothing is bound under `name`), or a script expression (evaluated per execution) |
| `<r:run>` | Run a Rule / RuleSet / RuleFlow |
| `<r:async-run>` | Run one asynchronously; result bound as a `CompletableFuture` |
| `<r:apply>` | Evaluate a function expression, bind its result via `as=` |
| `<r:execute>` | Execute an action expression (side effect) |
| `<r:when>` | Conditional with `<r:then>` body and optional `<r:otherwise>` body |
| `<r:for-each>` | Iterate a source collection, binding each element |
| `<r:scope>` | Run a body inside a named binding scope |
| `<r:await>` / `<r:await-all>` / `<r:await-any>` | Block on async results |
| `<r:exit/>` | Stop the flow early: the finalizer still runs, `returning` is **not** evaluated and `run()` returns the `RuleContext`. At the top level it must be the last command |
| `<r:command>` | A user-supplied `RuleFlowCommand` bean (see §8) |

Bodies (`then`, `otherwise`, `for-each`, `scope`, `then-run`, `on-exception`) contain the same command grammar — nesting is unlimited.

---

## 4. Run targets — exactly one of three forms

```xml
<r:run bean-ref="pricingRuleSet"/>    <!-- Spring bean, resolved at WIRING time (startup) -->
<r:run name="AgeCheckRule"/>          <!-- RuleRegistry lookup by name at EXECUTION time -->
<r:run class="com.example.TaxRule"/>  <!-- RuleRegistry lookup by rule class at EXECUTION time -->
```

- A decision table is a target like the others: `<r:run bean-ref="memberDiscount" as="discount"/>`, then `#ctx.discount.get('percent')` (2.4, `/new-decision-table`)
- `bean-ref` fails at startup if the bean is missing — safest for fixed wiring
- `name`/`class` defer to the registry each execution — use when the rule set is dynamic
- Bind the result with `as="result"` (optionally `scope="scopeName"`); supply step-scoped **literal** parameters with `<r:with name="x" value="10"/>` children (with-param values are constants — a core `BindingDeclaration` semantic; for computed values `bind` before the run)

---

## 5. Conditionals, loops, scopes

```xml
<r:when condition="#ctx.total >= ${order.minTotal:100}">
    <r:then>
        <r:run name="ApplyDiscountRule"/>
    </r:then>
    <r:otherwise>
        <r:exit/>
    </r:otherwise>
</r:when>

<r:for-each item="n" source="{1, 2, 3}" stop-condition="#ctx.done == true">
    <r:execute>#ctx.sum = #ctx.sum + #ctx.n</r:execute>
</r:for-each>

<r:scope name="tmp">
    <r:bind name="scratch">#ctx.total * 0.1</r:bind>
</r:scope>
```

`condition`, `source`, and `stop-condition` may also be child elements (`<r:condition>`, `<r:source>`, `<r:stop-condition>`) — required when you need a per-expression `language` override. Declaring both forms is a parse error.

---

## 6. Async execution

```xml
<r:bind name="riskLevel" value="unknown"/>            <!-- the continuation below sets this binding -->
<r:async-run bean-ref="ScoreFlow" as="f1"/>
<r:async-run bean-ref="RiskFlow" as="f2">
    <r:then-run result="risk">
        <r:execute>#ctx.riskLevel = #ctx.risk</r:execute>   <!-- continuation, non-blocking -->
    </r:then-run>
</r:async-run>
<r:async-run bean-ref="AuditFlow" as="f3" context-mode="immutable"/>   <!-- reads a snapshot, cannot write -->

<r:await name="f1" timeout="10" unit="seconds"/>
<r:await-all names="f1, f2, f3" timeout="30" unit="seconds"/>
```

- Runs on the Spring-configured `rulii.executorService` pool
- `context-mode`: `shared` (default: the task runs on a fork of the flow's context; it can set bindings the flow already has, and what it binds itself stays private to it) or `immutable` (the task gets an immutable snapshot; any write, including one in its `<r:then-run>` body, fails or is lost)
- `await` **blocks but leaves the future bound** — read the value afterwards with `#ctx.f1.get()`
- A `shared`-mode child runs on a fork of the flow's context: it can set bindings the flow already has, and what it binds itself stays private. Writes to the same existing binding from several concurrent children still race: give each child its own result binding, read results through the future after `await`, or use `immutable`

---

## 7. Exception handling

```xml
<!-- Step-level: attached to run / apply / execute / async-run -->
<r:execute>
    #ctx.risky.call()
    <r:on-exception exception="org.rulii.model.UnrulyException">
        <r:execute>#ctx.recovered = true</r:execute>
    </r:on-exception>
</r:execute>

<!-- Flow-level (global), declared after the commands -->
<r:on-exception exception="java.lang.Exception">
    <r:execute>#ctx.failed = true</r:execute>
</r:on-exception>
```

The caught exception is bound as `ex` inside the handler body (`#ctx.ex.message`). The step handler is checked first, then the global handler. A matched step handler swallows the exception and execution continues with the next command. A matched global handler swallows it too, and from rulii 2.3.0 the flow continues with the next top-level command; a failure inside `<r:when>`, `<r:for-each>` or `<r:scope>` abandons the rest of that container first. Up to 2.2.0 the global handler ended the flow (the finalizer and `returning` still ran). **When the next steps make no sense after a failure, end the handler body with `<r:exit/>`** (the flow then returns its `RuleContext`): nothing fails when it is missing. `exception` defaults to `java.lang.Exception`.

---

## 8. Custom commands (`<r:command>`)

**Leaf command** — a Spring bean implementing `RuleFlowCommand`:

```xml
<r:command ref="publishOrderCommand"/>
```

**Container command** — a bean extending `ContainerCommand` (retry, parallel, …) receives the nested body:

```xml
<r:command ref="retryCommand">
    <r:run name="ChargeCardRule"/>
    <r:execute>#ctx.attempts = #ctx.attempts + 1</r:execute>
</r:command>
```

> **Container beans must be `@Scope("prototype")` when referenced from more than one `<r:command>`.** `setBody()` mutates the bean. Reuse inside one flow fails at startup with exactly this remedy; reuse across two flows is not detected, and both flows silently run the body declared last. Keep per-execution state in the bindings, never in command fields (the instance is shared across executions and threads).

There is also `<r:context ref="..."/>` (first element only) — a `Consumer<RuleContextBuilder>` bean for programmatic context configuration.

---

## 9. Results and observability — the flow-scope rule

**Flow-internal bindings live in the flow's own scope, which is removed after execution.** `bind` results and `as=` bindings are invisible once `run()` returns. Two ways to get data out:

1. **`returning`** — extracts the flow's return value (runs inside the scope, so it sees everything):
   ```xml
   <r:returning>#ctx.total</r:returning>          <!-- or the attribute form: returning="#ctx.total" -->
   ```
   An empty `<r:returning/>` returns the `RuleContext` itself.

2. **Write-through to pre-bound bindings** — `#ctx.x = ...` sets an *existing* caller binding in place:
   ```java
   RuleContext ctx = RuleContext.builder().with(ruleContextOptions).build();
   ctx.getBindings().bind("approved", false);     // pre-bind the observation slot
   flow.run(ctx);
   ctx.getBindings().getValue("approved");        // set by the flow via #ctx.approved = true
   ```

The finalizer always runs — including on `<r:exit/>` and on errors.

---

## 10. Terse attribute forms

Single-expression slots can be attributes instead of child elements (file default language only; both forms together = parse error):

```xml
<r:ruleflow name="SquareFlow" returning="#ctx.sq" finalizer="#ctx.done = true">
    <r:param name="v" type="java.lang.Integer"/>
    <r:apply as="sq">#ctx.v * #ctx.v</r:apply>
</r:ruleflow>
```

Available on `<r:ruleflow>`: `finalizer`, `returning`. On `<r:when>`: `condition`. On `<r:for-each>`: `source`, `stop-condition`.

---

## 11. Environment placeholders

A script expression may contain `${property:default}` placeholders, resolved once at startup with `@Value` semantics (missing key without a default fails startup; `\${...}` escapes). The exception, from 2.3.0, is an expression with `language="jakarta-el"`: there `${...}` is Jakarta EL's own syntax and is never read as a property placeholder (on 2.2.0 it was, and failed at startup; write `#{...}` there).

```xml
<r:when condition="#ctx.total >= ${order.minTotal:100}">
```

---

## 12. Running a flow from Java

```java
@Autowired RuleRegistry ruleRegistry;
@Autowired RuleContextOptions options;      // the auto-configured Spring options

RuleFlow<?> flow = ruleRegistry.getRuleFlow("CheckoutFlow");
RuleContext ctx = RuleContext.builder().with(options).build();
ctx.getBindings().bind("order", order);
Object result = flow.run(ctx);
```

Building the context `.with(options)` is what wires the Spring registry (for `run name=`/`class=` lookups), the Spring executor (for `async-run`), converters, and tracing into the flow.

---

## 13. Full example

```xml
<?xml version="1.0" encoding="UTF-8"?>
<beans xmlns="http://www.springframework.org/schema/beans"
       xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
       xmlns:r="http://www.rulii.org/schema/rulii"
       xsi:schemaLocation="
           http://www.springframework.org/schema/beans
           https://www.springframework.org/schema/beans/spring-beans.xsd
           http://www.rulii.org/schema/rulii
           https://www.rulii.org/spring/rulii-spring.xsd">

    <r:scripting defaultLanguage="el"/>
    <!-- pricingFlow (a RuleFlow) and publishOrderCommand (a RuleFlowCommand bean) are declared elsewhere -->

    <r:rule name="ValidateOrderRule" given="#ctx.order != null" then="#ctx.valid = true"/>

    <r:ruleflow name="CheckoutFlow" description="Validates, prices, and finalizes an order"
                finalizer="#ctx.audited = true" returning="#ctx.status">
        <r:param name="order" type="com.example.Order"/>

        <r:bind name="status" value="pending"/>
        <r:run name="ValidateOrderRule"/>

        <r:when condition="#ctx.valid == true">
            <r:then>
                <r:async-run bean-ref="pricingFlow" as="priceFuture"/>
                <r:await name="priceFuture" timeout="10" unit="seconds"/>
                <r:execute>#ctx.status = 'priced'</r:execute>
                <r:command ref="publishOrderCommand"/>
            </r:then>
            <r:otherwise>
                <r:execute>#ctx.status = 'rejected'</r:execute>
            </r:otherwise>
        </r:when>

        <r:on-exception exception="java.lang.Exception">
            <r:execute>#ctx.status = 'failed'</r:execute>
        </r:on-exception>
    </r:ruleflow>

</beans>
```

---

## Common Mistakes

| Mistake | Fix |
|---------|-----|
| Asserting on `bind`/`as=` results after `flow.run()` | Flow scope is removed after execution — use `returning` or write through to pre-bound bindings with `#ctx.x = ...` |
| Two run targets on one element (`bean-ref` + `name`) | Exactly one of `bean-ref` / `name` / `class` — parse error otherwise |
| Reading an awaited result with `#ctx.f1` | `await` leaves the `CompletableFuture` bound — use `#ctx.f1.get()` |
| `<r:with>` with a computed expression | With-param values are literals (core semantic) — `bind` the computed value before the run instead |
| A singleton `ContainerCommand` bean in two `<r:command>` bodies | `setBody()` mutates the bean — declare it `@Scope("prototype")` |
| `<r:context>` not first | The schema requires it before params/commands |
| Running with `RuleContext.builder().standard()` | `run name=`/`class=` lookups fail (no Spring registry) and `async-run` runs on rulii's default executor instead of `rulii.executorService`. Build with `.with(ruleContextOptions)` |
| Expecting a binding created inside an `async-run` child to reach the flow | A `shared`-mode child runs on a fork: it can set bindings the flow already has, but what it binds itself stays private. Bind the name before the `async-run`, or read the future after `await` |
| Expecting `returning` after `<r:exit/>` | An exited flow returns its `RuleContext`. To return a value, let the flow run to its end (branch with `<r:when>`) instead of exiting |
