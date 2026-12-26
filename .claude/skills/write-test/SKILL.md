---
name: write-test
description: Guide for testing rulii rules in Spring with JUnit 6 — recorded runs with assertions, tables of cases and rule coverage (rulii-test), Spring Boot test setup, @RuleScan wiring, PASS/FAIL/SKIP patterns, ValidationRule patterns, and missing-binding patterns
user-invocable: true
---

# Writing Tests in rulii-spring

Use this guide when writing JUnit 6 tests for Spring-integrated rules, RuleSets, registry, converters, or other rulii-spring components.

In the rulii-spring project, tests live in `src/test/java/org/rulii/spring/test/`.

Every test source file starts with the Apache 2.0 license block. Copy it from any existing file.

---

## Which kind of test?

| You want to test | Use |
|---|---|
| rules of an application | `rulii-test` (2.4), below: a recorded run with assertions, or a table of cases |
| one condition, action or plain rule | `run(...)` and JUnit, from section 1 on |
| rulii-spring itself | sections 1 to 10 |

```xml
<dependency>
    <groupId>org.rulii</groupId>
    <artifactId>rulii-test</artifactId>
    <version>${rulii.version}</version>
    <scope>test</scope>
</dependency>
```

### One case, and what happened inside

`Ruler.run` runs a rule, rule set, decision table or flow and records it. It does not throw what the rules throw.

```java
import static org.rulii.test.RuliiAssertions.assertThat;

RuleTrace trace = Ruler.run(leaveChecks, days -> 7, balance -> 3);

assertThat(trace).threw(ValidationException.class).hasViolation("leave.balance");
assertThat(trace).rule("balanceCovers").failed().ranOtherwise();
assertThat(trace).passed("atLeastOneDay").didNotRun("managerApproves");
```

Also: `skipped(...)`, `ran("a", "b").inOrder()`, `hasNoViolations()`, `violation("code").fromRule("r").hasMessage("...")`,
`result().isEqualTo(x)`, `binding("n").isEqualTo(x)`, `ruleSet("s").stoppedAfter("r")`, `ruleFlow("f").exitedEarly()`. For a
decision: `assertThat(decision).matchedRow("gold").output("rate", 3.9)`. Rules your own code runs:
`Ruler.capture(() -> service.price(order))`.

In a Spring test, take the rule from the context and give `Ruler` the application's options (registry, messages, clock):

```java
RuleTrace trace = Ruler.with(ruleContextOptions).run(leaveChecks, days -> 7, balance -> 3);
```

### Many cases: a table

Prefer this as soon as there are three cases of a kind, and for every decision table: both sides of each edge.

```java
@TestFactory
Stream<DynamicTest> whoApproves() {
    return Scenarios.of(approver).table("""
            | scenario          | days | teamAway | approver? | row?     |
            | two days          | 2    | 0        | NOBODY    | short    |
            | three days        | 3    | 0        | MANAGER   | ordinary |
            """).tests();                    // or .file("classpath:scenarios/leave.md").tests()
}
```

A plain column is an input (a binding). A column ending in `?` is expected: an output or a binding by its name, `result?`,
`status?` (of a rule), `violations?` (codes), `throws?`, `row?`. Expected cells take the tests of a decision table: `>= 5`, `[1..5)`,
`not(X)`; blank is not checked, `-` in `violations?`, `row?` and `throws?` means none.

### Did the tests reach every rule?

Line coverage does not see rows of a table or outcomes of a rule. In `src/test/resources/junit-platform.properties`:

```properties
rulii.coverage.enabled=true
rulii.coverage.targets=com.acme.rules.CoverageTargets
rulii.coverage.minimum.bothOutcomes=100
rulii.coverage.minimum.rows=100
```

`CoverageTargets` implements `Supplier<RuleRegistry>`. The report is `target/rulii-coverage/coverage.txt`. To fail the build, call
`RuliiCoverage.verify()` from the `@AfterSuite` method of a JUnit `@Suite` that runs all tests.

---

