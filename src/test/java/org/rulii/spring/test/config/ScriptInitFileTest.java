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
package org.rulii.spring.test.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.rule.Rule;
import org.rulii.script.Script;
import org.rulii.script.ScriptProcessorFactory;
import org.rulii.script.graaljs.GraalJsPoolOptions;
import org.rulii.script.graaljs.GraalJsScriptProcessorFactory;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.config.RuleConfig;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ClassPathResource;
import org.rulii.spring.definition.YamlRuleReader;

import java.util.Properties;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Init scripts declared in XML, YAML and JSON rule files: {@code <r:scripting><r:init>} and {@code scripting.init}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class ScriptInitFileTest {

    private static final String FOLDER = "rules/script-init/";

    public static class Prices {
        public static double half(double value) { return value / 2; }
    }

    /** Runs a rule while the application starts. */
    static class EarlyBird implements InitializingBean {
        private final Rule rule;
        private boolean passed;

        EarlyBird(Rule rule) {
            super();
            this.rule = rule;
        }

        @Override
        public void afterPropertiesSet() {
            passed = rule.isTrue(RuleContext.builder().standard().build());
        }
    }

    @Configuration
    @Import(RuleConfig.class)
    @RuleScan(yamlLocations = {"classpath:rules/script-init/a-rule-only.yaml", "classpath:rules/script-init/b-init-only.yaml"})
    static class EarlyConfig {
        @Bean
        EarlyBird earlyBird(Rule earlyRule) { return new EarlyBird(earlyRule); }
    }

    @Configuration
    static class OwnFactoryConfig extends EarlyConfig {
        @Bean
        ScriptProcessorFactory pooledJs() { return new GraalJsScriptProcessorFactory("js", "ctx", GraalJsPoolOptions.DEFAULT); }
    }

    /** Resolves placeholders in bean definitions, as every Spring Boot application does. */
    @Configuration
    @Import(RuleConfig.class)
    static class PlaceholderConfig {
        @Bean
        static PropertySourcesPlaceholderConfigurer placeholders() {
            Properties properties = new Properties();
            properties.setProperty("test.rate", "3");
            PropertySourcesPlaceholderConfigurer result = new PropertySourcesPlaceholderConfigurer();
            result.setProperties(properties);
            return result;
        }
    }

    @Configuration
    @RuleScan(xmlLocations = "classpath:rules/script-init/placeholder.xml")
    static class XmlPlaceholderConfig extends PlaceholderConfig {
    }

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/script-init/placeholder.yaml")
    static class YamlPlaceholderConfig extends PlaceholderConfig {
    }

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/script-init-errors/template-file.yaml")
    static class UnescapedTemplateConfig extends PlaceholderConfig {
    }

    ScriptInitFileTest() {
        super();
    }

    private static GenericApplicationContext load(String file, Consumer<GenericApplicationContext> before) {
        GenericApplicationContext context = new GenericApplicationContext();
        ClassPathResource resource = new ClassPathResource(FOLDER + file);
        if (file.endsWith(".xml")) new XmlBeanDefinitionReader(context).loadBeanDefinitions(resource);
        else new YamlRuleReader(context).loadDefinitions(resource);
        before.accept(context);
        context.refresh();
        return context;
    }

    private static GenericApplicationContext load(String file) {
        return load(file, context -> { });
    }

    private static RuleContext price(double price) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("price", price);
        bindings.bind("total", 0.0);
        return RuleContext.builder().build(bindings);
    }

    private static String typeOf(String name) {
        return (String) Script.builder().with("js", "typeof " + name).returnType(String.class).build().run(price(1));
    }

    private static String messagesOf(Throwable e) {
        StringBuilder result = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) result.append(t.getMessage()).append('\n');
        return result.toString();
    }

    @ParameterizedTest
    @ValueSource(strings = {"init-test.xml", "init-test.yaml", "init-test.json"})
    void rulesOfTheFileCallTheFunctions(String file) {
        assertEquals("undefined", typeOf("withVat"));

        try (GenericApplicationContext context = load(file)) {
            Rule rule = context.getBean("LargeOrder", Rule.class);
            RuleContext large = price(149.95);
            assertTrue(rule.run(large).status().isPass());
            assertEquals(179.94, ((Number) large.getBindings().getValue("total", Object.class)).doubleValue());
            assertFalse(rule.run(price(19.99)).status().isPass());
            assertTrue(context.getBean("SpelRule", Rule.class).isTrue(price(149.95)));
            assertFalse(context.getBean("SpelRule", Rule.class).isTrue(price(19.99)));
        }

        assertEquals("undefined", typeOf("withVat"));
    }

    @Test
    void aSecondContextWithTheSameFileStarts() {
        try (GenericApplicationContext first = load("init-test.yaml"); GenericApplicationContext second = load("init-test.yaml")) {
            assertTrue(first.getBean("LargeOrder", Rule.class).isTrue(price(149.95)));
            assertTrue(second.getBean("LargeOrder", Rule.class).isTrue(price(149.95)));
        }

        assertEquals("undefined", typeOf("withVat"));
    }

    @Test
    void initsOfALaterFileAreThereForARuleRunAtStartUp() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(EarlyConfig.class)) {
            assertTrue(context.getBean(EarlyBird.class).passed);
        }
    }

    @Test
    void lazyDefinitionsStartTheInitsFirst() {
        BeanFactoryPostProcessor lazy = factory -> {
            for (String name : factory.getBeanDefinitionNames()) factory.getBeanDefinition(name).setLazyInit(true);
        };

        try (GenericApplicationContext context = load("init-test.yaml", c -> c.addBeanFactoryPostProcessor(lazy))) {
            assertTrue(context.getBean("LargeOrder", Rule.class).isTrue(price(149.95)));
        }
    }

    @Test
    void aFactoryOfTheApplicationsOwnGetsTheInits() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(OwnFactoryConfig.class)) {
            assertTrue(context.getBean(EarlyBird.class).passed);
            assertTrue(context.getBean(GraalJsScriptProcessorFactory.class).getPoolStatistics().created() > 0);
        }

        assertEquals("undefined", typeOf("round2"));
    }

    @ParameterizedTest
    @ValueSource(classes = {XmlPlaceholderConfig.class, YamlPlaceholderConfig.class})
    void placeholdersOfAnInlineInitAreResolvedOnce(Class<?> config) {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(config)) {
            assertTrue(context.getBean("Labelled", Rule.class).isTrue(price(1)));
        }
    }

    @Test
    void anUnresolvedPlaceholderNamesTheFileAndTheLine() {
        String messages = messagesOf(assertThrows(Exception.class,
                () -> new AnnotationConfigApplicationContext(UnescapedTemplateConfig.class).close()));
        assertTrue(messages.contains("The init script [template.js] of language [js] does not work: Could not resolve placeholder 'v'"), messages);
        assertTrue(messages.contains("script-init-errors/template-file.yaml:3"), messages);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "broken.yaml | does not work", "missing-file.yaml | does not exist", "url.yaml | is read from a file",
            "both.yaml | takes its script one way", "neither.yaml | takes its script one way",
            "unsupported.yaml | does not support init scripts"})
    void aBrokenInitFailsStartUpAndNamesTheLine(String file, String message) {
        String messages = messagesOf(assertThrows(Exception.class, () -> load("../script-init-errors/" + file).close()));
        assertTrue(messages.contains(message), messages);
        assertTrue(messages.contains("script-init-errors/" + file + ":3"), messages);
    }
}
