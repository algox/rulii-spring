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
import org.rulii.decisiontable.DecisionTableException;
import org.rulii.script.ScriptProcessorManager;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.definition.LineTrackingDocumentLoader;
import org.rulii.spring.definition.XmlSourceExtractor;
import org.rulii.spring.definition.YamlRuleReader;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanDefinitionStoreException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.ClassPathResource;

import java.util.Map;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A decision table declared wrongly fails with a message naming the table and where it is: when the file is read
 * (rows given twice, an input read two ways) or when the table is built (a cell that does not parse, rows from a
 * URL), in XML and in YAML alike. And with script placeholders switched off, literal cells are read as written.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableErrorTest {

    DecisionTableErrorTest() {
        super();
    }

    private static DefaultListableBeanFactory load(String format, String name) {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        if ("xml".equals(format)) {
            XmlBeanDefinitionReader reader = new XmlBeanDefinitionReader(factory);
            reader.setDocumentLoader(new LineTrackingDocumentLoader());
            reader.setSourceExtractor(new XmlSourceExtractor());
            reader.loadBeanDefinitions(new ClassPathResource(path(format, name)));
        } else {
            new YamlRuleReader(factory).loadDefinitions(new ClassPathResource(path(format, name)));
        }
        return factory;
    }

    private static String path(String format, String name) {
        return "xml".equals(format) ? "rules/decision-table-errors/" + name + ".xml" : "yaml/twins/decision-table-errors/" + name + ".yaml";
    }

    /** The table's build failure, from creating its bean. */
    private static DecisionTableException buildFailure(String format, String name) {
        DefaultListableBeanFactory factory = load(format, name);
        BeanCreationException e = assertThrows(BeanCreationException.class, factory::preInstantiateSingletons);
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof DecisionTableException table) return table;
        }
        throw new AssertionError("no DecisionTableException in " + e);
    }

    @Test
    void rowsGivenTwiceFailWhenTheFileIsRead() {
        BeanDefinitionStoreException e = assertThrows(BeanDefinitionStoreException.class, () -> load("xml", "rows-twice-test"));
        assertTrue(e.getMessage().contains("Decision table [RowsTwice] gives its rows twice: as text and as a file. Give one."),
                e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void anInputReadTwoWaysFailsWhenTheFileIsRead(String format) {
        BeanDefinitionStoreException e = assertThrows(BeanDefinitionStoreException.class, () -> load(format, "binding-and-expr-test"));
        String expected = "xml".equals(format)
                ? "<input> [a] reads its value one way: give binding or expr, not both."
                : "input [a] reads its value one way: give binding or expr, not both.";
        assertTrue(e.getMessage().contains(expected), e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void rowsFromAUrlAreRefused(String format) {
        DecisionTableException e = buildFailure(format, "rows-url-test");
        String file = "classpath:" + path(format, "rows-url-test");
        int line = "xml".equals(format) ? 11 : 2;
        assertEquals("Decision table [RowsFromUrl]: rows are read from a file, a path relative to this file, classpath: or"
                + " file:, not from [https://example.com/rows.csv] [" + file + ":" + line + "].", e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml", "yaml"})
    void aBadCellNamesItsFileAndLine(String format) {
        DecisionTableException e = buildFailure(format, "bad-cell-test");
        String file = "classpath:" + path(format, "bad-cell-test");
        int rowLine = "xml".equals(format) ? 17 : 8;
        assertTrue(e.getMessage().startsWith("Decision table [BadCell] row 2 [" + file + ":" + rowLine + "] column [total] cell [lots]: "),
                e.getMessage());
    }

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(xmlLocations = "classpath:rules/decision-table/decision-table-test.xml")
    static class Config {
    }

    @Test
    void withScriptPlaceholdersOffLiteralCellsAreReadAsWritten() {
        // the scripts' resolver is process-wide: one left by another test's context would still resolve
        ScriptProcessorManager.getInstance().setScriptTextResolver(UnaryOperator.identity());
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("off",
                Map.of("rulii.scripts.resolvePlaceholders", "false")));
        context.register(Config.class);
        Exception e = assertThrows(Exception.class, context::refresh);
        context.close();
        String message = null;
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof DecisionTableException) message = cause.getMessage();
        }
        assertTrue(message != null && message.contains("cell [${shipping.uk.large:9.99}]"), String.valueOf(message));
    }
}