## 1. Spring Boot test class structure

Tests that need the auto-configured context use `@SpringBootTest(classes = TestApplication.class)`:

```java
package org.rulii.spring.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.registry.RuleRegistry;
import org.rulii.rule.Rule;
import org.rulii.ruleset.RuleSet;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.ValidationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(classes = TestApplication.class)
public class MyRuleSetTest {

    @Autowired
    @Qualifier("myRuleSet")          // always qualify when multiple RuleSets exist
    private RuleSet<?> myRuleSet;

    @Autowired
    private RuleRegistry ruleRegistry;

    @Test
    public void testValid() {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("username", String.class, "alice");
        bindings.bind("age", Integer.class, 25);
        bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());

        RuleContext ctx = RuleContext.builder().build(bindings);
        myRuleSet.run(ctx);

        RuleViolations violations = bindings.getValue("ruleViolations", RuleViolations.class);
        Assertions.assertTrue(violations.isEmpty());
    }
}
```

`RuleContext.builder().build(bindings)`, `run(bindings)` and `run(a -> 1)` use rulii's standard services. A test of Spring message codes, registry lookups or listener beans builds the context from the auto-configured options:

```java
@Autowired
private RuleContextOptions ruleContextOptions;   // org.rulii.context.RuleContextOptions

RuleContext ctx = RuleContext.builder().with(ruleContextOptions).bindings(bindings).build();
```

---

## 2. TestApplication

`TestApplication` is the `@SpringBootApplication` bootstrap used in all tests. It must be present for `@SpringBootTest` to find a configuration:

```java
package org.rulii.spring.test;

import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TestApplication {
}
```

---

## 3. TestConfig — wiring rules and rulesets for tests

