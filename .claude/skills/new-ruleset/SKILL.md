---
name: new-ruleset
description: Guide for creating a RuleSet in rulii — covers builder API, lifecycle hooks, input params, stop conditions, validating mode, async execution, and Spring @Bean wiring
user-invocable: true
---

# Creating a RuleSet in rulii

Use this guide when the user asks to create, design, or explain a RuleSet.

If the rules look at the same facts and one of them decides (eligibility, routing, approvals, rates), write a decision table
instead, with its rows in a CSV or Markdown file: `/new-decision-table`.

## 1. Minimal RuleSet

```java
RuleSet<?> ruleSet = RuleSet.builder()
        .with("MyRuleSet")
        .rule(Rule.builder().name("Rule1").given(condition((Integer age) -> age >= 18)).build())
        .rule(Rule.builder().name("Rule2").given(condition((String email) -> email.contains("@"))).build())
        .build();

// Run with Bindings
Bindings bindings = Bindings.builder().standard();
bindings.bind(age -> 21);
bindings.bind(email -> "user@example.com");
RuleContext ctx = RuleContext.builder().build(bindings);
ruleSet.run(ctx);

// Or run with inline BindingDeclaration lambdas (parameter name becomes binding name)
ruleSet.run(age -> 21, email -> "user@example.com");
```

---

## 2. Builder API

```
RuleSet.builder()
  .with(name)                     // required; name must match [a-zA-Z$_][a-zA-Z0-9$_]*
  .with(name, description)        // optional description
  .description(...)               // set/override description after .with()
  .category("Pricing").tags("a")  // to find it in the registry
  .param(name, Type.class)        // declare required input (validated before run)
  .param(name, Type.class, false) // optional input
  .param(name, Type.class, defaultValueFunction) // optional with default
  .preCondition(condition)        // skip entire RuleSet if false
  .initializer(action)            // runs before any rule
  .rule(rule)                     // add a Rule or ValidationRule
  .rules(rule1, rule2, ...)       // add multiple at once
  .rule(index, rule)              // insert at position
  .stopCondition(condition)       // halt mid-execution when true
  .finalizer(action)              // runs after the rules, also when a rule throws; not when the preCondition is false
  .resultExtractor(function)      // customize what run() returns
  .errorHandler(function)         // handle any exception thrown during the run (lifecycle steps and rules)
  .validating()                   // shortcut: adds RuleViolations param + throwing finalizer
  .build()
```

---

## 3. Lifecycle execution order

```
preCondition?  →  (false = no initializer, rules or finalizer; the resultExtractor still runs)
initializer?
  for each Rule:
    Rule.run(ctx)
    stopCondition?  →  (true = halt loop)
finalizer?
resultExtractor  →  (returns result to caller)
```

If any lifecycle step throws, the **errorHandler** is invoked instead of propagating directly.

---

## 4. Input Parameters

Declare expected bindings explicitly — the framework validates they exist before running:

```java
RuleSet<?> ruleSet = RuleSet.builder()
        .with("UserValidation")
        .param("name", String.class)               // required
        .param("age", Integer.class)               // required
        .param("email", String.class, false)       // optional, may be absent
        .param("role", String.class,               // optional with computed default
               Functions.function(() -> "GUEST"))
        .rule(...)
        .build();

// Pass values as BindingDeclaration lambdas — no Bindings object needed
ruleSet.run(name -> "Alice", age -> 30, email -> "alice@example.com");
```

---

## 5. Stop Conditions — `RuleSetConditions`

Use built-in stop conditions to control short-circuit behaviour:

```java
import org.rulii.ruleset.RuleSetConditions;

// Stop after first rule fails
.stopCondition(RuleSetConditions.stopWhenOneFails())

// Stop after first rule passes
.stopCondition(RuleSetConditions.stopWhenOnePasses())

// Stop after first fail OR first skip
.stopCondition(RuleSetConditions.stopWhenOneFailsOrSkipped())

// Stop after N passes / fails / skips
.stopCondition(RuleSetConditions.stopOnPassCount(2))
.stopCondition(RuleSetConditions.stopOnFailCount(3))
.stopCondition(RuleSetConditions.stopOnSkipCount(1))
```

---

## 6. Validation RuleSet — `.validating()`

The `.validating()` shortcut is the standard pattern for field-level validation:
- Adds a `ruleViolations` param with a `RuleViolations` default
- Installs a finalizer that throws `ValidationException` if any severe violations exist

```java
RuleSet<?> ruleSet = RuleSet.builder()
        .with("UserValidation")
        .param("name", String.class)
        .param("age", Integer.class)
        .rule(NotNullValidationRule.builder(binding("name")).build())
        .rule(MinValidationRule.builder(binding("age"), 18L).message("Must be 18+").build())
        .validating()
        .build();

try {
    ruleSet.run(name -> null, age -> 15);
} catch (ValidationException e) {
    List<RuleViolation> violations = e.getViolations().getViolations();
}
```

