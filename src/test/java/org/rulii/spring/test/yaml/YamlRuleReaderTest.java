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
import org.rulii.ruleset.RuleSet;
import org.rulii.spring.definition.YamlRuleReader;
import org.rulii.validation.ValidationException;
import org.springframework.beans.factory.BeanDefinitionStoreException;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.nio.charset.StandardCharsets;
import java.util.List;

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
        assertTrue(e.getMessage().contains("Import cycle"), e.getMessage());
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
    void restrictedValueIsChecked() {
        String message = failure("validationRules:\n  - { name: V, errorCode: e, severity: LOUD, given: \"#ctx.x\" }\n");
        assertTrue(message.contains("[severity] in validationRule must be one of"), message);
        // a placeholder is resolved later, so it passes here
        assertDoesNotThrow(() -> new YamlRuleReader(new GenericApplicationContext()).loadDefinitions(new ByteArrayResource(
                "validationRules:\n  - { name: V, errorCode: e, severity: \"${level:ERROR}\", given: \"#ctx.x\" }\n"
                        .getBytes(StandardCharsets.UTF_8), "inline")));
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
    void aScriptMapWithoutExprIsExplainedInYamlTerms() {
        String message = failure("rules:\n  - { name: A, given: { language: el } }\n");
        assertTrue(message.contains("given must provide a script expression (a string, or expr in a map). [Byte array resource [inline]:2]"), message);
    }
}
