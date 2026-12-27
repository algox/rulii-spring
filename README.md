[rulii-spring Maven Central]:https://central.sonatype.com/artifact/org.rulii/rulii-spring
[Apache 2.0 License]:https://opensource.org/licenses/Apache-2.0

# _rulii-spring_
**Spring Boot integration for the [rulii](https://github.com/algox/rulii) rule engine** <br/>
<sub> _Auto-configuration_ &middot; _Rule discovery via @RuleScan_ &middot; _Spring bean injection in Rules_ &middot; _SpEL scripting_ &middot; _Rules, decision tables & flows in YAML or XML_ &middot; _Metrics_ &middot; _Externalized messages_ &middot; _Spring type conversion_ </sub>

---

[![License](https://img.shields.io/badge/license-Apache%202.0-orange.svg)][Apache 2.0 License]
[![Maven Central Version](https://img.shields.io/maven-central/v/org.rulii/rulii-spring)][rulii-spring Maven Central]
[![Javadoc](https://javadoc.io/badge2/org.rulii/rulii-spring/javadoc.svg)](https://javadoc.io/doc/org.rulii/rulii-spring/latest)
![Build](https://github.com/algox/rulii-spring/actions/workflows/maven.yml/badge.svg)
[![codecov](https://codecov.io/gh/algox/rulii-spring/branch/develop/graph/badge.svg)](https://codecov.io/gh/algox/rulii-spring)

---

## Table of Contents

- [What is it?](#what-is-it)
- [Features](#features)
- [What's New in 2.4.0](#whats-new-in-240)
- [What's New in 2.3.0](#whats-new-in-230)
- [Getting Started](#getting-started)
- [Configuration](#configuration)
- [Rule Discovery](#rule-discovery)
- [Spring Beans in Rules](#spring-beans-in-rules)
- [Building RuleSets](#building-rulesets)
- [Using RuleSets in Services](#using-rulesets-in-services)
- [SpEL Scripting](#spel-scripting)
- [Bean Validation](#bean-validation)
- [Rules in YAML](#rules-in-yaml)
- [Rules, RuleSets & RuleFlows in XML](#rules-rulesets--ruleflows-in-xml)
- [Metrics](#metrics)
- [Documentation](#documentation)
- [Contributing](#contributing)

---

## What is it?

_rulii-spring_ brings the [rulii](https://github.com/algox/rulii) rule engine into the Spring ecosystem.
It provides auto-configuration, classpath scanning for rules, and seamless injection of Spring-managed beans
directly into rule classes — so your rules can participate fully in the Spring application context.

If you are new to rulii, start with the [rulii documentation](https://rulii.org/getting-started/introduction/) before
reading this guide.

---

## Features

- Auto-configuration of rulii options in Spring Boot applications
- Automatic rule discovery via `@RuleScan` — no manual registration needed
- Spring-managed beans injected directly into rule classes
- Externalize rule messages via `application.yaml` / `application.properties`
- Default parameter values using Spring's type conversion system
- Spring Expression Language (SpEL) as a rule scripting language
- Jakarta Bean Validation on rulii, opt-in: add [rulii-bean-validation](https://github.com/algox/rulii-bean-validation) and the application's `Validator` runs on the rule engine in place of Hibernate Validator, wired into the Spring rulii context (`rulii.validation.enabled=false` turns it off again; JPA keeps validating entities with Hibernate Validator); [rulii-explorer](https://github.com/algox/rulii-explorer) can show the validated beans and their constraints (`rulii.explorer.beans.enabled=true`)
- Declare rules, checks, rule sets, decision tables and flows in YAML or JSON files, or in XML using the `rulii` Spring namespace
- Metrics of your rules through Micrometer (`rulii.metrics.enabled=true`)
- `${property:default}` placeholders in script text, resolved from the Spring `Environment`
- `category` / `tags` on everything declared in a rule file, with file-level defaults
- Everything declared in a rule file knows their file and line, and the `${...}` text as written, for tools such as
  [rulii-explorer](https://github.com/algox/rulii-explorer)

---

## What's New in 2.4.0

- **Rules in YAML and JSON** — `@RuleScan(yamlLocations = ...)` loads rule files with everything the XML namespace can
  declare, and a JSON Schema lets your editor complete the keys. XML stays, and the two can refer to each other. See
  [Rules in YAML](#rules-in-yaml).
- **Decision tables in rule files** — with their rows in place, or in a CSV or Markdown file next to them.
- **Metrics** — `rulii.metrics.enabled=true` counts and times your rule sets, decision tables and flows in Micrometer, and
  counts how often each rule passes and each row matches. See [Metrics](#metrics).
- **Functions for your scripts** — `T(com.acme.Money)` as an `init` makes the public static methods of the class callable
  from every SpEL expression: `#percentOf(#ctx.total, 10)`. JavaScript takes functions as text or a file.
- **Validation services** — an interface annotated with `@ValidationService` becomes a bean that validates its arguments
  (needs [rulii-bean-validation](https://github.com/algox/rulii-bean-validation) 1.2.0).
- **Changed behaviour** — a `ContainerCommand` bean shared by two flows fails at start-up, where both flows used to run the
  body of the one built last; a `Converter` bean of exactly a built-in converter's types is used, where the built-in one
  replaced it.
- **Breaking, for Java code only** — the package `org.rulii.spring.xml` is now `org.rulii.spring.definition`. Rule files and
  the namespace are not affected.
- **Built against rulii 2.4.0** — see its [changelog](https://github.com/algox/rulii/blob/develop/change-log.md).

> **Coming from 2.2 or earlier?** A rule flow goes on after its flow-level exception handler (since 2.3.0). Nothing
> fails: the flow returns a result worked out without the step that failed. Look at your handlers, and end them with
> `<r:exit/>` (`- exit` in YAML) where the next steps make no sense.

Full details in the [changelog](change-log.md).

---

## What's New in 2.3.0

- **Bean Validation on rulii is opt-in (breaking)** — [rulii-bean-validation](https://github.com/algox/rulii-bean-validation)
  is now an optional dependency of rulii-spring and no longer comes with it. Add `org.rulii:rulii-bean-validation`
  to make rulii the application's `Validator`; adding it is the switch. `rulii.validation.enabled=false` turns it
  off again while the dependency stays, and the `Validator` bean is then pinned to Hibernate Validator. Upgrading
  from 2.2: add the dependency to keep validating with rulii. See [Bean Validation](#bean-validation).
- **JPA is not affected** — while Hibernate Validator is on the classpath, JPA goes on validating entities with it,
  whatever the dependency order. `@Validate` and `@Expr` on an entity are not checked at persist time; validate the
  entity through the `Validator` bean before saving. An application that removes Hibernate Validator has JPA
  validate with rulii.
- **All 48 built-in validators in XML** — the eleven validators added in rulii 2.2.0 have elements now, and every
  setting of a validator's builder is an optional attribute (`allowSpace`, `inclusive`, `flags` and the rest).
- **Jakarta EL as `${...}`** — an `@Expr` or script in `jakarta-el` written as `${...}` is no longer taken for a
  Spring property placeholder; `${...}` and `#{...}` both work.
- **Built against rulii 2.3.0** — two behaviour changes reach XML: a flow-level `<r:on-exception>` now recovers the
  failed step and the flow continues (end the handler with `<r:exit/>` for the old behaviour), and `<r:decimal>`
  rejects surrounding spaces unless `allowSpace="true"`. See the
  [rulii changelog](https://github.com/algox/rulii/blob/develop/change-log.md).

---

## Getting Started

**Maven**
```xml
<dependency>
    <groupId>org.rulii</groupId>
    <artifactId>rulii-spring</artifactId>
    <version>2.4.0</version>
</dependency>
```

**Gradle**
```groovy
implementation 'org.rulii:rulii-spring:2.4.0'
```

> rulii-spring transitively pulls in `org.rulii:rulii`. You do not need to declare it separately.

> **Bean Validation on rulii is opt-in.** Add
> [rulii-bean-validation](https://github.com/algox/rulii-bean-validation) and the application's `Validator` runs on
> rulii in place of Hibernate Validator, even when Hibernate Validator is still on the classpath. Without the
> dependency nothing changes. JPA keeps validating entities with Hibernate Validator. See
> [Bean Validation](#bean-validation).

**Using more than one rulii library?** Import the [rulii-bom](https://github.com/algox/rulii-bom) once and
drop the versions. It pins a matching set of rulii, rulii-spring, rulii-bean-validation and rulii-explorer,
and sits alongside the Spring Boot BOM without overlap:

```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.rulii</groupId>
            <artifactId>rulii-bom</artifactId>
            <version>2.4.0</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

---

## Configuration

Add `@RuleScan` to your Spring configuration class to enable rule auto-discovery:

```java
@Configuration
@RuleScan(scanBasePackages = "com.example.rules")
public class RuleConfig {
}
```

> If `@RuleScan` is omitted, rulii-spring defaults to scanning the package of your `@SpringBootApplication` class.

---

## Rule Discovery

Any class annotated with `@Rule` within the scanned package is automatically registered in the `RuleRegistry` bean.
Rules can then be retrieved by class type or by name:

```java
ruleRegistry.getRule(ConsistentDateRule.class)   // by type
ruleRegistry.getRule("consistentDateRule")        // by name
```

---

## Spring Beans in Rules

Rules discovered via `@RuleScan` are Spring-managed and support full dependency injection.
Use `@Value`, `@Autowired`, or constructor injection just as you would in any Spring component:

```java
import org.rulii.annotation.*;
import org.rulii.validation.RuleViolation;
import org.rulii.validation.RuleViolations;
import org.springframework.beans.factory.annotation.Value;

import java.time.LocalDate;

@Rule
@Description("Validates that fromDate is before toDate.")
public class ConsistentDateRule {

    // Externalize the message via application.yaml / application.properties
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

---

## Building RuleSets

Compose rules discovered by `@RuleScan` — or manually created rules — into a `RuleSet` bean:

```java
@Configuration
@RuleScan(scanBasePackages = "com.example.rules")
public class RuleConfig {

    @Bean
    public RuleSet<?> validationRules(RuleRegistry ruleRegistry) {
        return RuleSet.builder()
                .with("validationRules")
                // Rule auto-discovered via @RuleScan
                .rule(ruleRegistry.getRule(ConsistentDateRule.class))
                // Manually created functional rule
                .rule(Rule.builder()
                        .name("alwaysPass")
                        .given(Conditions.TRUE())
                        .then(Actions.EMPTY_ACTION())
                        .build())
                .build();
    }
}
```

For rules that are not in the scanned package, build them manually using `ObjectFactory` to retain
Spring support:

```java
@Bean("myRule")
public Rule myRule(ObjectFactory objectFactory) {
    return Rule.builder()
            .with(MyRule.class, objectFactory)
            .build();
}
```

---

## Using RuleSets in Services

Inject a `RuleSet` bean into any Spring service and run it against named `Bindings`:

```java
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class OrderService {

    @Autowired
    @Qualifier("validationRules")
    private RuleSet<?> validationRules;

    public void validate(String username, String email, LocalDate fromDate, LocalDate toDate) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("username", username);
        bindings.bind("email", email);
        bindings.bind("fromDate", fromDate);
        bindings.bind("toDate", toDate);
        bindings.bind("violations", new RuleViolations());

        RuleViolations violations = (RuleViolations) validationRules.run(bindings);

        if (violations.hasErrors()) {
            throw new ValidationException(violations);
        }
    }
}
```

---

## SpEL Scripting

rulii-spring registers the **Spring Expression Language (SpEL)** as a rulii scripting language under the
name `el`. Conditions, actions, and functions can then be written as expressions instead of Java methods.
Bindings are exposed through the `#ctx` variable:

```java
#ctx.age >= 18                 // condition — read a binding
#ctx.approved = true           // action — write to a binding (binds it if absent)
#ctx.total * (1 - #ctx.rate)   // function — compute a value
```

A few things worth knowing:

- **Absent bindings read as `null`** — guards like `#ctx.middleName != null` work without pre-binding.
- **Property placeholders**: script text may contain `${property:default}` placeholders, resolved once at
  startup against the Spring `Environment` with the same semantics as `@Value` — a missing key without a
  default fails startup naming the placeholder, and `\${...}` escapes to a literal. Disable with
  `rulii.scripts.resolvePlaceholders=false`. Jakarta EL scripts (`jakarta-el`) are left as written, because
  `${...}` is EL's own syntax.
- **Trust model**: SpEL expressions run with the full power of the evaluation context. Treat rule
  expressions as trusted code (the same trust level as Spring bean XML) — never assemble them from user input.

```xml
<r:rule name="MinTotalRule" given="#ctx.total >= ${order.minTotal:100}"/>
```

SpEL is the default choice in XML rule files, but any JSR-223 language registered with rulii's
`ScriptProcessorManager` (e.g. JavaScript, Groovy) can be used as well.

---

## Bean Validation

Bean Validation on rulii is opt-in. Add [rulii-bean-validation](https://github.com/algox/rulii-bean-validation) and
rulii-spring makes it the application's Bean Validation provider, wired into the Spring rulii context:

```xml
<dependency>
    <groupId>org.rulii</groupId>
    <artifactId>rulii-bean-validation</artifactId>
    <version>1.2.0</version>
</dependency>
```

Adding the dependency is the switch; there is nothing else to configure. The auto-configuration defines the
`Validator` bean that Spring Boot would otherwise define, pinned to the rulii provider, so it is selected even when
Hibernate Validator is still on the classpath. Boot's method validation (`@Validated`) runs through the same bean,
and any `ValidationConfigurationCustomizer` beans still apply. Without the dependency rulii-spring leaves Bean
Validation alone.

rulii-bean-validation is not a certified implementation and does not run the TCK; the
[specification coverage](https://rulii.org/bean-validation/spec-coverage/) page lists every known difference.

**JPA is not affected.** Spring Boot does not hand its `Validator` to JPA; Hibernate builds one of its own. While
Hibernate Validator is on the classpath, JPA goes on validating entities with it, whatever the dependency order. So
`@Validate` and `@Expr` on an entity are not checked at persist time: validate the entity through the `Validator`
bean before saving it. An application that takes Hibernate Validator out has one provider left, and JPA validates
with rulii.

Taking Hibernate Validator out is optional. To do it, keep Boot's validation starter, which brings the Boot wiring
and `tomcat-embed-el`, the EL implementation messages use, and exclude Hibernate Validator from it:

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-validation</artifactId>
    <exclusions>
        <exclusion>
            <groupId>org.hibernate.validator</groupId>
            <artifactId>hibernate-validator</artifactId>
        </exclusion>
    </exclusions>
</dependency>
```

**Switching it off.** `rulii.validation.enabled=false` turns rulii validation off while the dependency stays. With
Hibernate Validator on the classpath rulii-spring then defines the `Validator` bean pinned to it, with Boot's
message interpolation and customizers, so the application validates exactly as it did before; without it, Boot's
own auto-configuration bootstraps the one provider there is.

What the wiring gives you:

- **`@Validate` names are bean names.** A rule, rule set or rule flow discovered by `@RuleScan`, or declared with
  `@Bean` or in XML, is attachable to a bean by its name: `@Validate("orderRules")`.
- **Constraint validators are Spring beans**, created through the bean factory with injection, as Boot does.
- **Messages** resolve through the Spring `Environment` as rulii-spring's messages already do; the standard
  `ValidationMessages.properties` keeps working.
- **SpEL in `@Expr`**: `@Expr(value = "#ctx.end.isAfter(#ctx.start)", lang = "el", errorCode = "trip.end")`, or set
  `rulii.script.defaultLanguage=el` in `application.properties` and leave `lang` out.
- **The rulii validator as a bean**: inject `BeanValidator` for `validateIn`, the materialized rules or the per-class
  flows.

```java
@Validate("orderRules")
public class Order {
    @NotNull @Size(min = 2, max = 5)
    String code;
}

@Service
public class OrderService {

    private final Validator validator;   // rulii's, through the standard interface

    public void place(@Valid Order order) { ... }
}
```

| Property | Default | What it does |
|---|---|---|
| `rulii.validation.enabled` | `true` when `rulii-bean-validation` is on the classpath | `false` switches rulii validation off while the dependency stays: the `Validator` bean is pinned to Hibernate Validator when present, otherwise left to Spring Boot |
| `rulii.validation.failFast` | `false` | stop at the first violation |
| `rulii.script.defaultLanguage` | none | the scripting language of `@Expr` and script rules that name none |

`ConstraintMapper` and `ValueExtractor` beans in the context are added to the provider. See the
[rulii-bean-validation README](https://github.com/algox/rulii-bean-validation) for `@Validate`, `@Expr` and the rest.

---

## Rules in YAML

**New in 2.4.0** — rules, checks, rule sets, decision tables and flows can live in YAML or JSON files, with SpEL expressions
for the logic:

```yaml
rules:
  - name: premiumOrder
    description: Orders from 500 on are premium.
    given: "#ctx.total >= ${orders.premiumFrom:500}"
    then: "#ctx.tier = 'PREMIUM'"
    otherwise: "#ctx.tier = 'STANDARD'"

decisionTables:
  - name: shipping
    description: How an order ships, and what that costs.
    inputs:
      - { name: country, type: java.lang.String }
      - { name: total, type: java.math.BigDecimal }
    outputs:
      - { name: carrier, type: java.lang.String }
      - { name: fee, type: java.math.BigDecimal }
    rows: { file: shipping.csv }             # next to this file
```

```java
@Configuration
@RuleScan(yamlLocations = "classpath:rules/")    // every .yaml, .yml and .json file in the folder
public class RuleConfig {
}
```

Everything declared is a Spring bean of its `name`. **Quote your expressions:** they start with `#`, and so does a YAML
comment. For completion in the editor, make this the first line of the file:

```yaml
# yaml-language-server: $schema=https://www.rulii.org/spring/rulii-spring.schema.json
```

The [documentation](https://rulii.org/spring/yaml-rules/) covers checks, rule sets, flows and every step; the
`/new-yaml-rules` Claude Code skill (below) does too.

---

## Rules, RuleSets & RuleFlows in XML

Rules do not have to be Java classes. The `rulii` XML namespace lets you externalize entire rule files —
rules, validation rules, rulesets, and ruleflows — with SpEL expressions for the logic:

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

    <!-- Default scripting language for every expression in this file -->
    <r:scripting defaultLanguage="el"/>

    <!-- Default category and tags for every rule, ruleset and ruleflow in this file (rulii 2.1) -->
    <r:defaults category="Applicants" tags="onboarding"/>

</beans>
```

### Rules

```xml
<r:rule name="AgeCheckRule" description="Applicant must be an adult">
    <r:pre-condition>#ctx.age != null</r:pre-condition>
    <r:given>#ctx.age >= 18</r:given>
    <r:then>#ctx.eligible = true</r:then>
    <r:otherwise>#ctx.eligible = false</r:otherwise>
</r:rule>
```

Simple rules collapse to a one-liner using the equivalent attribute forms:

```xml
<r:rule name="ApproveRule" given="#ctx.total >= 100" then="#ctx.approved = true" otherwise="#ctx.approved = false"/>
```

### Categories and tags

Every artifact element — `rule`, `validationRule`, the predefined validators, `ruleset`, `ruleflow` and inline
rules — takes a `category` (one, hierarchical with `/`) and `tags` (comma-separated). They reach rulii 2.1's
`Categorized.getCategory()` / `getTags()` on the definition and are descriptive only: rulii never reads them
when it runs, but tools such as [rulii-explorer](https://github.com/algox/rulii-explorer) group and filter by
them. A file-level `<r:defaults>` applies to the whole file: an element's `category` replaces the default, its
`tags` are added to it.

```xml
<r:defaults category="Pricing" tags="pricing"/>

<r:rule name="VipDiscountRule" tags="vip" given="#ctx.customer.tier == 'VIP'" then="#ctx.discount = 0.15"/>
<r:ruleflow name="nightlyRepriceFlow" category="Pricing/Catalogue">…</r:ruleflow>
```

### Validation rules

**All 48 built-in validators** (`notNull`, `email`, `min`, `max`, `pattern`, `uuid`, `isbn`, …) are available
directly as XML elements, and `<r:validationRule>` wraps custom checks:

```xml
<r:notNull name="NameRequiredRule" binding="name"/>
<r:min name="MinAgeRule" binding="age" min="${age.rule.min:18}"/>
<r:email name="EmailRule" binding="email"/>

<r:validationRule name="BalancedRule" errorCode="account.balanced" given="#ctx.debits == #ctx.credits"/>
```

Every setting a validator's builder has in Java is an optional attribute of its element, under the builder
method's name (since 2.3.0; up to 2.2.0 there were 37 elements and one such attribute). A setting left out
keeps the Java default:

```xml
<r:isbn name="IsbnRule" binding="isbn" type="ANY"/>
<r:uuid name="OrderIdRule" binding="orderId" versions="4" letterCase="INSENSITIVE"/>
<r:durationMax name="SessionRule" binding="session" max="PT8H" inclusive="false"/>
<r:url name="SiteRule" binding="site" protocol="https" host="${site.host}"/>
<r:pattern name="NotesRule" binding="notes" pattern="a.b" flags="DOTALL,CASE_INSENSITIVE"/>
<r:size name="TagsRule" binding="tags" min="1" max="3" failOnNull="false"/>
```

Switches such as `allowSpace` are booleans, enum settings take the Java constant names, `versions` and
`variants` are comma-separated numbers, `flags` is a comma-separated list of `java.util.regex.Pattern` flag
names, and durations are ISO-8601 (`PT30M`, `P2D`). `failOnNull` and `valueName` are available on every
validator. Text and number settings accept `${...}` properties.

### RuleSets

Group rules — declared in the same file or referenced by bean name — with optional lifecycle hooks:

```xml
<r:ruleset name="ApplicantChecks" pre-condition="#ctx.applicant != null">
    <r:rules>
        <r:bean-ref name="AgeCheckRule"/>
        <r:bean-ref name="NameRequiredRule"/>
        <r:bean-ref name="EmailRule"/>
    </r:rules>
    <r:result-extractor type="org.rulii.validation.RuleViolations">#ctx.ruleViolations</r:result-extractor>
</r:ruleset>
```

A script cannot declare its return type, so `type` on `<r:result-extractor>` (or `result-type` on the ruleset;
one or the other) records the result type in the ruleset's definition. Without it, a ruleset with no extractor
reports `RuleSetExecutionStatus` and one with a script extractor reports its type as unknown.

### RuleFlows

The full `RuleFlow.builder()` DSL is available in XML — sequential and async rule execution,
conditionals, loops, scopes, exception handlers, and a returning value:

```xml
<r:ruleflow name="OrderFlow">
    <r:param name="total" type="java.lang.Integer"/>

    <r:bind name="doubled">#ctx.total * 2</r:bind>

    <r:when condition="#ctx.total >= ${order.flowMin:100}">
        <r:then>
            <r:bind name="status" value="approved"/>
            <r:run name="DiscountRule"/>          <!-- RuleRegistry lookup at execution time -->
        </r:then>
        <r:otherwise>
            <r:bind name="status" value="rejected"/>
            <r:exit/>
        </r:otherwise>
    </r:when>

    <r:for-each item="n" source="{1, 2, 3}">
        <r:execute>#ctx.sum = #ctx.sum + #ctx.n</r:execute>
    </r:for-each>

    <r:on-exception exception="java.lang.Exception">
        <r:execute>#ctx.failed = true</r:execute>
    </r:on-exception>

    <r:finalizer>#ctx.done = true</r:finalizer>
    <r:returning type="java.lang.String">#ctx.status</r:returning>
</r:ruleflow>
```

As for a ruleset, `type` on `<r:returning>` (or `result-type` on the ruleflow) records the result type in the
flow's definition; it needs a returning expression, since a flow without one returns its `RuleContext`.

Async execution is built in: `<r:async-run>` fans work out, `<r:then-run>` chains continuations, and
`<r:await>` / `<r:await-all>` / `<r:await-any>` (with `timeout` + `unit`) join the results. Custom
`RuleFlowCommand` beans plug in via `<r:command ref="..."/>`.

### Loading XML rule files

Point `@RuleScan` at the folder — every `*.xml` file in it is loaded and its beans registered:

```java
@Configuration
@RuleScan(xmlLocations = "classpath:rules/pricing/")
public class RuleConfig {
}
```

XML-declared rules are regular Spring beans: inject them directly, or look them up through the
`RuleRegistry` just like scanned `@Rule` classes:

```java
Rule rule          = ruleRegistry.getRule("AgeCheckRule");
RuleSet<?> ruleSet = ruleRegistry.getRuleSet("ApplicantChecks");
RuleFlow<?> flow   = ruleRegistry.getRuleFlow("OrderFlow");
```

> The `/new-xml-ruleset` and `/new-xml-ruleflow` Claude Code skills (below) cover the complete
> element grammar, including the parts not shown here.

---

## Metrics

**New in 2.4.0** — with Micrometer on the classpath (`spring-boot-starter-actuator` brings it):

```properties
rulii.metrics.enabled=true
```

| Meter | Measures |
|---|---|
| `rulii.ruleset.time`, `rulii.decisiontable.time`, `rulii.ruleflow.time` | runs, how they ended, and how long they took |
| `rulii.rule.runs` | how often each rule passed, failed, was skipped or threw |
| `rulii.decisiontable.rows` | how often each row matched; `none` when no row did |

Names and exception classes only, never a value. The [documentation](https://rulii.org/spring/metrics/) has the settings and
what the numbers do not count.

---

## Claude Code Skills

This project ships with [Claude Code](https://claude.ai/code) skills that assist with common development tasks.
If you have Claude Code installed, invoke any skill with its slash command from within the project directory.

| Skill | Command | What it does |
|---|---|---|
| New Rule | `/new-rule` | Creates a rulii `@Rule` class with Spring injection — covers declarative and lambda styles, `@Value`, `@Autowired`, `ObjectFactory`, and preConditions |
| New RuleSet | `/new-ruleset` | Full RuleSet builder API — lifecycle hooks, input params, stop conditions, `.validating()` mode, and Spring `@Bean` wiring with `@RuleScan` and `@Qualifier` |
| New RuleFlow | `/new-ruleflow` | Builds a flow in Java: steps, branches, loops, async steps, error handlers and when they must end the flow, and running it in a Spring application |
| New Decision Table | `/new-decision-table` | When a table beats separate rules, cell syntax, hit policies, defaults, and tables in YAML and XML rule files with their rows in place or in Markdown or CSV files |
| New Validation Rule | `/new-validation-rule` | Creates a custom `ValueValidationRule` with its companion builder — covers supported types, `isValid()` logic, violation customisation, and the full checklist |
| New YAML Rules | `/new-yaml-rules` | Declares rules, checks, rule sets and flows in YAML or JSON rule files: loading, quoting, placeholders, shared functions, every flow step, and what start-up errors mean |
| New XML RuleSet | `/new-xml-ruleset` | Declares rules, rulesets, and predefined validators in Spring XML using the rulii namespace — covers SpEL expressions, lifecycle hooks, property placeholders, and `@RuleScan` loading |
| New XML RuleFlow | `/new-xml-ruleflow` | Declares RuleFlows in Spring XML — covers the command grammar (`run`/`bind`/`when`/`for-each`/`scope`), async execution, exception handling, custom commands, and terse attribute forms |
| Write Test | `/write-test` | JUnit 6 + Spring Boot test patterns — recorded runs with assertions, tables of cases and rule coverage (`rulii-test`), `@SpringBootTest` setup, `@RuleScan` wiring, PASS/FAIL/SKIP scenarios, XML rule testing, and Spring message resolution |
| Debug Rule | `/debug-rule` | Diagnostic guide for rules that produce the wrong result — records the run and reads the trace, then covers SKIP (type mismatch), missing bindings, Spring discovery failures, `@Value` injection issues, and tracing |

### Using the skills in your own project

Since you'll typically reference rulii-spring as a dependency rather than working in this repo directly,
copy the skills into your own project's `.claude/skills/` directory:

```bash
cp -r <path-to-rulii-spring>/.claude/skills/new-rule             .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/new-ruleset           .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/new-ruleflow          .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/new-decision-table    .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/new-validation-rule   .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/new-yaml-rules        .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/new-xml-ruleset       .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/new-xml-ruleflow      .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/write-test            .claude/skills/
cp -r <path-to-rulii-spring>/.claude/skills/debug-rule            .claude/skills/
```

Once copied, run `claude` from your project root — skills in `.claude/skills/` are discovered automatically.

### Prerequisites

Install Claude Code:
```bash
npm install -g @anthropic-ai/claude-code
```

---

## Documentation

**[Full documentation at rulii.org](https://rulii.org)**

- [Spring integration docs](https://rulii.org/spring/introduction/)
- [rulii core documentation](https://rulii.org/getting-started/introduction/)
- [Javadoc](https://javadoc.io/doc/org.rulii/rulii-spring/latest)
- [Spring Boot sample project](https://github.com/algox/rulii-samples/tree/develop/spring-boot-sample)
- [All sample projects](https://github.com/algox/rulii-samples)
- [rulii core library](https://github.com/algox/rulii)

---

## Contributing

Contributions are welcome! Please open an issue first to discuss what you'd like to change.

1. Fork the repo
2. Create a feature branch (`git checkout -b feature/my-feature`)
3. Commit your changes
4. Push and open a pull request against `develop`

All PRs must pass the full test suite (`mvn test`) before review.

---

_Licensed under the [Apache 2.0 License]._
