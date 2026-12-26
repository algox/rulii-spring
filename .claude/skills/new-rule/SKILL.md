---
name: new-rule
description: Guide for creating a Rule in rulii — lambda-based and class-based styles, conditions, actions, otherwise, preCondition, and running rules manually
user-invocable: true
---

# Creating a Rule in rulii

Use this guide when the user asks to create, compose, or explain a Rule.

A Rule is an **if / then / otherwise** construct: a Condition that is tested, one or more Actions run when it passes, and an optional otherwise Action run when it fails.

---

Before writing several rules, look at what they have in common:

- **They look at the same facts, and one of them decides** (eligibility, routing, approvals, rates): write a decision table
  instead, with its rows in a CSV or Markdown file, `/new-decision-table`.
- **They check input and report what is wrong**: use the built-in validators, or `/new-validation-rule` for one of your own.
- **They have to run in an order, with branches**: put them in a flow, `/new-ruleflow`.

---

## 1. Minimal Rule (lambda-based)

```java
Rule rule = Rule.builder()
        .name("AgeCheck")
        .given(condition((Integer age) -> age >= 18))
        .build();
```

- `Rule.builder()` returns the singleton `RuleBuilder`.
- `.name(String)` is required for lambda-based rules.
- `.given(Condition)` sets the main condition. A rule with no condition defaults to always-true (with a warning).

---

## 2. Full builder API

```
Rule.builder()
  .name("RuleName")             // required for lambda rules; must match [a-zA-Z$_][a-zA-Z0-9$_]*
  .name("RuleName", "desc")     // name + description shorthand
  .description("...")           // optional description
  .preCondition(condition)      // skip this rule entirely if false (no then/otherwise called)
  .given(condition)             // main condition. Optional: without it the rule always passes (a WARN is logged)
  .then(action)                 // action(s) when condition is true (chainable)
  .then(action2)
  .otherwise(action)            // action when condition is false
  .build()
```

---

## 3. Condition and Action factories

Import the static helpers for concise lambda syntax:

```java
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.action.Actions.action;
```

**Condition examples:**
```java
// Single binding resolved by parameter name
condition((Integer age) -> age >= 18)

// Multiple bindings
condition((String firstName, String lastName) -> firstName != null && lastName != null)

// Always true / false
Conditions.TRUE()
Conditions.FALSE()

// Combine with .and() / .or(); invert with .not()
condition((Integer age) -> age >= 18).and(condition((String email) -> email.contains("@")))
```

**Action examples:**
```java
// Mutation via Binding<T>
action((Binding<Integer> count) -> count.setValue(count.getValue() + 1))

// Side effect with a plain value
action((String name) -> System.out.println("Hello " + name))

// Access the full Bindings
action((Bindings bindings) -> bindings.bind(result -> "done"))

// No-op
Actions.EMPTY_ACTION()
```

---

## 4. PreCondition vs. main Condition

| | PreCondition | Condition |
|--|--|--|
| **Fails → result** | SKIPPED (no then/otherwise) | otherwise action runs (if set) |
| **Typical use** | Guard — wrong type, missing context | Business logic |
| **Class-based** | `@PreCondition` annotation | `@Given` annotation |

```java
Rule rule = Rule.builder()
        .name("NumericCheck")
        .preCondition(condition((Object value) -> value instanceof String))  // SKIP if not a String
        .given(condition((String value) -> value.matches("\\d+")))
        .otherwise(action((RuleViolations rv) -> rv.add(...)))
        .build();
```

---

## 5. Class-based Rules

Annotate a plain class — rulii discovers `@Given`, `@Then`, `@Otherwise`, `@PreCondition` by annotation:

```java
@org.rulii.annotation.Rule
@Description("User must be of legal age")
public class AgeCheckRule {

    @PreCondition
    public boolean isApplicable(Object age) {
        return age instanceof Integer;
    }

    @Given
    public boolean isValid(Integer age) {
        return age >= 18;
    }

    @Then
    public void onPass(Bindings bindings) {
        // runs when condition is true
    }

    @Otherwise
    public void onFail(RuleViolations violations) {
        // runs when condition is false
    }
}

// Build from class
Rule rule = Rule.builder().build(AgeCheckRule.class);

// Build from instance (useful when constructor arguments are needed)
Rule rule = Rule.builder().build(new AgeCheckRule());
```

---

## 6. Class-based Rules with Spring injection

In a Spring context, each `@Rule` class found by `@RuleScan` is instantiated by Spring, so `@Value`, `@Autowired` and constructor injection work. It is registered as an `org.rulii.rule.Rule` bean named after the rule (`consistentDateRule`). Inject it as `Rule`, not as the class:

