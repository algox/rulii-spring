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
package org.rulii.spring.test.yaml;

import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.model.SourceDefinition;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.RuleFlowExecutionContext;
import org.rulii.ruleflow.command.ContainerCommand;
import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.ruleset.RuleSet;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.definition.YamlRuleReader;
import org.rulii.validation.ValidationException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanDefinitionStoreException;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reading rule definitions from YAML and JSON with {@link YamlRuleReader}: every kind of definition,
 * file-level settings, sources, imports, and the errors a file is rejected with.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class YamlRuleReaderTest {

    YamlRuleReaderTest() {
        super();
    }

    private static GenericApplicationContext load(Resource resource) {
        GenericApplicationContext context = new GenericApplicationContext();
        new YamlRuleReader(context).loadDefinitions(resource);
        context.refresh();
        return context;
    }

    private static GenericApplicationContext load(String classpathLocation) {
        return load(new ClassPathResource(classpathLocation));
    }

    private static String failure(String yaml) {
        Resource resource = new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8), "inline");
        BeanDefinitionStoreException e = assertThrows(BeanDefinitionStoreException.class,
                () -> new YamlRuleReader(new GenericApplicationContext()).loadDefinitions(resource));
        return e.getMessage();
    }

    private static RuleContext context(Bindings bindings) {
        return RuleContext.builder().with(bindings).build();
    }

    // ------------------------------------------------------------------
    // Definitions
    // ------------------------------------------------------------------

    @Test
    void ruleRunsWithEveryPart() {
        try (GenericApplicationContext context = load("yaml/reader-test.yaml")) {
            Rule rule = context.getBean("PremiumOrderRule", Rule.class);
            assertEquals("Premium orders get the premium tier", rule.getDefinition().getDescription());

            Bindings bindings = Bindings.builder().standard();
            bindings.bind("customer", "c1");
            bindings.bind("orderTotal", 600);
            bindings.bind("discountTier", "");
            bindings.bind("flagged", false);
            assertEquals(RuleExecutionStatus.PASS, rule.run(context(bindings)).status());
            assertEquals("PREMIUM", bindings.getValue("discountTier", String.class));
            assertTrue(bindings.getValue("flagged", Boolean.class), "both then actions run, in order");

            bindings.setValue("orderTotal", 100);
            assertEquals(RuleExecutionStatus.FAIL, rule.run(context(bindings)).status());
            assertEquals("NONE", bindings.getValue("discountTier", String.class));

            bindings.setValue("customer", null);
            assertEquals(RuleExecutionStatus.SKIPPED, rule.run(context(bindings)).status(), "the pre-condition guards the rule");
        }
    }

    @Test
    void blockScalarScriptAndFileDefaults() {
        try (GenericApplicationContext context = load("yaml/reader-test.yaml")) {
            Rule premium = context.getBean("PremiumOrderRule", Rule.class);
            assertEquals("Orders", premium.getDefinition().getCategory());
            assertEquals(List.of("orders", "yaml"), premium.getDefinition().getTags());

            Rule tagged = context.getBean("TaggedRule", Rule.class);
            assertEquals("Special", tagged.getDefinition().getCategory(), "the rule's own category wins");
            assertEquals(List.of("orders", "yaml", "special"), tagged.getDefinition().getTags(), "file tags first, then the rule's");
            Bindings five = Bindings.builder().standard();
            five.bind("value", 5);
            assertTrue(tagged.isTrue(context(five)), "a | block is a script");
        }
    }

    @Test
    void validationRuleAndValidatorAreRegistered() {
        try (GenericApplicationContext context = load("yaml/reader-test.yaml")) {
            assertNotNull(context.getBean("TotalPositive", Rule.class));
            assertNotNull(context.getBean("CustomerRequired", Rule.class));
        }
    }

    @Test
    void validatingRuleSetFromYesAndItsMembers() {
        try (GenericApplicationContext context = load("yaml/reader-test.yaml")) {
            RuleSet<?> ruleSet = context.getBean("RegistrationValidation", RuleSet.class);
            assertEquals(5, ruleSet.size(), "notNull, size, in, the inline rule and the bean reference");

            Bindings valid = Bindings.builder().standard();
            valid.bind("name", "Alice");
            valid.bind("country", "CA");
            valid.bind("value", 5);
            assertDoesNotThrow(() -> ruleSet.run(context(valid)));

            Bindings invalid = Bindings.builder().standard();
            invalid.bind("name", String.class, null);
            invalid.bind("country", "FR");
            invalid.bind("value", 5);
            assertThrows(ValidationException.class, () -> ruleSet.run(context(invalid)), "validating: yes means true");
        }
    }


    @Test
    void yamlBooleanFormsAreBooleansOnlyForBooleanAttributes() {
        String yaml = """
                validators:
                  - in: { name: NordicCountry, binding: country, items: [SE, NO, DK] }
                  - assertEquals: { name: SwitchOff, binding: state, value: off }
                  - decimalMin: { name: AtLeastFive, binding: amount, min: "5", inclusive: on }
                """;
        Resource resource = new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8), "inline");
        try (GenericApplicationContext context = load(resource)) {
            Rule nordic = context.getBean("NordicCountry", Rule.class);
            Bindings norway = Bindings.builder().standard();
            norway.bind("country", "NO");
            assertTrue(nordic.isTrue(context(norway)), "NO stays NO");
            Bindings falseText = Bindings.builder().standard();
            falseText.bind("country", "false");
            assertFalse(nordic.isTrue(context(falseText)), "not read as false");

            Bindings off = Bindings.builder().standard();
            off.bind("state", "off");
            assertTrue(context.getBean("SwitchOff", Rule.class).isTrue(context(off)), "off stays off");

            Bindings five = Bindings.builder().standard();
            five.bind("amount", new java.math.BigDecimal("5"));
            assertTrue(context.getBean("AtLeastFive", Rule.class).isTrue(context(five)), "inclusive: on is true");
        }
    }
    @Test
    void ruleFlowRunsEveryCommandKind() {
        try (GenericApplicationContext context = load("yaml/reader-test.yaml")) {
            RuleFlow<?> flow = context.getBean("YamlFlow", RuleFlow.class);

            Bindings bindings = flowBindings(2);
            assertEquals("counted 6/60", flow.run(context(bindings)), "bind, execute in a for-each, apply, then execute");
            assertEquals("PREMIUM", bindings.getValue("discountTier", String.class), "run by bean reference");
            assertTrue(bindings.getValue("recovered", Boolean.class), "the command's onException handled the failure");
            assertTrue(bindings.getValue("finalized", Boolean.class), "the finalizer ran");

            Bindings skipped = flowBindings(0);
            RuleContext skippedContext = context(skipped);
            assertEquals(skippedContext, flow.run(skippedContext), "exit returns the RuleContext and skips returning, as in XML");
            assertFalse(skipped.getValue("recovered", Boolean.class), "exit skips the rest of the flow");
        }
    }

    private static Bindings flowBindings(int n) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("n", n);
        bindings.bind("customer", "c1");
        bindings.bind("orderTotal", 600);
        bindings.bind("discountTier", "");
        bindings.bind("flagged", false);
        bindings.bind("recovered", false);
        bindings.bind("finalized", false);
        return bindings;
    }

    @Test
    void definitionsRecordTheirFileAndLine() {
        try (GenericApplicationContext context = load("yaml/reader-test.yaml")) {
            SourceDefinition rule = context.getBean("PremiumOrderRule", Rule.class).getDefinition().getSource();
            assertEquals("classpath:yaml/reader-test.yaml", rule.getFileName());
            assertEquals(9, rule.getLineNumber());

            SourceDefinition validator = context.getBean("CustomerRequired", Rule.class).getDefinition().getSource();
            assertEquals(27, validator.getLineNumber());
        }
    }

    @Test
    void jsonFileUsesTheSameFormat() {
        try (GenericApplicationContext context = load("yaml/reader-test.json")) {
            Bindings bindings = Bindings.builder().standard();
            bindings.bind("value", 5);
            bindings.bind("seen", false);
            assertEquals(RuleExecutionStatus.PASS, context.getBean("JsonRule", Rule.class).run(context(bindings)).status());
            assertTrue(bindings.getValue("seen", Boolean.class));
            assertNotNull(context.getBean("JsonMin", Rule.class));
        }
    }

    @Test
    void importsYamlAndXmlFiles() {
        try (GenericApplicationContext context = load("yaml/imports-test.yaml")) {
            assertNotNull(context.getBean("ImportingRule", Rule.class));
            assertNotNull(context.getBean("ImportedRule", Rule.class), "a relative YAML import");
            assertNotNull(context.getBean("AttrGivenRule", Rule.class), "an XML import through Spring's XML reader");
        }
    }

    @Test
    void emptyFileHasNoDefinitions() {
        GenericApplicationContext context = new GenericApplicationContext();
        assertEquals(0, new YamlRuleReader(context).loadDefinitions(new ByteArrayResource(new byte[0], "empty")));
    }

    // ------------------------------------------------------------------
    // Errors
    // ------------------------------------------------------------------

    @Test
    void importCycleIsAnError() {
        BeanDefinitionStoreException e = assertThrows(BeanDefinitionStoreException.class,
                () -> new YamlRuleReader(new GenericApplicationContext()).loadDefinitions(new ClassPathResource("yaml/cycle-a.yaml")));
        assertTrue(e.getMessage().contains("Import cycle: [cycle-a.yaml] is already being read"), e.getMessage());
        assertTrue(e.getMessage().contains("yaml/cycle-b.yaml:1]"), "the entry that closes the cycle: " + e.getMessage());
    }

    @Test
    void aFileImportingItselfIsAnErrorWithItsLine() {
        BeanDefinitionStoreException e = assertThrows(BeanDefinitionStoreException.class,
                () -> new YamlRuleReader(new GenericApplicationContext()).loadDefinitions(new ClassPathResource("yaml/cycle-self.yaml")));
        assertTrue(e.getMessage().contains("Import cycle: [cycle-self.yaml] is already being read"), e.getMessage());
        assertTrue(e.getMessage().contains("yaml/cycle-self.yaml:3]"), e.getMessage());
    }

    @Test
    void unknownKeyNamesTheAllowedKeysAndTheLine() {
        String message = failure("""
                rules:
                  - name: A
                    given: "#ctx.x > 1"
                    givn: "#ctx.x > 2"
                """);
        assertTrue(message.contains("Unknown key [givn] in rule; allowed: name, description, category, tags, preCondition, given, then, otherwise"), message);
        assertTrue(message.contains(":4]"), message);
    }

    @Test
    void unquotedHashScriptIsAnError() {
        String message = failure("""
                rules:
                  - name: A
                    given: #ctx.x > 1
                """);
        assertTrue(message.contains("[given] is empty. Quote a script that starts with #"), message);
    }

    @Test
    void unquotedHashInScriptMapIsAnError() {
        String message = failure("""
                rules:
                  - name: A
                    given: { language: el, expr: }
                """);
        assertTrue(message.contains("[expr] is empty"), message);
    }

    @Test
    void missingRequiredAttributeIsAnError() {
        assertTrue(failure("rules:\n  - given: \"#ctx.x > 1\"\n").contains("rule requires [name]"));
        assertTrue(failure("validators:\n  - min: { name: M, binding: x }\n").contains("min requires [min]"));
        assertTrue(failure("ruleflows:\n  - name: F\n    commands:\n      - await\n").contains("await requires [name]"));
    }

    @Test
    void missingRequiredPartIsAnErrorWithItsLine() {
        String at = " [Byte array resource [inline]:2]";
        Map.of("in", "items", "startsWith", "prefixes", "endsWith", "suffixes").forEach((validator, part) -> {
            String message = failure("validators:\n  - " + validator + ": { name: V, binding: x }\n");
            assertTrue(message.contains(validator + " requires [" + part + "]." + at), message);
        });
        String empty = failure("validators:\n  - in: { name: V, binding: x, items: [] }\n");
        assertTrue(empty.contains("in requires [items]." + at), empty);
        String table = failure("decisionTables:\n  - { name: T, rows: \"| a |\" }\n");
        assertTrue(table.contains("decisionTable requires [inputs]." + at), table);
        String when = failure("ruleflows:\n  - name: F\n    commands:\n      - when: { condition: \"true\" }\n");
        assertTrue(when.contains("when requires [then]. [Byte array resource [inline]:4]"), when);
        String bare = failure("ruleflows:\n  - name: F\n    commands:\n      - when\n");
        assertTrue(bare.contains("when requires [then]. [Byte array resource [inline]:4]"), bare);
    }

    @Test
    void restrictedValueIsChecked() {
        String message = failure("validationRules:\n  - { name: V, errorCode: e, severity: LOUD, given: \"#ctx.x\" }\n");
        assertTrue(message.contains("[severity] in validationRule must be one of"), message);
        // the XML schema's enumerated types take no placeholder, so neither does YAML
        String placeholder = failure("validationRules:\n  - { name: V, errorCode: e, severity: \"${level:ERROR}\", given: \"#ctx.x\" }\n");
        assertTrue(placeholder.contains("[severity] in validationRule must be one of"), placeholder);
        assertTrue(placeholder.contains("not [${level:ERROR}]. [Byte array resource [inline]:2]"), placeholder);
    }

    @Test
    void yamlTagsAreRefused() {
        // SnakeYAML itself refuses a global tag (a Java class) before anything is built
        String onScalar = failure("rules:\n  - name: !!java.lang.Object A\n");
        assertTrue(onScalar.contains("Global tag is not allowed"), onScalar);
        String onMap = failure("rules:\n  - !!java.util.HashMap { name: A }\n");
        assertTrue(onMap.contains("Global tag is not allowed"), onMap);
        // and the reader refuses any other tag
        String local = failure("rules:\n  - name: !custom A\n");
        assertTrue(local.contains("YAML tags such as [!custom] are not supported"), local);
    }

    @Test
    void repeatedKeyIsAnError() {
        assertTrue(failure("rules:\n  - name: A\n    name: B\n").contains("The key [name] is repeated"));
    }

    @Test
    void unknownCommandAndBadShapesAreErrors() {
        assertTrue(failure("ruleflows:\n  - name: F\n    commands:\n      - jump\n").contains("Unknown item [jump] in [commands]"));
        assertTrue(failure("ruleflows:\n  - name: F\n    commands:\n      - { run: X, exit: }\n").contains("is a one-key map"));
        assertTrue(failure("- a\n- b\n").contains("A rule file is a map"));
        assertTrue(failure("rules: [ { name: A\n").contains("Not valid YAML"));
        assertTrue(failure("rulez: []\n").contains("Unknown key [rulez]"));
    }

    @Test
    void parserErrorsUseYamlNamesAndCarryTheLine() {
        String message = failure("""
                ruleflows:
                  - name: F
                    commands:
                      - run: { name: X, beanRef: y }
                """);
        assertTrue(message.contains("run must declare exactly one target: beanRef (Spring bean)"), message);
        assertTrue(message.contains(":4]"), message);
    }

    @Test
    void returningAnEmptyMapReturnsTheContext() {
        try (GenericApplicationContext context = load(new ByteArrayResource(
                "ruleflows:\n  - name: F\n    commands:\n      - exit\n    returning: {}\n".getBytes(StandardCharsets.UTF_8), "inline"))) {
            RuleContext ruleContext = context(Bindings.builder().standard());
            assertEquals(ruleContext, context.getBean("F", RuleFlow.class).run(ruleContext));
        }
    }


    @Test
    void aNullReturningIsAnEmptyScript() {
        for (String value : List.of("#ctx.status", "", "~")) {
            String message = failure("ruleflows:\n  - name: F\n    commands:\n      - exit\n    returning: " + value + "\n");
            assertTrue(message.contains("[returning] is empty. Quote a script that starts with #: an unquoted # starts a "
                    + "YAML comment. To return the flow's context, write returning: {}."), message);
            assertTrue(message.contains("inline]:5]"), message);
        }
        try (GenericApplicationContext context = load(new ByteArrayResource(
                "ruleflows:\n  - name: F\n    commands:\n      - execute: \"#ctx.seen = true\"\n    returning: \"#ctx.status\"\n"
                        .getBytes(StandardCharsets.UTF_8), "inline"))) {
            Bindings bindings = Bindings.builder().standard();
            bindings.bind("status", "DONE");
            assertEquals("DONE", context.getBean("F", RuleFlow.class).run(context(bindings)), "a quoted script is a script");
        }
    }

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(yamlLocations = "classpath:yaml/profile/profile-import-test.yaml")
    static class ProfileImportConfig {
    }

    @Test
    void xmlImportedFromYamlHonoursTheActiveProfiles() {
        for (boolean prod : new boolean[] {true, false}) {
            try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
                if (prod) context.getEnvironment().setActiveProfiles("prod");
                context.register(ProfileImportConfig.class);
                context.refresh();
                assertTrue(context.containsBean("AlwaysThereRule"));
                assertEquals(prod, context.containsBean("ProdOnlyRule"), "the imported <beans profile=\"prod\"> section, prod=" + prod);
            }
        }

        GenericApplicationContext plain = new GenericApplicationContext();
        plain.getEnvironment().setActiveProfiles("prod");
        new YamlRuleReader(plain).loadDefinitions(new ClassPathResource("yaml/profile/profile-import-test.yaml"));
        assertTrue(plain.containsBeanDefinition("ProdOnlyRule"), "a context given directly lends its environment");
    }

    @Test
    void booleanAndWholeNumberValuesAreCheckedWhereTheyAreRead() {
        String misspelt = failure("rulesets:\n  - name: S\n    validating: ture\n    rules:\n      - notNull: { name: N, binding: x }\n");
        assertTrue(message(misspelt, "[validating] in ruleset is true or false (yes/no, on/off, 1/0), not [ture]."), misspelt);
        assertTrue(misspelt.contains("inline]:"), misspelt);

        String option = failure("validators:\n  - notNull: { name: N, binding: x, failOnNull: maybe }\n");
        assertTrue(message(option, "[failOnNull] in notNull is true or false (yes/no, on/off, 1/0), not [maybe]."), option);

        String timeout = failure("ruleflows:\n  - name: F\n    commands:\n      - awaitAll: { names: [a], timeout: 5s }\n");
        assertTrue(message(timeout, "[timeout] in awaitAll is a whole number, not [5s]."), timeout);
        assertTrue(timeout.contains("inline]:4]"), timeout);

        String size = failure("validators:\n  - size: { name: N, binding: x, min: two, max: 5 }\n");
        assertTrue(message(size, "[min] in size is a whole number, not [two]."), size);

        String json = "{\"rulesets\": [{\"name\": \"J\", \"validating\": \"yes\", \"rules\": [{\"notNull\": {\"name\": \"JN\", \"binding\": \"x\"}}]}]}";
        try (GenericApplicationContext context = load(new ByteArrayResource(json.getBytes(StandardCharsets.UTF_8), "inline.json"))) {
            assertTrue(context.getBean("J", RuleSet.class).getDefinition().isValidating(), "JSON's \"yes\" is a boolean form");
        }
        assertDoesNotThrow(() -> new YamlRuleReader(new GenericApplicationContext()).loadDefinitions(new ByteArrayResource(("validators:\n"
                + "  - size: { name: P, binding: x, min: \"${p.min:1}\", max: 5 }\n"
                + "  - uuid: { name: U, binding: x, variants: \"1,2\" }\n").getBytes(StandardCharsets.UTF_8), "inline")),
                "a placeholder and a comma list read");
    }

    private static boolean message(String message, String expected) {
        return message.contains(expected);
    }

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(yamlLocations = "classpath:yaml/scan-import/")
    static class ScanImportConfig {
    }

    @Test
    void aFileScannedAndImportedRegistersOnceUnderItsScanLabel() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.setAllowBeanDefinitionOverriding(false);       // as Spring Boot does
            context.register(ScanImportConfig.class);
            context.refresh();
            assertTrue(context.containsBean("OrdersRule"));
            Rule common = context.getBean("CommonRule", Rule.class);
            assertEquals("classpath:yaml/scan-import/common.yaml", common.getDefinition().getSource().getFileName(),
                    "the scan's label, whichever way reached the file first");
        }
    }

    @Test
    void aFileImportedTwiceRegistersOnce() {
        GenericApplicationContext context = new GenericApplicationContext();
        context.setAllowBeanDefinitionOverriding(false);
        int count = new YamlRuleReader(context).loadDefinitions(new ClassPathResource("yaml/diamond/a.yaml"));
        assertEquals(3, count, "DiamondB, DiamondC and DiamondCommon once");
        assertTrue(context.containsBeanDefinition("DiamondCommon"));
    }
    @Test
    void aScriptMapWithoutExprIsExplainedInYamlTerms() {
        String message = failure("rules:\n  - { name: A, given: { language: el } }\n");
        assertTrue(message.contains("given must provide a script expression (a string, or expr in a map). [Byte array resource [inline]:2]"), message);
    }

    /** What a flow with this one command is refused with when the file is read. */
    private static String commandFailure(String command) {
        return failure("ruleflows:\n  - name: F\n    commands:\n      - " + command + "\n");
    }

    @Test
    void aStepMissingItsPartsIsExplainedInYamlTerms() {
        String at = " [Byte array resource [inline]:4]";
        String bind = commandFailure("bind: { name: x }");
        assertTrue(bind.contains("bind [x] must declare exactly one of: value, ref, or a script expression (expr)." + at), bind);
        String when = commandFailure("when: { then: [ exit ] }");
        assertTrue(when.contains("when requires [condition] and [then]." + at), when);
        String forEach = commandFailure("forEach: { item: i, commands: [ exit ] }");
        assertTrue(forEach.contains("forEach requires [source]." + at), forEach);
    }

    @Test
    void anAliasInsideThePartItNamesIsAnError() {
        String flow = "ruleflows:\n  - name: F\n    commands:";
        Map<String, String> files = new LinkedHashMap<>();
        files.put(flow + " &c\n      - scope: { commands: *c }\n", "[scope] contains itself");
        files.put(flow + "\n      - when: { condition: \"true\", then: &t [ { scope: { commands: *t } } ] }\n", "[scope] contains itself");
        files.put(flow + "\n      - scope: &s { commands: [ { scope: *s } ] }\n", "[scope] contains itself");
        files.forEach((yaml, text) -> {
            String message = failure(yaml);
            assertTrue(message.contains(text) && message.contains("[Byte array resource [inline]:4]"), message);
        });
    }

    @Test
    void anAliasUsedAgainBesideThePartItNamesIsRead() {
        String yaml = """
                rules:
                  - { name: A, given: &g "true" }
                  - { name: B, given: *g }
                ruleflows:
                  - name: F
                    commands:
                      - scope: { commands: &c [ exit ] }
                      - scope: { commands: *c }
                      - scope: { commands: [ { scope: { commands: *c } } ] }
                """;
        assertEquals(3, new YamlRuleReader(new GenericApplicationContext()).loadDefinitions(
                new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8), "inline")));
    }

    /** A custom command with no body. */
    private static class LeafCommand implements RuleFlowCommand {

        LeafCommand() {
            super();
        }

        @Override
        public void execute(RuleFlowExecutionContext ctx) {
            // only ever built
        }
    }

    /** A custom command holding a body. */
    private static class BodyCommand extends ContainerCommand {

        BodyCommand() {
            super();
        }

        @Override
        public void execute(RuleFlowExecutionContext ctx) {
            // only ever built
        }
    }

    /** What building the beans of this file fails with: the messages of the exception and its causes. */
    private static String buildFailure(String yaml) {
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            context.registerBean("text", String.class, () -> "not a rule");
            context.registerBean("leaf", LeafCommand.class, LeafCommand::new);
            context.registerBean("container", BodyCommand.class, BodyCommand::new);
            new YamlRuleReader(context).loadDefinitions(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8), "inline"));
            Throwable e = assertThrows(BeanCreationException.class, context::refresh);
            StringBuilder messages = new StringBuilder();
            for (; e != null; e = e.getCause()) messages.append(e.getMessage()).append('\n');
            return messages.toString();
        }
    }

    @Test
    void whatABeanIsRefusedForWhenBuiltNamesNoXmlElement() {
        String flow = "ruleflows:\n  - name: F\n    commands:\n      - ";
        String missing = "class [com.example.Missing] declared in ";
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put(flow + "run: { beanRef: text }\n", "Bean [text] referenced by a run step is a [java.lang.String]");
        expected.put(flow + "asyncRun: { beanRef: text, as: a }\n", "Bean [text] referenced by an async run step is a [java.lang.String]");
        expected.put(flow + "run: { class: com.example.Missing }\n", missing + "a run step.");
        expected.put(flow + "asyncRun: { class: com.example.Missing, as: a }\n", missing + "an async run step.");
        expected.put(flow + "run: { name: R, onException: { exception: com.example.Missing, commands: [ exit ] } }\n",
                missing + "an exception handler.");
        expected.put(flow + "command: { ref: leaf, commands: [ exit ] }\n", "Bean [leaf] referenced by a command step declares a nested body");
        expected.put(flow + "command: { ref: container, commands: [ exit ] }\n      - command: { ref: container, commands: [ exit ] }\n",
                "ContainerCommand bean [container] is used by more than one command step's body");
        expected.put(flow + "command: { ref: container, commands: [ exit ] }\n  - name: G\n    commands:\n"
                        + "      - command: { ref: container, commands: [ exit ] }\n",
                "Failed to build RuleFlow [G]: ContainerCommand bean [container] is used by more than one command step's body");
        expected.put("validationRules:\n  - { name: V, errorCode: e }\n", "ValidationRule 'V' must have a given condition.");
        List<String> problems = new ArrayList<>();
        expected.forEach((yaml, text) -> {
            String message = buildFailure(yaml);
            if (!message.contains(text)) problems.add("expected: " + text + "\n  but was: " + message);
        });
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }
}