Use a regular `@Configuration` under the test package (picked up by `TestApplication`'s component scan), or a `@TestConfiguration` that the test brings in with `@Import`, to define the `@RuleScan` and any test `RuleSet` beans:

```java
package org.rulii.spring.test.config;

import org.rulii.registry.RuleRegistry;
import org.rulii.ruleset.RuleSet;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.test.rules.setb.ConsistentDateRule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@RuleScan(scanBasePackages = "org.rulii.spring.test.rules.setb")
public class TestConfig {

    @Bean
    public RuleSet<?> testRuleSet(RuleRegistry ruleRegistry) {
        return RuleSet.builder()
                .with("testRuleSet")
                .rule(ruleRegistry.getRule(ConsistentDateRule.class))
                .validating()
                .build();
    }
}
```

---

## 4. JUnit 6: Known Ambiguity Issues

These cause **compile errors**, not runtime errors. Fix them as shown.

### 4a. `assertEquals` with int literal + a value of inferred type

```java
// AMBIGUOUS: Bindings.getValue(String) returns T, so assertEquals(float, Float, String)
// and assertEquals(double, Double, String) both match
assertEquals(5, bindings.getValue("count"), "message");

// FIX: name the type, or cast to Number and extract the int
Assertions.assertEquals(5, bindings.getValue("count", Integer.class), "message");
Assertions.assertEquals(5, ((Number) bindings.getValue("count")).intValue(), "message");
```

### 4b. `assertDoesNotThrow` with method reference returning `Void`

```java
// AMBIGUOUS — Void return creates overload conflict
assertDoesNotThrow(action::run);

// FIX — use block lambda
assertDoesNotThrow(() -> { action.run(); });
```

---

## 5. Testing PASS / FAIL / SKIP

### PASS

```java
Bindings bindings = Bindings.builder().standard();
bindings.bind("value", String.class, "hello");
bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = ruleRegistry.getRule(MyRule.class);
var result = rule.run(ctx);

Assertions.assertEquals(RuleExecutionStatus.PASS, result.status());
Assertions.assertTrue(bindings.getValue("ruleViolations", RuleViolations.class).isEmpty());
```

### FAIL (violation recorded)

```java
Bindings bindings = Bindings.builder().standard();
bindings.bind("value", String.class, null);                          // null → FAIL
bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = ruleRegistry.getRule(MyRule.class);
rule.run(ctx);

RuleViolations violations = bindings.getValue("ruleViolations", RuleViolations.class);
Assertions.assertFalse(violations.isEmpty());
Assertions.assertEquals("myRule.errorCode", violations.getViolation(0).getErrorCode());
```

### SKIP (type mismatch — no violation, no otherwise)

```java
// Pass a Boolean where the rule expects CharSequence → checkType() returns false → SKIP
Bindings bindings = Bindings.builder().standard();
bindings.bind("value", Boolean.class, true);
bindings.bind("ruleViolations", RuleViolations.class, new RuleViolations());
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = ruleRegistry.getRule(MyRule.class);
var result = rule.run(ctx);

Assertions.assertEquals(RuleExecutionStatus.SKIPPED, result.status());
Assertions.assertTrue(bindings.getValue("ruleViolations", RuleViolations.class).isEmpty());
```

> **Prefer type-mismatch SKIP over missing-binding** when testing SKIP inside a RuleSet.
> Missing bindings throw `UnrulyException`, which is harder to isolate.

---

## 6. Testing missing bindings

A missing binding propagates `NoSuchBindingException` → wrapped in `UnrulyException`:

```java
Bindings bindings = Bindings.builder().standard();
// "value" binding intentionally absent
RuleContext ctx = RuleContext.builder().build(bindings);

Rule rule = ruleRegistry.getRule(MyRule.class);

// Assert UnrulyException — NOT NoSuchBindingException
Assertions.assertThrows(UnrulyException.class, () -> rule.run(ctx));
```

---

## 7. Testing a ValidationException from a validating RuleSet

```java
ValidationException ex = Assertions.assertThrows(
        ValidationException.class,
        () -> myRuleSet.run(email -> "not-an-email")
);

Assertions.assertEquals(1, ex.getViolations().size());
Assertions.assertEquals("email.errorCode", ex.getViolations().getViolation(0).getErrorCode());
```

---

## 8. Testing Spring message resolution (`@Value`)

The property is in `src/test/resources/rules.properties`, which `TestConfig` loads with `@PropertySource`:

```properties
errorCode.100=fromDate should be before toDate.
```

Then assert the resolved message appears in the violation:

```java
RuleViolations violations = bindings.getValue("ruleViolations", RuleViolations.class);
Assertions.assertEquals("fromDate should be before toDate.", violations.getViolation(0).getErrorMessage());
```

---

## 9. Testing XML-declared rules

Load the XML file as the test's context with `@SpringJUnitConfig` and retrieve the rule bean:

```java
@SpringJUnitConfig(locations = "classpath:rules/my-rules.xml")
public class MyXmlRuleTest {

    @Autowired
    @Qualifier("AgeCheckRule")
    private Rule ageCheckRule;

    @Test
    public void testAdult() {
        var result = ageCheckRule.run(age -> 21);
        Assertions.assertEquals(RuleExecutionStatus.PASS, result.status());
    }
}
```

`@ImportResource` on a `@SpringBootTest` class is not processed. If the test also needs the Spring Boot context, use plain `@SpringBootTest` and put the import on a nested class. With `classes = ...` the nested class is not picked up:

```java
@SpringBootTest
public class MyXmlRuleTest {

    @TestConfiguration
    @ImportResource("classpath:rules/my-rules.xml")
    static class XmlRules {
    }

    @Autowired
    @Qualifier("AgeCheckRule")
    private Rule ageCheckRule;
}
```

---

## 10. Quick reference — common imports

```java
// JUnit
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

// Spring test
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

// Core builders
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.context.RuleContextOptions;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.ruleset.RuleSet;
import org.rulii.registry.RuleRegistry;

// Validation
import org.rulii.validation.RuleViolations;
import org.rulii.validation.ValidationException;
import org.rulii.model.UnrulyException;

// Static helpers
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.action.Actions.action;
import static org.rulii.validation.rules.Validators.binding;
import static org.rulii.validation.rules.Validators.value;
```
