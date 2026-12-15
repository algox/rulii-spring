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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.rulii.spring.definition.LineTrackingDocumentLoader;
import org.rulii.spring.definition.RuleFileSource;
import org.rulii.spring.definition.XmlSourceExtractor;
import org.rulii.spring.definition.YamlRuleReader;
import org.springframework.beans.factory.BeanDefinitionStoreException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.context.support.GenericApplicationContext;
import org.rulii.rule.Rule;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Every XML rule file of the tests against its hand-written YAML twin under {@code yaml/twins/}: the
 * two must give the same bean definitions, sources aside, and a file that fails must fail the same way
 * in both. The twins are written as a person would write YAML (shorthands, plain scripts); plain
 * {@code <bean>}s, which YAML does not declare, are in XML files the twins import.
 *
 * <p>Not twinned: {@code xml-profile/xml-profile-rules.xml} (nested {@code <beans profile>}; YAML has
 * no profiles, {@code @Profile} on the {@code @RuleScan} class is the YAML way) and
 * {@code schema-location/classpath-xsd-test.xml} (about where the XSD is found).</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class YamlTwinParityTest {

    YamlTwinParityTest() {
        super();
    }

    private static DefaultListableBeanFactory xml(String name) {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        XmlBeanDefinitionReader reader = new XmlBeanDefinitionReader(factory);
        reader.setDocumentLoader(new LineTrackingDocumentLoader());
        reader.setSourceExtractor(new XmlSourceExtractor());
        reader.loadBeanDefinitions(new ClassPathResource("rules/" + name + ".xml"));
        return factory;
    }

    private static DefaultListableBeanFactory yaml(String name) {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        new YamlRuleReader(factory).loadDefinitions(new ClassPathResource("yaml/twins/" + name + ".yaml"));
        return factory;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "body-value-source-test",
            "category-tags/labelled",
            "category-tags/plain",
            "condition-attr-test",
            "decision-table/decision-table-test",
            "lang-scope/lang-scope-a",
            "lang-scope/lang-scope-b",
            "lang-scope/lang-scope-position",
            "no-validation-test",
            "placeholder/placeholder-rules",
            "predefined-validation-rule-test",
            "rule-ref-test",
            "rule-test",
            "ruleflow-container-test",
            "ruleflow-handler/ruleflow-handler-test",
            "ruleflow/ruleflow-async-test",
            "ruleflow/ruleflow-test",
            "ruleset-test",
            "validation-rule-test",
            "xml-scan/xml-scan-rules",
            "xml-source-test",
            "xsd-boolean-test"})
    void theTwinGivesTheSameDefinitions(String name) {
        Map<String, String> fromXml = BeanDefinitionDump.of(xml(name));
        Map<String, String> fromYaml = BeanDefinitionDump.of(yaml(name));

        assertEquals(new TreeSet<>(fromXml.keySet()), new TreeSet<>(fromYaml.keySet()), name + ": bean names");
        List<String> different = new ArrayList<>();
        fromXml.forEach((bean, definition) -> {
            if (!definition.equals(fromYaml.get(bean))) {
                different.add(bean + "\n  XML:  " + definition + "\n  YAML: " + fromYaml.get(bean));
            }
        });
        assertTrue(different.isEmpty(), name + ": definitions differ:\n" + String.join("\n", different));
        assertTrue(fromXml.size() > 0 || name.endsWith("lang-scope-a"), name + ": nothing was compared");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "decision-table-errors/binding-and-expr-test",
            "duplicate-inline-rule-test",
            "expr-error/empty-given-test",
            "expr-error/items-only-test",
            "expr-error/missing-value-source-test"})
    void theTwinFailsForTheSameReason(String name) {
        String fromXml = problem(assertThrows(BeanDefinitionStoreException.class, () -> xml(name)));
        String fromYaml = problem(assertThrows(BeanDefinitionStoreException.class, () -> yaml(name)));
        List<String> expected = MESSAGES.get(name);
        assertEquals(expected.get(0), fromXml, name + " (XML)");
        assertEquals(expected.get(1), fromYaml, name + " (YAML)");
    }

    /**
     * What each error file fails with, in XML and in YAML: the same problem, each in its own format's
     * terms. An empty YAML script is caught when the file is read, with the pitfall that most often
     * causes it.
     */
    private static final Map<String, List<String>> MESSAGES = Map.of(
            "decision-table-errors/binding-and-expr-test", List.of(
                    "<input> [a] reads its value one way: give binding or expr, not both.",
                    "input [a] reads its value one way: give binding or expr, not both."),
            "duplicate-inline-rule-test", List.of(
                    "Duplicate rule bean name [DuplicateInlineRule]: a bean definition with this name already exists."
                            + " Use a unique name, or reference the existing rule with <bean-ref name=\"DuplicateInlineRule\"/>.",
                    "Duplicate rule bean name [DuplicateInlineRule]: a bean definition with this name already exists."
                            + " Use a unique name, or reference the existing rule with - beanRef: DuplicateInlineRule."),
            "expr-error/empty-given-test", List.of(
                    "<given> must provide a script expression (expr attribute or element body).",
                    "[given] is empty. Quote a script that starts with #: an unquoted # starts a YAML comment."),
            "expr-error/items-only-test", List.of(
                    "<in> must supply either a binding attribute or a script expression (expr attribute or element body).",
                    "in must supply either binding or expr."),
            "expr-error/missing-value-source-test", List.of(
                    "<notNull> must supply either a binding attribute or a script expression (expr attribute or element body).",
                    "notNull must supply either binding or expr."));

    /** The problem a load failed with, without Spring's prefix, the offending resource and the YAML file and line. */
    private static String problem(BeanDefinitionStoreException e) {
        String message = e.getMessage();
        message = message.replaceFirst("^Configuration problem: ", "");
        int resource = message.indexOf("\nOffending resource:");
        if (resource >= 0) message = message.substring(0, resource);
        return message.replaceFirst(" \\[[^\\[\\]]+:\\d+\\]$", "").strip();
    }

    @Test
    void eachDefinitionRecordsTheLineItStartsOn() throws IOException {
        String file = "yaml/twins/xml-source-test.yaml";
        List<String> lines = new ClassPathResource(file).getContentAsString(StandardCharsets.UTF_8).lines().toList();
        DefaultListableBeanFactory factory = yaml("xml-source-test");

        int checked = 0;
        for (String bean : factory.getBeanDefinitionNames()) {
            if (!(factory.getBeanDefinition(bean).getSource() instanceof RuleFileSource source)) continue;
            if (bean.contains("#")) continue; // a generated name: nothing to find in the file
            assertEquals(lineOf(lines, bean), source.line(), bean);
            assertEquals("classpath:" + file, source.location(), bean);
            checked++;
        }
        assertEquals(9, checked, "the named definitions of the file");
        assertInstanceOf(Object.class, factory.getBeanDefinition("plainBean"), "the imported plain bean");
    }

    private static int lineOf(List<String> lines, String bean) {
        Pattern name = Pattern.compile("name: " + Pattern.quote(bean) + "\\b");
        for (int i = 0; i < lines.size(); i++) {
            Matcher m = name.matcher(lines.get(i));
            if (m.find()) return i + 1;
        }
        return fail("no line names " + bean);
    }

    @Test
    void tagsAsAListAndAsAStringBuildTheSameRule() {
        String asList = "defaults: { tags: [xml, pricing] }\nrules:\n  - { name: T, tags: [fraud, pricing], given: \"true\" }\n";
        String asString = "defaults: { tags: \"xml, pricing\" }\nrules:\n  - { name: T, tags: \" fraud, pricing ,, \", given: \"true\" }\n";
        assertEquals(List.of("xml", "pricing", "fraud"), builtTags(asList));
        assertEquals(builtTags(asList), builtTags(asString));
    }

    private static List<String> builtTags(String yaml) {
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            new YamlRuleReader(context).loadDefinitions(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8), "inline"));
            context.refresh();
            return context.getBean("T", Rule.class).getDefinition().getTags();
        }
    }

    @Test
    void theImportedBeansFileIsRead() {
        assertNotNull(yaml("rule-ref-test").getBeanDefinition("helloPrefix"));
    }
}
