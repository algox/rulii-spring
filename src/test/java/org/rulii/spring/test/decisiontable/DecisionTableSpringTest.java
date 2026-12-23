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
package org.rulii.spring.test.decisiontable;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rulii.bind.Bindings;
import org.rulii.decisiontable.Decision;
import org.rulii.decisiontable.DecisionRow;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.DecisionTableException;
import org.rulii.decisiontable.HitPolicy;
import org.rulii.decisiontable.NoMatchPolicy;
import org.rulii.model.SourceDefinition;
import org.rulii.registry.RuleRegistry;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.definition.LineTrackingDocumentLoader;
import org.rulii.spring.definition.XmlSourceExtractor;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Decision tables declared in a rule file, the XML file and its YAML twin, each checked the same way: the
 * tables are rule sets in the registry, rows come inline, from a CSV file next to the declaring file and from a
 * Markdown file on the classpath, {@code ${...}} placeholders resolve in literal cells and defaults, script cells
 * and input scripts run in the file's language, a flow runs a table, and every row knows its file and line.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableSpringTest {

    private static final String XML = "rules/decision-table/decision-table-test.xml";
    private static final String YAML = "yaml/twins/decision-table/decision-table-test.yaml";

    DecisionTableSpringTest() {
        super();
    }

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(xmlLocations = "classpath:" + XML)
    static class XmlConfig {
    }

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(yamlLocations = "classpath:" + YAML)
    static class YamlConfig {
    }

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(xmlLocations = "classpath:rules/decision-table")
    static class XmlFolderConfig {
    }

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(yamlLocations = "classpath:yaml/twins/decision-table")
    static class YamlFolderConfig {
    }

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(xmlLocations = "file:src/test/resources/" + XML)
    static class XmlFileConfig {
    }

    private static AnnotationConfigApplicationContext context(String format) {
        return context("xml".equals(format) ? XmlConfig.class : YamlConfig.class);
    }

    private static AnnotationConfigApplicationContext context(Class<?> config) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("decision-table-test",
                Map.of("shipping.uk.large", "12.50", "discount.silver", "0.07")));
        context.register(config);
        context.refresh();
        return context;
    }

    private static DecisionTable table(AnnotationConfigApplicationContext context, String name) {
        RuleSet<?> ruleSet = context.getBean(RuleRegistry.class).getRuleSet(name);
        return assertInstanceOf(DecisionTable.class, ruleSet, name + " is registered as a rule set");
    }

    private static String file(String format) {
        return "xml".equals(format) ? XML : YAML;
    }

    /** The 1-based line of the first line of the file containing the text. */
    private static int lineOf(String path, String text) throws IOException {
        List<String> lines = List.of(new String(new ClassPathResource(path).getContentAsByteArray(), StandardCharsets.UTF_8)
                .split("\r?\n", -1));
        for (int i = 0; i < lines.size(); i++) if (lines.get(i).contains(text)) return i + 1;
        throw new AssertionError(text + " is not in " + path);
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void theTablesAreRuleSetsWithTheirDeclaration(String format) throws IOException {
        try (AnnotationConfigApplicationContext context = context(format)) {
            DecisionTable shipping = table(context, "shippingFee");
            assertEquals(HitPolicy.FIRST, shipping.getHitPolicy());
            assertEquals(NoMatchPolicy.ERROR, shipping.getNoMatchPolicy());
            assertEquals("Fee and days by country, weight and service", shipping.getDescription());
            assertEquals("pricing", shipping.getDefinition().getCategory());
            assertEquals(List.of("fees", "shipping"), shipping.getDefinition().getTags().stream().sorted().toList());
            assertEquals(List.of("country", "weight", "service"), shipping.getInputs().stream().map(c -> c.getName()).toList());
            assertEquals("parcelWeight", shipping.getInputs().get(1).getBinding());
            assertEquals(List.of("STANDARD", "EXPRESS"), shipping.getInputs().get(2).getAllowedValues());
            assertEquals(List.of("shippingFee_express", "shippingFee_ukSmall", "shippingFee_ukLarge"),
                    shipping.getRows().stream().map(DecisionRow::getRuleName).toList());

            SourceDefinition source = shipping.getDefinition().getSource();
            assertEquals("classpath:" + file(format), source.getFileName());
            assertEquals(lineOf(file(format), "name" + ("xml".equals(format) ? "=\"" : ": ") + "shippingFee"),
                    source.getLineNumber(), "the table's own line");

            assertEquals(HitPolicy.UNIQUE, table(context, "discount").getHitPolicy());
            assertEquals(HitPolicy.COLLECT, table(context, "labels").getHitPolicy());
            assertEquals(NoMatchPolicy.EMPTY, table(context, "labels").getNoMatchPolicy());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void everyRowKnowsItsFileAndLine(String format) throws IOException {
        try (AnnotationConfigApplicationContext context = context(format)) {
            DecisionRow express = table(context, "shippingFee").getRows().get(0);
            assertEquals("classpath:" + file(format), express.getSourceName());
            assertEquals(lineOf(file(format), "| express |"), express.getLine(), "an inline row");

            String csv = "xml".equals(format) ? "rules/decision-table/discount.csv" : "yaml/twins/decision-table/discount.csv";
            DecisionRow gold = table(context, "discount").getRows().get(1);
            assertEquals("classpath:" + csv, gold.getSourceName(), "a file named relative to the declaring file");
            assertEquals(3, gold.getLine());

            DecisionRow big = table(context, "labels").getRows().get(0);
            assertEquals("classpath:rules/decision-table/labels.md", big.getSourceName());
            assertEquals(lineOf("rules/decision-table/labels.md", "| >= 100 "), big.getLine());
            assertEquals(big.getLine(), table(context, "labels").getRule(0).getDefinition().getSource().getLineNumber(),
                    "the row's rule carries the same source");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void firstGivesTheFirstMatchingRow(String format) {
        try (AnnotationConfigApplicationContext context = context(format)) {
            DecisionTable shipping = table(context, "shippingFee");

            Decision small = shipping.run(country -> "UK", parcelWeight -> new BigDecimal("1.5"), service -> "STANDARD");
            assertEquals("shippingFee_ukSmall", small.getMatch().getRuleName());
            assertEquals(new BigDecimal("4.99"), small.get("fee"));
            assertEquals(2, (int) small.get("days", Integer.class));

            Decision large = shipping.run(country -> "UK", parcelWeight -> new BigDecimal("10"), service -> "STANDARD");
            assertEquals(new BigDecimal("12.50"), large.get("fee"), "the placeholder cell took the property");

            Decision express = shipping.run(country -> "FR", parcelWeight -> new BigDecimal("3"), service -> "EXPRESS");
            assertEquals("shippingFee_express", express.getMatch().getRuleName());
            assertEquals(0, new BigDecimal("6").compareTo(express.get("fee", BigDecimal.class)), "the script cell ran");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void noMatchIsAnErrorWhenTheTableSaysSo(String format) {
        try (AnnotationConfigApplicationContext context = context(format)) {
            DecisionTable shipping = table(context, "shippingFee");

            DecisionTableException none = assertThrows(DecisionTableException.class,
                    () -> shipping.run(country -> "FR", parcelWeight -> new BigDecimal("3"), service -> "STANDARD"));
            assertTrue(none.getMessage().contains("shippingFee"), none.getMessage());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void uniqueReadsItsInputsWithScriptsAndFallsBackToItsDefault(String format) {
        try (AnnotationConfigApplicationContext context = context(format)) {
            DecisionTable discount = table(context, "discount");

            assertEquals(new BigDecimal("0.20"), discount.run(order -> new Order("GOLD", new BigDecimal("1500"))).get("discount"));
            assertEquals(new BigDecimal("0.10"), discount.run(order -> new Order("GOLD", new BigDecimal("500"))).get("discount"));
            assertEquals(new BigDecimal("0.07"), discount.run(order -> new Order("SILVER", BigDecimal.TEN)).get("discount"),
                    "a placeholder in a CSV cell took the property");

            Decision none = discount.run(order -> new Order("BRONZE", BigDecimal.TEN));
            assertTrue(none.isDefault());
            assertEquals(0, BigDecimal.ZERO.compareTo(none.get("discount", BigDecimal.class)), "the default's placeholder default");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void collectGivesEveryMatchUnlessThePreConditionFails(String format) {
        try (AnnotationConfigApplicationContext context = context(format)) {
            DecisionTable labels = table(context, "labels");

            Decision big = labels.run(total -> new BigDecimal("1500"));
            assertEquals(List.of("big", "huge", "any"), big.getMatches().stream().map(m -> (String) m.get("label")).toList());

            Bindings bindings = Bindings.builder().standard();
            bindings.bind("total", BigDecimal.class, null);
            Decision skipped = labels.run(bindings);
            assertFalse(skipped.matched());
            assertEquals(0, skipped.size());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void aFlowRunsATable(String format) {
        try (AnnotationConfigApplicationContext context = context(format)) {
            RuleFlow<?> flow = context.getBean(RuleRegistry.class).getRuleFlow("quoteFlow");
            Object fee = flow.run(country -> "UK", parcelWeight -> new BigDecimal("1"), service -> "STANDARD");
            assertEquals(new BigDecimal("4.99"), fee);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"xmlFolder", "yamlFolder", "xmlFile"})
    void aRowsFileIsCsvAndNamedAsWrittenHoweverItsFileIsFound(String how) {
        Class<?> config = switch (how) {
            case "xmlFolder" -> XmlFolderConfig.class;
            case "yamlFolder" -> YamlFolderConfig.class;
            default -> XmlFileConfig.class;
        };
        String csv = switch (how) {
            case "xmlFolder" -> "classpath:rules/decision-table/discount.csv";
            case "yamlFolder" -> "classpath:yaml/twins/decision-table/discount.csv";
            default -> "file:src/test/resources/rules/decision-table/discount.csv";
        };
        try (AnnotationConfigApplicationContext context = context(config)) {
            DecisionTable discount = table(context, "discount");
            assertEquals(List.of("goldBig", "gold", "silver"),
                    discount.getRows().stream().map(DecisionRow::getId).limit(3).toList(), "read as CSV");
            DecisionRow gold = discount.getRows().get(1);
            assertEquals(csv, gold.getSourceName(), "the same name on every machine");
            assertEquals(3, gold.getLine());
        }
    }

    /** A table with inline rows, the first on line 9; {@code cell} is the second row's output. */
    private static Resource inlineRows(String cell) {
        return new ByteArrayResource("""
                <?xml version="1.0" encoding="UTF-8"?>
                <beans xmlns="http://www.springframework.org/schema/beans" xmlns:r="http://www.rulii.org/schema/rulii" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                       xsi:schemaLocation="http://www.springframework.org/schema/beans https://www.springframework.org/schema/beans/spring-beans.xsd http://www.rulii.org/schema/rulii https://www.rulii.org/spring/rulii-spring.xsd">
                <r:decisionTable name="T">
                  <r:input name="a" type="java.lang.Integer"/> <r:output name="b" type="java.lang.Integer"/>
                  <r:rows>

                    | a | b |
                    | 1 | 2 |
                    | 2 | %s |
                  </r:rows>
                </r:decisionTable>
                </beans>
                """.formatted(cell).getBytes(StandardCharsets.UTF_8), "rules");
    }

    private static DefaultListableBeanFactory read(Resource xml, boolean trackLines) {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        XmlBeanDefinitionReader reader = new XmlBeanDefinitionReader(factory);
        if (trackLines) {
            reader.setDocumentLoader(new LineTrackingDocumentLoader());
            reader.setSourceExtractor(new XmlSourceExtractor());
        }
        reader.loadBeanDefinitions(xml);
        return factory;
    }

    @Test
    void withoutLineTrackingARowClaimsNoLineOfTheFile() {
        DecisionTable tracked = read(inlineRows("3"), true).getBean("T", DecisionTable.class);
        assertEquals(9, tracked.getRule(0).getDefinition().getSource().getLineNumber());
        assertEquals("Byte array resource [rules]", tracked.getRule(0).getDefinition().getSource().getFileName());

        DecisionTable plain = read(inlineRows("3"), false).getBean("T", DecisionTable.class);
        SourceDefinition row = plain.getRule(0).getDefinition().getSource();
        assertTrue(row == null || row.getFileName() == null || !row.getFileName().contains("rules"), "no line of the file: " + row);
        assertEquals("Byte array resource [rules]", plain.getDefinition().getSource().getFileName(), "the table names the file");
        assertNull(plain.getDefinition().getSource().getLineNumber());
    }

    @Test
    void withoutLineTrackingAnErrorSaysItsLineIsOneOfTheRows() {
        String plain = assertThrows(BeanCreationException.class, () -> read(inlineRows("x"), false).getBean("T")).getMessage();
        assertTrue(plain.contains("[line 5]") && plain.contains(" [Byte array resource [rules], lines counted from the start of its rows]"), plain);

        String tracked = assertThrows(BeanCreationException.class, () -> read(inlineRows("x"), true).getBean("T")).getMessage();
        assertTrue(tracked.contains("[Byte array resource [rules]:10]") && !tracked.contains("lines counted"), tracked);
    }
}
