# Changelog

## [2.4.0] (unreleased)

Built against rulii `2.4.0`.

### Validation services

- **`@ValidationService` interfaces are beans** (needs rulii-bean-validation 1.2.0). The scan that finds `@Rule` classes, with `@RuleScan` or without, also finds interfaces annotated with `@ValidationService` and registers a bean for each, named after the interface. Inject it and call a method to validate its arguments: `void` methods throw a `ConstraintViolationException`, methods returning `BeanValidationResult` return the violations. A method that cannot do what it says fails start-up, as does an interface found while `rulii.validation.enabled=false`. `@Profile` and `@Conditional` on the interface are honoured. A `@RuleScan` with file locations only scans no packages, so it finds none.

### Rule files

- **YAML and JSON rule files.** `YamlRuleReader` reads rules, validation rules, validators, rule sets and rule flows from `.yaml`, `.yml` and `.json` files, with everything the XML namespace can declare, through the same parsers. Keys are the XML names in camelCase; flow bodies are `commands`. Unknown keys, missing required attributes, empty scripts and values of the wrong type (a boolean, a whole number or a comma list of them, one of a set; `${...}` placeholders allowed where the XML schema allows them) are errors naming the file and line, as XML gets from its schema (a script that starts with an unquoted `#` is a YAML comment, so it reads as empty: quote it). A flow's `returning: {}` returns its context; an empty or commented-out `returning:` is an error, as for any script. XML files imported from YAML honour `<beans profile="...">` against the application's active profiles, as `xmlLocations` does (`YamlRuleReader` takes the `Environment`; given an application context it uses the context's). Needs SnakeYAML, which Spring Boot applications already have.
- **`@RuleScan(yamlLocations = ...)`.** Loads YAML and JSON rule files from a folder (its `.yaml`, `.yml` and `.json` files), a file, or a pattern, as `xmlLocations` does for XML. Classes load first, then XML, then YAML, and references between them work in any direction. A YAML or JSON file reached more than once (by two locations, scanned and imported, or imported by two files) is loaded once, under its scan label. With only file locations declared (XML, YAML or both), no class scan runs. A missing file, or a file that is not YAML or JSON, fails startup. Applications without SnakeYAML that use classes or XML are unaffected; declaring `yamlLocations` without it fails startup with a message naming the dependency.
- **JSON Schema for rule files.** `rulii-spring.schema.json` ships in the jar (`org/rulii/spring/definition/`) and will be published at `https://www.rulii.org/spring/rulii-spring.schema.json`. Attributes the XML schema types as boolean take YAML's forms (`yes`, `on`, ...) and the XML schema's `1` and `0`; everywhere else a value is read as written (`NO`, `off` and `yes` stay as they are). Editors that read JSON Schema (VS Code, IntelliJ) complete keys and flag unknown keys, missing names and values outside the allowed set. Point a YAML file at it with `# yaml-language-server: $schema=...` on its first line; a JSON file may carry a top-level `"$schema"` key, which the reader ignores. The schema is generated from the reader's own specification, and a test keeps that specification equal to the XML schema.
- **Five more restricted values checked in YAML.** `normalization` (codePointLength), `letterCase` (uuid), `processingDirection` (mod11Check) and `type` (ean, isbn) are now checked when the file is read, as the XML schema does for XML.
- **`RuleRegistrarMetaInfo` gains `yamlLocations()` and `yamlFiles()`.** The existing three- and four-argument constructors still work. Code that takes the record apart with a record pattern needs the two new components.

### Scripting

- **Init scripts in rule files.** `<r:init>` inside `<r:scripting>`, and `init` under `scripting` in YAML and JSON, declare common functions for a script language: as text, or from a `file` (relative to the rule file, `classpath:` or `file:`). They are added before anything declared in a rule file is built, whichever file declares them, so a rule of a rule file run while the application starts can call them too; a script built in Java code at start-up may run before them. All init scripts of the language are taken out when the context closes. One that does not work fails start-up with the file and line. `${...}` in the script, also in a `file`, is a Spring placeholder: write a JavaScript template literal's as `\${...}`.
- **Init scripts for SpEL.** `T(com.acme.Prices)` as an init script of `el` makes the public static methods of the class callable by name: `#round2(price)`. A class with an overloaded static method, one of a name already taken, or no public static method at all is refused.

### Decision tables

- **Decision tables in rule files** (rulii 2.4.0's `org.rulii.decisiontable`). XML `<rulii:decisionTable>` and YAML/JSON `decisionTables:` declare a table: `hitPolicy` (FIRST, the default, UNIQUE or COLLECT), `noMatch` (EMPTY, the default, or ERROR), `<input>` columns (`name`, `type`, and `binding` or `expr` to read another binding or a script; `allowedValues`: a value holding a comma cannot be an allowed value, as the list is comma-separated in XML and YAML alike), `<output>` columns (`default`, `allowedValues`), the rule set hooks (`param`, `pre-condition`, `initializer`, `finalizer`, `error-handler`; the hit policy supplies the stop condition and the result extractor), and `<rows>`: a pipe grid as the element's text (a YAML block), or `file=` (`rows: { file: ... }`) naming a pipe grid or `.csv` file relative to the declaring file, or with `classpath:` or `file:`. The rows file is named as written, relative to the declaring file's name, so a row's source reads the same on every machine and a `.csv` file is read as CSV however the rule file was found (folder or pattern scan, `file:`). Other locations, URLs among them, are refused: a table is read once, at start-up. `${key:default}` placeholders resolve in literal cells and output defaults through the scripts' resolver, so `rulii.scripts.resolvePlaceholders=false` turns both off; `= script` cells and input scripts default to the file's script language (`language=` on the table overrides it). A table is a `RuleSet` bean, in the `RuleRegistry` with the other rule sets, and a flow runs it like one (`<run bean-ref="shippingFee" as="quote"/>`). Errors name the file and line: an input given both `binding` and `expr` or rows given twice when the file is read, a bad cell (with the row's own line, inline or in its file) or a missing rows file when the table is built. The XSD, the YAML key table and the JSON Schema include it.

### Metrics

- **Metrics of the rules, through Micrometer.** `rulii.metrics.enabled=true` counts and times the runs of rule sets, decision tables and rule flows (`rulii.ruleset.time`, `rulii.decisiontable.time`, `rulii.ruleflow.time`, by name and outcome: success, skipped, invalid, handled, error) and counts those of single rules (`rulii.rule.runs`: pass, fail, skipped, error) and which rows of a decision table matched (`rulii.decisiontable.rows`), in the application's `MeterRegistry`. Single rules are timed on request (`rulii.metrics.ruleTimes=true`); `rulii.metrics.rules=false` leaves rules and rows out; `rulii.metrics.maxNames` (1000) limits the names. Names and exception classes only, never a value. Micrometer is an optional dependency; Spring Boot Actuator brings it. Off by default. In code: `RuleMetrics.builder().with(meterRegistry).start()`.

### Converters

- **Behaviour change: a rulii `Converter` bean of exactly the types of a built-in converter is used.** The built-in converters read from `CharSequence`, so a `Converter<CharSequence, LocalDate>` bean, for example, was replaced by the built-in one without a word; one declared from `String` always worked. Custom converter beans now come first in every case, as documented. The fix is in rulii 2.4.0.

### Sources

- **A rule in an imported XML file reports its own file.** A rule, rule set or rule flow in a file reached through `<import>` from an `@RuleScan(xmlLocations)` file reported the scanned file's name with a line of the imported one. It now reports the imported file: `classpath:rules/discounts.xml` when the scan names a file, the full path when it names a folder or a pattern.

### Rule flows

- **Behaviour change: a `ContainerCommand` bean shared by the steps of two rule flows fails at start-up.** A container holds one body, so with a singleton bean both flows silently ran the body of the flow built last. The error is the one two steps of a single flow already gave, and names the remedy: declare the bean with `@Scope("prototype")`. A container bean that already has a body of its own (set in Java) can no longer be given another in a rule file.

### Breaking changes

- **`org.rulii.spring.xml` is now `org.rulii.spring.definition`**, as the package reads YAML and JSON as well as XML. Java code that uses one of its classes needs the new package: `RuleFactoryBean`, `RuleSetFactoryBean`, `RuleFlowFactoryBean`, `ValidationRuleFactoryBean`, `PredefinedValidationRuleFactoryBean`, `XmlSource`, `XmlSourceExtractor`, `LineTrackingDocumentLoader`, `ScriptExpression`, `RuleFlowCommandDefinition` and `RuliiNamespaceHandler`. The old names are not kept: an XML `<bean class="org.rulii.spring.xml.…">` or a `spring.handlers` entry of your own naming the old handler fails at start-up. Rule files are not affected: the `<r:...>` namespace, rulii-spring's own `spring.handlers`, both XSD locations (`classpath:org/rulii/spring/xml/rulii-spring.xsd`, `https://www.rulii.org/spring/rulii-spring.xsd`), `@RuleScan`, `@ImportResource` and `getDefinition().getSource()` work as before.
- `LineTrackingDocumentLoader.LINE_NUMBER_KEY`, the DOM user-data key of an element's line, is `org.rulii.spring.definition.lineNumber` (was `org.rulii.spring.xml.lineNumber`).
- `RuleRegistrarMetaInfo` has two more components (`yamlLocations`, `yamlFiles`): a record pattern that takes it apart needs them.

## [2.3.0]

Built against rulii `2.3.0`; the optional `rulii-bean-validation` dependency is `1.1.0`.

### From rulii 2.3.0

- **Jakarta EL written as `${...}` works (#2).** A `jakarta-el` script (an `@Expr` or `@Bind(expr = ...)` of rulii-bean-validation, an XML rule script, a script built in code) is no longer run through the property placeholder resolver, which took `${...}` for a Spring placeholder and failed with `PlaceholderResolutionException`. Behaviour change: a property placeholder inside a `jakarta-el` script is no longer resolved; pass the value in as a binding. Every other language is unchanged.
- **Behaviour change: a flow-level `<r:on-exception>` recovers the failed step and the flow continues** with the next top-level step; up to 2.2.0 the flow ended after the handler. A failure inside `<r:when>`, `<r:for-each>` or `<r:scope>` abandons the rest of that container and the flow resumes after it. End the handler with `<r:exit/>` to keep the old behaviour.
- **Behaviour change: `<r:decimal>` no longer accepts leading or trailing spaces** unless `allowSpace="true"`.

The rulii change log has the full list.

### Bean Validation

- **Bean Validation on rulii is now opt-in (breaking).** `rulii-bean-validation` is an optional dependency of rulii-spring and no longer comes with it. Add `org.rulii:rulii-bean-validation` to make rulii the application's `Validator`; adding it is the switch. `rulii.validation.enabled=false` turns it off again while the dependency stays, and the `Validator` bean is then pinned to Hibernate Validator. Upgrading from 2.2: add the dependency to keep validating with rulii. Setting `rulii.validation.enabled=true` without the dependency does nothing and logs a warning at startup.
- **JPA is not affected.** While Hibernate Validator is on the classpath, JPA goes on validating entities with it, whatever the dependency order: the new auto-configuration `org.rulii.spring.validation.JpaValidationConfig` hands JPA the factory Hibernate would build for itself with Hibernate Validator alone on the classpath (Spring Boot does not hand its `Validator` to JPA, so in 2.2 the provider JPA used depended on the order of the dependencies). `@Validate` and `@Expr` on an entity are not checked at persist time; validate the entity through the `Validator` bean before saving. An application that removes Hibernate Validator has JPA validate with rulii.
- `org.rulii.spring.validation.BeanValidationOptOutConfig` is renamed `HibernateValidatorConfig`.

### XML

- **All 48 built-in validators have an XML element.** The eleven validators added in rulii 2.2.0 had none: `uniqueElements`, `normalized`, `codePointLength` (`min`, `max`), `uuid`, `durationMin` (`min`), `durationMax` (`max`), `luhnCheck`, `mod10Check`, `mod11Check`, `ean` and `isbn` are new elements, usable on their own and inside a rule set's `<r:rules>`, with the same common attributes as the other 37. `durationMin` and `durationMax` take an ISO-8601 duration, as `java.time.Duration.parse` reads it (`PT30M`, `PT8H`, `P2D`).
- **Every setting of a validator's builder is an optional attribute**, named after the builder method; up to 2.2.0 only `caseSensitive` on `pattern` was. On the elements that existed: `allowSpace` (`alpha`, `alphaNumeric`, `decimal`, `numeric`), `inclusive` (`decimalMin`, `decimalMax`), `allowLocal`, `allowTopLevelDomain`, `anyDomain`, `pattern`, `flags` (`email`), `protocol`, `host`, `port`, `regexp`, `flags` (`url`) and `flags` (`pattern`). On the new ones: `form` (`normalized`), `normalization` (`codePointLength`), `allowEmpty`, `allowNil`, `versions`, `variants`, `letterCase` (`uuid`), `inclusive` (`durationMin`, `durationMax`), `startIndex`, `endIndex`, `checkDigitIndex`, `ignoreNonDigitCharacters` (`luhnCheck`, `mod10Check`, `mod11Check`), `multiplier`, `weight` (`mod10Check`), `threshold`, `treatCheck10As`, `treatCheck11As`, `processingDirection` (`mod11Check`) and `type` (`ean`, `isbn`). On every element: `failOnNull` (false skips the rule for a null value; `notNull`, `notBlank` and `notEmpty` accept true only, as in Java) and `valueName`. None declares a schema default, so a setting left out keeps the builder's default and existing XML is unaffected. A switch without an argument in Java (`allowSpace()`) is a boolean, an enum setting takes the Java constant names (checked by the schema), `versions` and `variants` are comma-separated numbers, and `flags` is a comma-separated list of `java.util.regex.Pattern` flag names (`flags="MULTILINE,DOTALL"`), combined with `caseSensitive` on `pattern` as in Java. Text and number settings accept `${...}` properties. A value that cannot be converted fails at startup naming the rule and the attribute. Not available in XML: `param(name, value)` / `params(map)`, the extra violation parameters, which have no attribute form.
- `PredefinedValidationRuleFactoryBean.TYPES` lists 48 elements, and the new `OPTIONS` (per element) and `COMMON_OPTIONS` list the settings. `PredefinedValidatorTypesTest` now compares them with rulii itself: every factory method of `Validators` must have an element, and every setting method of a validator's builder must be an attribute in the XSD, so a validator or a setting added in rulii fails the build until the XML has it.

### Build

- The jar manifest now carries the default implementation and specification entries (`Implementation-Title`, `Implementation-Version`, `Implementation-Vendor`), so the rulii-spring version can be read at runtime through `Package.getImplementationVersion()`, as rulii 2.3 does for its own jar.

## [2.2.0]

### Bean Validation

Built against rulii `2.2.0`.

- **rulii-bean-validation is the application's Bean Validation provider.** `org.rulii:rulii-bean-validation` is now a dependency of this module, and the new auto-configuration `org.rulii.spring.validation.BeanValidationConfig` defines the `defaultValidator` bean before Spring Boot's validation auto-configuration would: a `LocalValidatorFactoryBean` pinned to `RuliiValidationProvider`, so the rulii provider is selected whatever the classpath order (the Jakarta bootstrap otherwise takes the first provider it finds, and Boot's validation starter brings Hibernate Validator). The provider's configuration receives the Spring `RuleRegistry` (a `@Validate` name is a bean name), the Spring `RuleContextOptions`, every `ConstraintMapper` and `ValueExtractor` bean, and the property `rulii.validation.failFast`; Boot's `ValidationConfigurationCustomizer` beans are applied after that, and Boot's method validation post-processor works unchanged. The unwrapped `BeanValidator` is a bean too. Requires Boot's `spring-boot-validation` module, which the validation starter brings.
- **Upgrading from 2.1: your `Validator` changes provider.** A Boot application that validated with Hibernate Validator validates with rulii after this upgrade, with nothing else changed. Violations, paths and messages are meant to come out the same (the rulii-bean-validation migration guide lists the differences); exclude `hibernate-validator` from the validation starter once you are happy. To stay on Hibernate Validator for now, set `rulii.validation.enabled=false`: `org.rulii.spring.validation.BeanValidationOptOutConfig` then defines the `defaultValidator` bean pinned to Hibernate Validator, with Boot's message interpolator and customizers, so the opt-out is deterministic although two providers are on the classpath. Without Hibernate Validator the opt-out leaves the bean to Boot, which bootstraps rulii's provider without the Spring wiring.
- **`rulii.script.defaultLanguage` from the Spring `Environment`.** The `ScriptProcessorManager` bean now takes the default scripting language from that property in `application.properties`, as it takes it from the system property of the same name, so `@Expr` and script rules that name no language get it from configuration.

### XML

- **Result type on `<ruleset>` and `<ruleflow>`.** rulii 2.2 records a formal result type in a rule set's and a flow's definition (`org.rulii.model.ResultType`), derived from the result extractor when the author does not state it. A script extractor cannot declare its return type, so the XML namespace lets you state it: `type="com.example.Total"` on `<result-extractor>` or `<returning>`, or `result-type="com.example.Total"` on the parent element (one or the other; both is a parse error with the XML location). The name is loaded through the context class loader; an unknown class fails the bean with an `UnrulyException` naming the ruleset or flow. On a flow the type needs a returning expression, since a flow without one returns its `RuleContext` (rulii rejects the combination at `build()`). Existing XML is unchanged: a ruleset without an extractor reports `RuleSetExecutionStatus`, a script extractor reports its type as unknown. `RuleSetFactoryBean` and `RuleFlowFactoryBean` gain `setResultTypeName(String)`.

## [2.1.0]

### Introspection support for rulii-explorer

Built against rulii `2.1.0`, whose rules, rule sets and rule flows now describe themselves. rulii-spring adds the Spring-side provenance.

- **XML file and line on every bean definition.** Bean definitions registered from `@RuleScan(xmlLocations)` files carry an `XmlSource` (the `Resource` and the 1-based line of the element's start tag) as their `BeanDefinition.getSource()`, and the defining resource as their resource description. This covers top-level rules, validation rules, predefined validators, rule sets and rule flows, and the auto-named beans for inline rules and `<r:class-ref>`. The reader parses with a `LineTrackingDocumentLoader` (Spring's DOM parse plus a non-validating SAX pass that records lines) and an `XmlSourceExtractor`; both are public for readers you set up yourself. XML loaded another way (`@ImportResource`, `<import>`) keeps the file but has no line.
- **XML-built artifacts report the file and line as their `SourceDefinition`.** Every factory bean (`rule`, `validationRule`, the predefined validators, `ruleset`, `ruleflow`, and `class-ref`) reads its own bean definition's `XmlSource` and passes it to the builder's new `source(...)` method, so `getDefinition().getSource()` gives `classpath:rules/order.xml` and the line instead of a Spring framework frame. `XmlSource` gains a `location` label: for `@RuleScan` folder scans it is the folder plus file name as declared (`classpath:rules/order/pricing.xml`), stable across machines, rather than the absolute file URL the scan resolved.
- **`RuleRegistrarMetaInfo.xmlFiles()`** lists the XML files the declared locations resolved to and that were loaded, in load order, using the same location labels. The record has a new 4-component canonical constructor; the 3-argument one is kept.
- **`SpringRuleRegistry.getNames()`** (required by rulii 2.1) returns the sorted bean names of every `Runnable` bean, including ancestor bean factories.
- **`<r:param description="...">`** is kept: it reaches `InputParameter.description()` on rule sets and rule flows. `RuleSetFactoryBean.InputParameterDefinition` gains a 5-argument constructor and `getDescription()`.
- **Category and tags in XML.** Every artifact element (`rule`, `validationRule`, the predefined validators, `ruleset`, `ruleflow`, and inline rules) takes `category="Pricing/Discounts"` and `tags="vip, discount"`, which reach rulii 2.1's `Categorized.getCategory()` and `getTags()` on the rule, rule set and rule flow definitions. A file-level `<r:defaults category="..." tags="..."/>` applies to every artifact in that file, like `<r:scripting>`: an element's `category` replaces the default, its `tags` are added to the default's. Both are descriptive only.
- **Flow definitions name what the XML names.** `<r:context ref="x">` is reported by `RuleFlowDefinition.getContextLabel()` as `x`; `<r:bind ref="x">` steps report `x` as the label of their `CommandInfo.Bind` (with the bound names and kind, as before). Script binds (`<r:bind name="n">expr</r:bind>`) are `CommandInfo.Apply` steps with `as = n` and the expression text.

### Bean lifecycle

- **Closing a child context no longer shuts down the parent's rule infrastructure.** Spring republishes a child context's `ContextClosedEvent` to its parent, so `SpringRuleRegistry` and `SpringObjectFactory`, which released their bean factory from a `ContextClosedEvent` listener, went dead in the parent as soon as any child closed (Spring Cloud bootstrap, `SpringApplicationBuilder.child()`, `@ContextHierarchy`). Both are now `DisposableBean`s and release from their own container's destroy callback.
- **The async pool shuts down with the context.** The `rulii.executorService` bean is now a `RuleExecutorService` (same fixed size, bounded queue of 1000 and caller-runs policy as before, threads named `rulii-exec-N`). On context close it stops accepting work, waits up to `rulii.executor.awaitTerminationSeconds` (default 10) for running and queued rules to finish, then interrupts what is left. The plain `shutdown()` it used before let a stuck rule keep the pool's non-daemon threads, and with them the context's class loader, alive indefinitely. The bean is `@ConditionalOnMissingBean(name = "rulii.executorService")`, so an application's own bean of that name still wins.
- **Script processor factories are unregistered when the context closes.** `ScriptProcessorFactory` beans are registered with the JVM-wide `ScriptProcessorManager` by a new `ScriptProcessorFactoryRegistration` bean (replaceable with your own) and taken out again on destroy through rulii 2.1's `ScriptProcessorManager.unregister(factory)`. Previously a closed context stayed reachable from the manager through its factories (injected collaborators, the bean class loader), which matters for test suites, DevTools restarts and redeploys. Removal is by identity: a factory a newer context has since registered under the same language is left alone, and names this context had displaced fall back to service-loader discovery.
- `SpringConverterAdapter` caches `TypeDescriptor`s in a `ConcurrentReferenceHashMap`, so the cache no longer pins types from unloaded class loaders.

## [2.0.0]

### rulii 2.0 Upgrade

- Built against rulii `2.0.0` — registry null-return contract, executor service support, and tracer listener wiring adopted throughout
- New `rulii.executorService` bean — bounded thread pool (queue of 1000, caller-runs policy) used for async rule/flow execution; tied to the context lifecycle. **Overridden by NAME**: define a bean named `rulii.executorService` (unrelated `ExecutorService` beans are deliberately ignored)
- `Tracer` auto-configuration registers `RuliiListener`, `RuleListener`, `RuleSetListener`, and `RuleFlowListener` beans found in the context; each listener bean is registered exactly once even when it implements multiple listener interfaces

---

### New Feature: RuleFlow Integration (`org.rulii.spring.xml`, `org.rulii.spring.registry`)

RuleFlows are first-class citizens of the Spring integration:

- `SpringRuleRegistry.getRuleFlow(name)` / `getRuleFlows()` — flows declared as beans are discoverable like rules and rulesets
- Registry lookups inside flows (`run(nameInRegistry)` / `run(Class)`) resolve against the Spring registry at execution time; `asyncRun` uses the Spring-configured executor
- **Full `<r:ruleflow>` XML namespace** mirroring the `RuleFlow.builder()` DSL — script expressions substitute the builder's lambdas:
  - Commands: `bind` (literal `value`, Spring `ref`, or script expression), `run` / `async-run`, `apply`, `execute`, `when`/`then`/`otherwise`, `for-each` (with `source` and optional `stop-condition`), `scope`, `exit`, `await` / `await-all` / `await-any` (`names="a,b"`, `timeout` + `unit`), `then-run` continuations, `on-exception` handlers (step-level and flow-level; the caught exception is bound as `ex`), `finalizer`, `returning`
  - Run targets — exactly one of: `bean-ref` (Spring bean, resolved at wiring time), `name` (RuleRegistry lookup at execution time), `class` (registry lookup by rule class at execution time)
  - `async-run` supports `context-mode` (`shared` | `immutable`)
  - Escape hatches: `<r:context ref="..."/>` (a `Consumer<RuleContextBuilder>` bean) and `<r:command ref="..."/>` (a custom `RuleFlowCommand` bean; with a nested command body the bean must be a `ContainerCommand` — retry, parallel, etc. — and receives the parsed body; reusing one container instance for several bodies fails fast, use `@Scope("prototype")`)
  - Java-only (no XML form): inline `context(...)` lambdas and `asyncRun(...).withContext(RuleContext)`
- New types: `RuleFlowFactoryBean`, `RuleFlowBeanDefinitionParser`, `RuleFlowCommandDefinition`
- Note: flow bindings live in the flow's own scope, which is removed after execution — export observable state via `#ctx.x = ...` writes to pre-bound bindings or via `returning`

---

### New Feature: Environment Placeholders in Script Text

- Script text — any language, XML-declared or programmatic `Script.builder()` — may contain `${property:default}` placeholders, resolved once at compile time against the Spring environment with `@Value` semantics: `:default` fallbacks, fail-fast on a missing key (naming the placeholder), `\${...}` escaping
- Wired by `ScriptTextResolverConfigurer` (a `BeanFactoryPostProcessor`, active before any singleton instantiates); resolution delegates to the bean factory's embedded value resolver with an `Environment` fallback
- Overridable: subclass `ScriptTextResolverConfigurer` (override `createResolver`, register as a static `@Bean`); disable entirely with `rulii.scripts.resolvePlaceholders=false`
- Caveat: languages where `${}` is native syntax (Groovy GStrings) need escaping

---

### New Feature: Terse Expression Attributes (XML)

Condition, single-action, and function child elements now have equivalent attributes — a simple rule collapses to a one-liner:

```xml
<r:rule name="ApproveRule" given="#ctx.total >= 100"
        then="#ctx.approved = true" otherwise="#ctx.approved = false"/>
```

- `given` / `pre-condition` / `then` / `otherwise` on `<r:rule>`; `given` on `<r:validationRule>`; `pre-condition` / `stop-condition` / `initializer` / `finalizer` on `<r:ruleset>`; `condition` on ruleflow `<r:when>`; `source` / `stop-condition` on `<r:for-each>`; `finalizer` / `returning` on `<r:ruleflow>`
- The attribute form uses the file's default scripting language (`language` overrides need the element form); declaring both forms is a parse error; the `then` attribute covers the single-action case only

---

### Correctness & Hardening Pass (all packages)

#### `@RuleScan` / Auto-Configuration
- Classpath scanning honors the running application's `Environment` and `ResourceLoader` — `@Profile` / `@Conditional` on rule classes are respected (class scan and XML `<beans profile="...">` sections alike)
- `xmlLocations` accepts three forms — folder (`classpath:rules/pricing/`, upgraded to `classpath*:`), explicit file (fails fast when missing), and pattern (used as-is)
- `xmlLocations`-only `@RuleScan` is truly XML-only (no silent scan of the config class's package); a bare `@RuleScan` — or direct `@Import(RuleRegistrar.class)` — falls back to the importing class's package
- Rule-name collisions fail fast with both class names and an `@Rule(name=...)` remedy; the same class rediscovered via overlapping packages is skipped
- Multiple `@RuleScan` configurations merge into a single injectable `RuleRegistrarMetaInfo` (now `List<String>`-based with value semantics)
- An application-supplied `ObjectFactory` bean is honored by scanned rules regardless of its bean name

#### XML Namespace
- `spring.schemas` maps the `https://` schema URL — validation resolves the bundled XSD offline (no network fetch at startup)
- Duplicate inline rule names inside rulesets fail at parse time with the XML location and a `<bean-ref>` remedy (previously the wrong rule silently ran)
- `<r:scripting defaultLanguage="...">` is scoped to its file and position-independent (previously leaked across files in parse order)
- Empty expressions and missing validator value sources are reported at parse time with the file/element location
- Predefined validators accept the documented text-body form (`<r:email>#ctx.email</r:email>`); child-element text (e.g. `<r:item>`) is never mistaken for an expression
- `xs:boolean` attributes honor the full lexical space (`caseSensitive="1"`, `required="1"`)
- `<r:class-ref>` classes load lazily via the container's bean class loader
- Inline and top-level `<r:rule>`/`<r:validationRule>` share one parse routine and cannot drift; the 37 predefined validator elements are driven by a single list (`PredefinedValidationRuleFactoryBean.TYPES`)

#### SpEL Scripting
- Property navigation into binding values works (`#ctx.person.name`, not just `getName()`), and bare-name expressions resolve against the bindings root (`order.total >= 100`)
- Absent bindings read as `null` consistently — guard expressions like `#ctx.x != null` are reliable
- Reads carry the binding's declared type (generics-aware conversion); the declared script return type is applied via SpEL conversion
- Custom-named `SpelScriptProcessorFactory` instances compile scripts under their own language name; `isAvailable()` reports `false` when `spring-expression` is absent
- A wrong-language script produces a diagnostic `EvaluationException` instead of a raw `ClassCastException`
- Trust model documented: expressions run with full `StandardEvaluationContext` power — treat rule expressions as trusted code

#### Service Adapters / `RuleConfig`
- **Converter precedence**: custom rulii `Converter` beans → the Spring `ConversionService` bridge → rulii's built-in defaults — application-registered Spring converters are finally honored for types the built-ins also cover; toggle key fixed to `rulii.converters.registerDefaults`
- `SpringRuleRegistry`: cached per-type bean-name lookups (no more full context scans per lookup), parent-context-aware enumeration, metadata-based type checks, `getRuleFlows()` support
- `SpringObjectFactory`: honors `isUseCache` (stateless strategies created once, not per execution) and wraps Spring failures in `UnrulyException` per the contract
- `SpringEnvironmentMessageResolver`: `MessageSource`-first (locale-aware, standard i18n bundles) with `Environment` fallback; null-code and unresolvable-placeholder safe
- `SpringConverterAdapter`: Spring conversion failures wrapped in rulii's `ConversionException`; `TypeDescriptor`s cached
- `SpringContextBindingLoader`: works against real contexts — resolves types from metadata (never instantiates; `@Lazy` safe) and skips non-bindable bean names
- Optional `Clock` and `Locale` beans are honored by `ruleContextOptions` (deterministic time in tests)

### Breaking Changes
- `RuleRegistrarMetaInfo` components changed from `String[]` to `List<String>` (value-based equality)
- `xmlLocations`-only `@RuleScan` no longer scans the config class's package
- Converter lookup order changed (Spring `ConversionService` now wins over rulii built-ins for pairs both handle)
- `SpringConverterAdapter` throws rulii `ConversionException` instead of Spring's conversion exceptions
- `ResolvableTypeDescriptor` removed (Spring's `TypeDescriptor(ResolvableType, ...)` constructor is public)
- Registry enumeration (`getRules()` etc.) now includes ancestor bean factories, matching by-name lookups

---

## [1.2.0]

### Spring Expression Language (SpEL) Scripting Support (`org.rulii.spring.script.el`)

#### Core SpEL Components
- `SpelScript<T>` — `Script<T>` implementation backed by a SpEL expression string; stores language name (`"el"`), expression text, and parameters
- `SpelScriptCompiler` — compiles a `SpelScript` into a reusable `Expression` via Spring's `ExpressionParser`; caches compiled expressions for reuse
- `SpelScriptProcessor` — `ScriptProcessor` implementation that evaluates a compiled SpEL `Expression` against a `RuleContext`; exposes the bindings map into the evaluation context via `BindingAccessor`
- `SpelScriptProcessorFactory` — `ScriptProcessorFactory` SPI implementation; registers `SpelScriptProcessor` under the language name `"el"` and is auto-discovered at startup via `META-INF/services`
- `BindingAccessor` — Spring `PropertyAccessor` implementation that bridges rulii `Bindings` into SpEL's `EvaluationContext`; allows expressions to reference bindings by name (e.g. `#ctx.age`)

#### RuleConfig / BeanNames Updates
- `RuleConfig` now creates and registers a `SpelScriptProcessorFactory` bean and wires a `ScriptProcessorRegistry` into `SpringEnabledRuleContextOptions`
- `BeanNames` updated with constants for scripting-related beans

---

### XML Namespace — Declarative Rule Definition (`org.rulii.spring.xml`)

#### Namespace Handler
- `RuliiNamespaceHandler` — Spring `NamespaceHandlerSupport` that registers all element parsers for the `http://www.rulii.org/schema/rulii` namespace (prefix `r:`); default expression language is `"el"` and is configurable via `<r:scripting defaultLanguage="..."/>`

#### Element Parsers
- `ScriptingBeanDefinitionParser` — parses `<r:scripting>` to set the default expression language on the namespace handler
- `RuleBeanDefinitionParser` — parses `<r:rule>` elements; supports `pre-condition`, `given`, `then` (repeatable), and `otherwise` child elements containing script expressions
- `RuleSetBeanDefinitionParser` — parses `<r:ruleset>` elements; supports typed `<r:param>` declarations with optional `<r:default-value>`, lifecycle hooks (`pre-condition`, `initializer`, `stop-condition`, `finalizer`), `<r:rules>` child collection, `result-extractor`, and `error-handler`
- `ValidationRuleBeanDefinitionParser` — parses `<r:validationRule>` elements for inline script-based validation rules
- `PredefinedValidationRuleBeanDefinitionParser` — parses all 37 built-in validation rule elements (see below); shared parser instance registered for every predefined rule tag

#### Factory Beans
- `RuleFactoryBean` — `FactoryBean<Rule>` that constructs a `Rule` from parsed XML attributes and script expressions
- `RuleSetFactoryBean` — `FactoryBean<RuleSet>` that constructs a `RuleSet` from parsed XML attributes, typed parameters, lifecycle hooks, and a rule collection
- `ValidationRuleFactoryBean` — `FactoryBean<Rule>` that constructs a script-based validation rule from XML
- `PredefinedValidationRuleFactoryBean` — `FactoryBean<Rule>` that instantiates one of the 37 built-in `ValueValidationRule` classes from XML attributes (`binding`, `errorCode`, `severity`, `errorMessage`, and rule-specific parameters)
- `RuleFromInstanceFactoryBean` — `FactoryBean<Rule>` that wraps an existing Spring bean (referenced by `<r:bean-ref name="..."/>`) or a class (referenced by `<r:class-ref class="..."/>`) as a `Rule`

#### Supporting Types
- `ScriptExpression` — value object holding a `(language, expressionText)` pair parsed from an XML element; resolved to a `Script` at factory bean initialization time
- `ValueSource` — value object capturing the binding name, error code, severity, and message attributes shared across all predefined validation rule elements

#### XML Schema
- `rulii-spring.xsd` (renamed from `spring-rulii.xsd`) — full XSD schema for the `http://www.rulii.org/schema/rulii` namespace; defines types for all rule, ruleset, scripting, and predefined validation rule elements
- `META-INF/spring.handlers` and `META-INF/spring.schemas` updated to register `RuliiNamespaceHandler` and point to the new schema location

#### Predefined Validation Rules — XML Elements
37 built-in validation rules are now available as first-class XML elements inside `<r:ruleset>` or standalone:

| Element | Description |
|---|---|
| `<r:notNull>` | Value must not be null |
| `<r:notBlank>` | Value must not be blank |
| `<r:notEmpty>` | Collection / String / Array must not be empty |
| `<r:isNull>` | Value must be null |
| `<r:blank>` | Value must be blank |
| `<r:alpha>` | Value must contain only alphabetic characters |
| `<r:alphaNumeric>` | Value must contain only alphanumeric characters |
| `<r:ascii>` | Value must contain only ASCII characters |
| `<r:decimal>` | Value must be a valid decimal number |
| `<r:numeric>` | Value must be a numeric string |
| `<r:email>` | Value must be a valid e-mail address |
| `<r:url>` | Value must be a valid URL |
| `<r:lowerCase>` | Value must be all lower-case |
| `<r:upperCase>` | Value must be all upper-case |
| `<r:assertFalse>` | Value must be `false` |
| `<r:assertTrue>` | Value must be `true` |
| `<r:positive>` | Numeric value must be strictly positive |
| `<r:positiveOrZero>` | Numeric value must be positive or zero |
| `<r:negative>` | Numeric value must be strictly negative |
| `<r:negativeOrZero>` | Numeric value must be negative or zero |
| `<r:future>` | Date/time value must be in the future |
| `<r:futureOrPresent>` | Date/time value must be in the future or present |
| `<r:past>` | Date/time value must be in the past |
| `<r:pastOrPresent>` | Date/time value must be in the past or present |
| `<r:fileExists>` | Value must be a path to an existing file |
| `<r:min min="N">` | Numeric value must be ≥ `N` |
| `<r:max max="N">` | Numeric value must be ≤ `N` |
| `<r:decimalMin min="N">` | Decimal value must be ≥ `N` |
| `<r:decimalMax max="N">` | Decimal value must be ≤ `N` |
| `<r:size min="N" max="M">` | Size of collection / String / Array must be within `[N, M]` |
| `<r:digits maxInteger="N" maxFraction="M">` | Value must have at most `N` integer digits and `M` fractional digits |
| `<r:pattern regexp="...">` | Value must match the given regular expression |
| `<r:assertEquals value="...">` | Value must equal the given string |
| `<r:assertNotEquals value="...">` | Value must not equal the given string |
| `<r:startsWith values="...">` | Value must start with one of the given prefixes |
| `<r:endsWith values="...">` | Value must end with one of the given suffixes |
| `<r:in values="...">` | Value must be contained in the given comma-separated list |

All predefined elements share common attributes: `binding` (required), `errorCode`, `severity`, and `errorMessage`. Error messages support Spring property placeholder substitution (e.g. `${age.error.message}`).

---

### `@RuleScan` — XML Location Scanning

- New `xmlLocations` attribute on `@RuleScan` — accepts an array of classpath folder locations (e.g. `"classpath:rules/pricing/"`); all `*.xml` files found inside each folder are loaded via `XmlBeanDefinitionReader` and their bean definitions are merged into the same application context
- Class-based rules from `scanBasePackages` are always registered first; XML locations are loaded afterwards, preserving a predictable registration order
- `RuleRegistrar` updated to handle both `scanBasePackages` and `xmlLocations` in a single pass
- `RuleRegistrarMetaInfo` updated to carry both sets of metadata

---

### Test Coverage Added in 1.1.0

- `SpelScriptTest`, `SpelScriptCompilerTest`, `SpelScriptProcessorTest`, `SpelScriptProcessorFactoryTest`, `SpelScriptIntegrationTest` — full SpEL scripting pipeline
- `BindingAccessorTest` — verifies SpEL property access against live `Bindings`
- `RuleXmlTest` — XML-declared `<r:rule>` elements with conditions and actions
- `RuleSetXmlTest` — XML-declared `<r:ruleset>` elements with parameters and lifecycle hooks
- `ValidationRuleXmlTest` — inline script-based validation rules via XML
- `PredefinedValidationRuleXmlTest` — all 37 predefined validation rule elements
- `RuleRefXmlTest` — `<r:bean-ref>` and `<r:class-ref>` rule references inside rulesets
- `ScriptExpressionTest` — `ScriptExpression` parsing and resolution
- `RuleScanXmlLocationsTest` — pure XML-based rule discovery via `xmlLocations`
- `RuleScanCombinedTest` — combined class-scan + XML-location rule discovery and registration ordering
- `SpringRuleRegistryTest` — registry lookup by name and by class
- `SpringConverterAdapterTest` — Spring `ConversionService` adapter
- `SpringEnabledRuleContextOptionsTest` — rule context options wiring
- `SpringContextBindingLoaderTest` — Spring context binding loader
- `SpringEnvironmentMessageResolverTest` — property-based message resolution

---

## [1.0.0]

### Spring Boot Auto-Configuration (`org.rulii.spring.config`)

- `RuleConfig` — `@AutoConfiguration` class that provides all rulii Spring beans; every bean is `@ConditionalOnMissingBean` so applications can override individual components without disabling auto-configuration
- `BeanNames` — constants for all auto-configured bean names
- `RuleBeanBuilder` — helper that constructs a rulii `Rule` from an annotated class registered as a Spring bean

---

### Rule Discovery — `@RuleScan`

- `@RuleScan` — annotation placed on a `@Configuration` class to activate classpath scanning for `@Rule`-annotated classes; `scanBasePackages` attribute specifies which packages to scan
- `RuleRegistrar` — `ImportBeanDefinitionRegistrar` invoked by `@RuleScan`; drives classpath scanning and registers discovered rule classes as Spring bean definitions
- `RuleBeanDefinitionScanner` — extends Spring's `ClassPathBeanDefinitionScanner`; filters for classes annotated with `@Rule` and registers them as singleton bean definitions
- `RuleBeanDefinitionRegistryPostProcessor` — `BeanDefinitionRegistryPostProcessor` that finalises rule bean definitions after the main context refresh
- `RuleRegistrarMetaInfo` — value object carrying the scan configuration (base packages, annotation type) captured by `RuleRegistrar`

---

### Spring-Enabled Rule Context (`org.rulii.spring.context`)

- `SpringEnabledRuleContextOptions` — `RuleContextOptions` implementation that wires Spring-provided components (converters, message resolver, object factory) into the `RuleContext` at construction time; serves as the default options bean in auto-configuration

---

### Type Conversion (`org.rulii.spring.convert`)

- `SpringConverterAdapter` — adapts Spring's `ConversionService` to the rulii `Converter<S, T>` interface; automatically registered into the rulii `ConverterRegistry`
- `ResolvableTypeDescriptor` — bridges Spring's `ResolvableType` and rulii's type descriptor model

---

### Object Factory (`org.rulii.spring.factory`)

- `SpringObjectFactory` — `ObjectFactory` implementation that delegates instance creation to Spring's `AutowireCapableBeanFactory`; enables full dependency injection (constructor, field, setter) inside rule instances; listens to `ContextClosedEvent` for graceful shutdown

---

### Rule Registry (`org.rulii.spring.registry`)

- `SpringRuleRegistry` — `RuleRegistry` implementation backed by the Spring `ApplicationContext`; looks up `Rule` and `RuleSet` beans by name or by class; handles context shutdown gracefully

---

### Message Resolution (`org.rulii.spring.text`)

- `SpringEnvironmentMessageResolver` — `MessageResolver` implementation that reads messages from the Spring `Environment` (i.e. `application.properties` / `application.yaml`); supports property placeholder substitution in error messages

---

### Spring Context Binding Loader (`org.rulii.spring.bind.load`)

- `SpringContextBindingLoader` — `BindingLoader` that populates a `Bindings` instance from Spring `ApplicationContext` beans; useful for injecting context-level values into rule execution

---

### GitHub CI

- `maven.yml` — GitHub Actions workflow that builds and tests the project on every push and pull request