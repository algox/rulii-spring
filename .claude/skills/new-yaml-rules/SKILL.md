---
name: new-yaml-rules
description: Guide for declaring rulii rules, validators, rule sets, rule flows and decision tables in YAML (or JSON) rule files with rulii-spring — file layout, loading via @RuleScan, SpEL and quoting, placeholders, shared functions, flow steps, and what start-up errors mean
user-invocable: true
---

# Declaring rules in YAML

Use this guide when the user wants rules, rule sets, flows or validators in YAML or JSON files. Needs rulii-spring 2.4.
YAML can declare everything the XML namespace can (`/new-xml-ruleset`, `/new-xml-ruleflow`); a new project should start with
YAML. For decision tables see `/new-decision-table`.

---

## 1. Load the files

```java
@Configuration
@RuleScan(yamlLocations = "classpath:rules/")     // every .yaml, .yml and .json file directly in the folder
public class RulesConfig { }
```

A location can also be one file or a pattern (`classpath*:rules/**/*-rules.yaml`). Add `scanBasePackages` to load `@Rule`
classes too: with `yamlLocations` alone, no classes are scanned. YAML, XML and classes share one registry and can refer to
each other. SnakeYAML has to be on the classpath; Spring Boot brings it.

---

## 2. The file

A rule file is a map with these keys, all optional: `scripting`, `defaults`, `imports`, `rules`, `validationRules`,
`validators`, `rulesets`, `ruleflows`, `decisionTables`, and `$schema` for the editor.

```yaml
$schema: https://www.rulii.org/spring/rulii-spring.schema.json
scripting:
  defaultLanguage: el                       # SpEL, the default
defaults:
  category: Orders                          # for everything in the file that names none
  tags: [orders]

rules:
  - name: premiumOrder
    description: Orders from 500 on are premium.
    given: "#ctx.total >= ${orders.premiumFrom:500}"
    then: "#ctx.tier = 'PREMIUM'"
    otherwise: "#ctx.tier = 'STANDARD'"

  - name: welcomeGift
    description: A first order gets a gift and a note.
    preCondition: "#ctx.customer != null"   # false: the rule is skipped, neither passed nor failed
    given: "#ctx.customer.firstOrder"
    then:                                   # several actions run in order
      - "#ctx.gifts.add('mug')"
      - "#ctx.notes.add('Welcome!')"
```

- `name` is the bean name and the registry name. Give everything a `description`: the trace and the explorer show it.
- A rule without `given` always passes.
- `#ctx.total` reads the binding `total`. A name nobody bound reads as `null`, so a condition quietly fails: declare what a
  rule set or flow needs under `params`, and a missing one stops the run with its name.
- `#ctx.tier = '...'` changes the binding `tier`. If nobody bound it, it is made in the scope that is running: assigned
  inside a rule set or a flow, it is gone when that ends.

---

## 3. Quote every expression

This is where most YAML rules go wrong:

| Written | What YAML makes of it |
|---|---|
| `given: #ctx.age >= 18` | nothing: ` #` starts a comment. Start-up fails and says so |
| `given: "#ctx.age >= 18"` | the expression |
| `given: "#ctx.name == 'Ann'"` | double quotes outside, single quotes inside |
| `{ min: ${age.min:18} }` | an error: inside `{ }` a placeholder needs quotes, `"${age.min:18}"` |

A long expression can go below the key with `>` (lines joined) or `|` (lines kept):

```yaml
rules:
  - name: freeShipping
    description: Large orders at home ship free.
    given: >
      #ctx.country == 'CA'
      and #ctx.total >= 100
```

---

## 4. Checks: validators and validation rules

```yaml
rulesets:
  - name: orderChecks
    description: Whether an order can be taken.
    validating: true                        # violations are collected; an ERROR throws a ValidationException
    params:
      - { name: email, type: java.lang.String }
      - { name: quantity, type: java.lang.Integer }
    rules:
      - notBlank: { name: emailGiven, binding: email, errorCode: order.email, errorMessage: An email address is needed. }
      - min: { name: atLeastOne, binding: quantity, min: 1 }
      - max: { name: notTooMany, binding: quantity, max: "${orders.maxQuantity:100}", severity: WARNING }
      - in: { name: countryServed, binding: country, items: [CA, US] }
      - validationRule:                     # a check of your own
          name: giftNeedsNote
          errorCode: order.gift
          errorMessage: A gift needs a note.
          given: "!#ctx.gift or #ctx.note != null"
```

The predefined validators are the ones of the `Validators` class: `notNull`, `notBlank`, `email`, `size`, `min`, `max`,
`decimalMin`, `pattern`, `in`, `past`, `future`... A misspelt one fails at start-up with the list of all of them. There is no
`range`: use `min` and `max`.

---

## 5. Rule sets

A member of `rules` is a rule in place (`rule:`), a check (section 4), or one declared elsewhere: `beanRef: <name>` for any
rule bean, `classRef: { class: com.acme.MyRule }` for a `@Rule` class.