---

## 7. Spring `@Bean` wiring

In a Spring application, define the `RuleSet` as a `@Bean` and wire rules from the `RuleRegistry`:

```java
@Configuration
@RuleScan(scanBasePackages = "com.example.rules")
public class RuleConfig {

    @Bean
    public RuleSet<?> orderValidationRules(RuleRegistry ruleRegistry) {
        return RuleSet.builder()
                .with("orderValidationRules")
                .rule(ruleRegistry.getRule(ConsistentDateRule.class))
                .rule(ruleRegistry.getRule("myOtherRule"))
                .validating()
                .build();
    }
}
```

Inject in a service with `@Qualifier` matching the bean name:

```java
@Autowired
@Qualifier("orderValidationRules")
private RuleSet<?> orderValidationRules;
```

Run it with a context built from the auto-configured options:

```java
// RuleContext.builder().build(bindings), run(bindings) and run(a -> 1) use rulii's standard services
// (no Spring MessageResolver, RuleRegistry, converters, Clock/Locale or listener beans).
@Autowired
private RuleContextOptions ruleContextOptions;   // org.rulii.context.RuleContextOptions

RuleContext ctx = RuleContext.builder().with(ruleContextOptions).bindings(bindings).build();
orderValidationRules.run(ctx);
```

---

## 8. Custom Result Extractor

By default `run()` returns the `RuleSetExecutionStatus` (pass/fail/skip lists). Override to return domain data:

```java
RuleSet<String> ruleSet = RuleSet.builder()
        .with("ClassifyRuleSet")
        .rule(...)
        .resultExtractor(Functions.function(
                (RuleSetExecutionStatus ruleSetStatus) -> ruleSetStatus.getPassed().isEmpty() ? "REJECTED" : "APPROVED"
        ))
        .build();

String decision = ruleSet.run(ctx);
```

---

## 9. Error Handling

Any exception thrown while the rule set runs triggers the error handler: the pre-condition, the initializer, a rule's condition or action, the finalizer. A rule that returns `false` (FAIL) does not. A missing required `param()` does not either: that check throws to the caller before the run starts.

### Default behaviour
- `ValidationException` root cause → rethrown as-is
- Everything else → wrapped in `UnrulyException`

### Custom error handler
```java
.errorHandler(Functions.function((RuleContext ruleContext, RuleSet<?> ruleSet, RuleSetExecutionStatus ruleSetStatus, Exception ex) -> {
    log.error("RuleSet [{}] failed: {}", ruleSet.getName(), ex.getMessage());
    return null;   // swallow; return a value; or rethrow
}))
```

The handler can receive any subset of `(RuleContext, RuleSet<?>, RuleSetExecutionStatus, Exception)`: declare only the ones
you need. Give them the reserved names `ruleContext`, `ruleSet`, `ruleSetStatus`, `ex`, also in stop conditions and result
extractors. Another name is matched by type, which fails with "Multiple matches found" when this RuleSet runs inside another.

---

## 10. Async Execution

```java
// Type the rule set by what run() returns (the status, unless a resultExtractor says otherwise)
RuleSet<RuleSetExecutionStatus> ruleSet = RuleSet.builder().with("MyRuleSet").rule(...).build();

// Fire and forget
CompletableFuture<RuleSetExecutionStatus> future = ruleSet.runAsync(ctx);

// With timeout
CompletableFuture<RuleSetExecutionStatus> timed = ruleSet.runAsync(ctx, 5, TimeUnit.SECONDS);

future.thenAccept(status -> System.out.println("Passed: " + status.getPassed().size()));
```

---

## Common Mistakes

| Mistake | Fix |
|---------|-----|
| Condition returning `false` triggers error handler | It does NOT. A FAIL is a result. An exception does, wherever it is thrown (lifecycle step or a rule's condition/action), checked or unchecked |
| Forgetting `.validating()` when using `ValidationRule` | Without it nothing binds `ruleViolations`: a failing rule throws `UnrulyException` ("RuleViolations not defined…"). If you bind a `RuleViolations` yourself, violations are collected but never thrown |
| Binding your own `RuleViolations` under another name in a `.validating()` set | Name it `ruleViolations` (or bind none): otherwise the set adds its own and the finalizer fails with "Multiple matches found for (RuleViolations ruleViolations)" |
| Passing a `Bindings` object as a single lambda arg | Pass individual `BindingDeclaration` lambdas: `run(age -> 21, name -> "x")` |
| Wrong-type binding for a `ValidationRule` | Type mismatch → SKIP (no violation). Use correct type or the rule silently skips |
| Missing binding for a `ValidationRule` | `NoSuchBindingException` → wrapped in `UnrulyException`. Use `param()` to declare required inputs |
| Multiple `RuleSet` beans without `@Qualifier` | Always use `@Qualifier("beanName")` alongside `@Autowired` when more than one RuleSet bean exists |