```java
@Rule
@Description("Validates that fromDate is before toDate.")
public class ConsistentDateRule {

    @Value("${errorCode.100}")
    private String message;

    @PreCondition
    public boolean check(LocalDate fromDate, LocalDate toDate) {
        return fromDate != null && toDate != null;
    }

    @Given
    public boolean isValid(LocalDate fromDate, LocalDate toDate) {
        return fromDate.isBefore(toDate);
    }

    @Otherwise
    public void otherwise(LocalDate fromDate, LocalDate toDate, RuleViolations violations) {
        violations.add(RuleViolation.builder().build("consistentDateRule", "errorCode.100", message));
    }
}
```

For rules built manually outside the scan, pass `ObjectFactory` to retain Spring support:

```java
// import org.rulii.util.reflect.ObjectFactory;  (not Spring's ObjectFactory)
@Bean
public Rule myRule(ObjectFactory objectFactory) {
    return Rule.builder()
            .with(MyRule.class, objectFactory)
            .build();
}
```

---

## 7. Running a Rule

**Via RuleContext (normal path — used in RuleSets):**
```java
Bindings bindings = Bindings.builder().standard();
bindings.bind(age -> 25);
RuleContext ctx = RuleContext.builder().build(bindings);

RuleResult result = rule.run(ctx);
// result.status() → PASS, FAIL or SKIPPED (a condition or action that throws makes run() throw UnrulyException)
```

**In a Spring application:**
```java
// Build the context from the auto-configured options. RuleContext.builder().build(bindings),
// run(bindings) and run(a -> 1) use rulii's standard services (no Spring MessageResolver, RuleRegistry,
// converters, Clock/Locale or listener beans).
@Autowired
private RuleContextOptions ruleContextOptions;   // org.rulii.context.RuleContextOptions

RuleContext ctx = RuleContext.builder().with(ruleContextOptions).bindings(bindings).build();
```

**Manually testing the condition (no actions fired):**
```java
// Pass BindingDeclaration lambdas — parameter name becomes binding name
boolean passes = rule.getCondition().isTrue(age -> 25);
boolean passes = rule.getCondition().isTrue(age -> 25, email -> "a@b.com");

// Or with a RuleContext
boolean passes = rule.isTrue(ctx);
```

**Shorthand run with inline bindings:**
```java
rule.run(age -> 25, name -> "Alice");
```

---

## 8. RuleResult status values

| Status | Meaning |
|--------|---------|
| `PASS` | preCondition passed, condition returned `true`, then-actions ran |
| `FAIL` | preCondition passed, condition returned `false`, otherwise ran |
| `SKIPPED` | preCondition returned `false`. The rule was bypassed entirely |
| `ERROR` | a condition or action threw. `rule.run(...)` throws `UnrulyException` instead of returning it. Only a `RuleListener.onRuleEnd` sees this status |

---

## 9. Conditions and actions from a script

```java
Condition fromScript = Condition.builder().build(
        Script.builder().<Boolean>build("java", "import java.time.LocalDate; !ctx.day.isBefore(LocalDate.of(2027, 1, 1))"));

Rule rule = Rule.builder().name("fromNewYear").given(fromScript).build();
rule.run(day -> LocalDate.of(2027, 2, 1));      // PASS
```

A script reads the bindings under `ctx`. `java` needs Janino on the classpath, `js` GraalJS. A `java` script may start with
`import` declarations (2.4). Functions that several `js` scripts share are declared once, before the scripts run (2.4):

```java
ScriptProcessorManager.getInstance().init("js", "function percentOf(v, p) { return v * p / 100; }");

Condition large = Condition.builder().build(Script.builder().<Boolean>build("js", "percentOf(ctx.total, 10) > 50"));
```

---

## Common Mistakes

| Mistake | Fix |
|---------|-----|
| No `.name()` on a lambda rule | Does not compile: `Rule.builder()` has no `given(...)`, a lambda rule starts with `.name("...")`. A `null` or invalid name throws `IllegalArgumentException` |
| Expecting Spring services (message codes from `application.properties`, the `RuleRegistry`, listener beans) after `RuleContext.builder().build(bindings)`, `.run(bindings)` or `.run(age -> 25)` | Those build a standard context. Inject `RuleContextOptions` and use `RuleContext.builder().with(ruleContextOptions).bindings(bindings).build()` |
| Expecting `otherwise` to fire on SKIP | It doesn't — only fires when condition is `false`, not when preCondition is `false` |
| Passing a `Bindings` container as a single lambda to `isTrue()` | Pass individual `BindingDeclaration` lambdas: `isTrue(age -> 25, name -> "x")` |
| Spring `@Value` not injected in manually-built rule | Use `Rule.builder().with(MyRule.class, objectFactory).build()` instead of `Rule.builder().build(MyRule.class)` |
