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
package org.rulii.spring.test.xml;

import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.rule.Rule;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.spring.definition.RuleFactoryBean;
import org.rulii.spring.definition.RuliiNamespaceHandler;
import org.springframework.beans.factory.xml.DefaultNamespaceHandlerResolver;
import org.springframework.beans.factory.xml.PluggableSchemaResolver;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.xml.sax.InputSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that META-INF/spring.schemas maps both URL variants of the rulii schema
 * location to the XSD bundled in the jar, so schema validation never goes to the network.
 *
 * <p>Regression test: only the {@code http://} URL was mapped, while all documentation
 * and example files declare the {@code https://} URL in {@code xsi:schemaLocation}.
 * Spring's {@link PluggableSchemaResolver} matches systemIds exactly, so every context
 * refresh silently fetched the XSD from www.rulii.org and failed on offline builds.
 *
 * @author Max Arulananthan
 * @since 2.0
 */
class SchemaMappingTest {

    private final PluggableSchemaResolver resolver =
            new PluggableSchemaResolver(SchemaMappingTest.class.getClassLoader());

    @Test
    void httpsSchemaUrlResolvesToBundledXsd() throws Exception {
        InputSource source = resolver.resolveEntity(null, "https://www.rulii.org/spring/rulii-spring.xsd");
        assertNotNull(source, "https schema URL must resolve to the XSD bundled in the jar");
    }

    @Test
    void httpSchemaUrlResolvesToBundledXsd() throws Exception {
        InputSource source = resolver.resolveEntity(null, "http://www.rulii.org/spring/rulii-spring.xsd");
        assertNotNull(source, "http schema URL must resolve to the XSD bundled in the jar");
    }

    // ------------------------------------------------------------------
    // 2.4: the parsers moved from org.rulii.spring.xml to org.rulii.spring.definition. An XML file
    // written for 2.3.0 names only the namespace and the XSD location, so it must load unchanged.
    // ------------------------------------------------------------------

    @Test
    void classpathSchemaLocationStillResolves() {
        assertTrue(new ClassPathResource("org/rulii/spring/xml/rulii-spring.xsd").exists(),
                "the XSD stays at the resource path the docs give, whatever the Java package");
    }

    @Test
    void namespaceResolvesToTheMovedHandler() {
        Object handler = new DefaultNamespaceHandlerResolver(SchemaMappingTest.class.getClassLoader())
                .resolve("http://www.rulii.org/schema/rulii");
        assertInstanceOf(RuliiNamespaceHandler.class, handler);
    }

    @Test
    void xmlWrittenForTheClasspathSchemaLocationLoadsAndRuns() {
        try (GenericXmlApplicationContext context = new GenericXmlApplicationContext("classpath:rules/schema-location/classpath-xsd-test.xml")) {
            assertEquals(RuleFactoryBean.class.getName(), context.getBeanFactory().getBeanDefinition("ClasspathXsdRule").getBeanClassName());
            Bindings bindings = Bindings.builder().standard();
            bindings.bind("value", 5);
            assertTrue(context.getBean("ClasspathXsdRule", Rule.class).isTrue(RuleContext.builder().with(bindings).build()));
            assertEquals(5, context.getBean("ClasspathXsdFlow", RuleFlow.class).run(RuleContext.builder().with(bindings).build()));
        }
    }
}