```yaml
rulesets:
  - name: orderDiscount
    description: The first discount that applies.
    params:
      - { name: total, type: java.math.BigDecimal }
      - { name: member, type: java.lang.Boolean, required: false, defaultValue: "false" }
    rules:
      - rule: { name: memberDiscount, description: Members get 10 percent., given: "#ctx.member", then: "#ctx.percent = 10" }
      - rule: { name: largeDiscount, description: Large orders get 5 percent., given: "#ctx.total > 1000", then: "#ctx.percent = 5" }
    stopCondition: "#ctx.ruleSetStatus.anyPass"
    resultExtractor: "#ctx.percent"
```

The other hooks have the names of the builder: `preCondition`, `initializer`, `finalizer`, `errorHandler`.

---

## 6. Flows

```yaml
scripting:
  init: T(com.acme.Money)                   # its public static methods become functions: #percentOf(...)

ruleflows:
  - name: orderQuote
    description: Checks an order and works out the price.
    params:
      - { name: total, type: java.math.BigDecimal }
    commands:
      - run: { beanRef: orderChecks }
      - bind: { name: percent, expr: "0" }
      - run: { beanRef: orderDiscount }
      - bind: { name: price, expr: "#ctx.total - #percentOf(#ctx.total, #ctx.percent)" }
      - when:
          condition: "#ctx.price > 500"
          then:
            - execute: "#ctx.notes.add('Ask for a signature')"
          otherwise:
            - execute: "#ctx.notes.add('Leave at the door')"
      - forEach:
          item: line
          source: "#ctx.lines"
          commands:
            - execute: "#ctx.packed.add(#ctx.line)"
    onException:                            # any failure of a step
      - execute: "#ctx.notes.add('Failed: ' + #ctx.ex.message)"
      - exit                                # without exit the flow goes on with the next step
    returning: "#ctx.price"
```

| Step | Forms |
|---|---|
| `run` | `{ beanRef: name, as: result }`; `{ name: name }` looks it up in the registry when it runs |
| `bind` | `{ name: n, value: text }`, `{ name: n, expr: "..." }`, `{ name: n, ref: someBean }` |
| `apply` | `{ as: n, expr: "..." }` |
| `execute` | `"..."` or `{ expr: "...", onException: [...] }` |
| `when` | `condition`, `then`, `otherwise` |
| `forEach` | `item`, `source`, `commands`, `stopCondition` |
| `scope` | `name`, `commands`: bindings made inside are gone after it |
| `asyncRun`, `await`, `awaitAll` | `{ beanRef: slowFlow, as: f }`, then `- await: { name: f, timeout: 5, unit: seconds }`; read it with `#ctx.f.get()` |
| `exit` | ends the flow |

`onException` is a list of steps, or `{ exception: com.acme.MyException, commands: [...] }`, on a step or on the flow.
**A handler does not stop the flow: end it with `exit` when the next steps make no sense.**

---

## 7. Use them

```java
@Service
public class QuoteService {

    private final RuleFlow<BigDecimal> orderQuote;

    public QuoteService(@Qualifier("orderQuote") RuleFlow<BigDecimal> orderQuote) {
        this.orderQuote = orderQuote;
    }
}
```

Inject `Rule`, `RuleSet<?>`, `RuleFlow<?>` or `DecisionTable` by name. Take a result from the run itself (`returning`,
`resultExtractor`). To read an assigned value in the caller instead, bind the name before the run.

---

## 8. When the application does not start

A mistake in a rule file stops the start-up and names the file and line.

| Message | Meaning |
|---|---|
| `Unknown key [ruleSets]; a rule file has the keys ...` | the keys are case-sensitive: `rulesets`, `ruleflows`, `decisionTables` |
| `Unknown key [condition] in rule; allowed: ...` | a key of another element; a rule has `given` |
| `Unknown item [range] in [rules]; allowed: ...` | no such validator |
| `[given] is empty. Quote a script that starts with #` | section 3 |
| `Expression [#ctx.a >] @7: ... Problem parsing right operand` | the SpEL of that rule |
| `No bean named 'nobody' available` | `beanRef` to a name that is in no loaded file: is its folder in `yamlLocations`? |

---

## Common Mistakes

| Mistake | Fix |
|---------|-----|
| An expression without quotes | Quote it: ` #` starts a comment in YAML (section 3) |
| The caller does not see `then: "#ctx.discount = 10"` | Nobody had bound `discount`, so it lived in the rule set's scope. Bind it before the run, or return it |
| A misspelt binding, `#ctx.totl` | It is `null`, not an error. Declare `params`, and test the rule |
| `validating` left out | A failing check then throws "RuleViolations not defined" |
| Expecting a flow to stop at its `onException` | It goes on with the next step: add `exit` |
| Rule logic repeated in several scripts | A static method, `init: T(com.acme.Money)`, called as `#percentOf(...)` |
