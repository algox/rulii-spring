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
import org.rulii.decisiontable.CellSource;
import org.rulii.decisiontable.DecisionRow;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.config.RuleConfig;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A table read from a rule file keeps its cells as written, placeholders included, whatever the format. The context
 * has a {@link PropertySourcesPlaceholderConfigurer}, as every Spring Boot application does: it replaces the
 * placeholders of plain text in a bean definition before rulii sees them, so the cells must not travel as plain text.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableWrittenCellsTest {

    @Configuration
    @Import(RuleConfig.class)
    static class PlaceholderConfig {
        @Bean
        static PropertySourcesPlaceholderConfigurer placeholders() { return new PropertySourcesPlaceholderConfigurer(); }
    }

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/decision-table-written/written.yaml")
    static class YamlConfig extends PlaceholderConfig { }

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/decision-table-written/written.json")
    static class JsonConfig extends PlaceholderConfig { }

    @Configuration
    @RuleScan(xmlLocations = "classpath:rules/decision-table-written/written.xml")
    static class XmlConfig extends PlaceholderConfig { }

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/decision-table-written/written-file.yaml")
    static class RowsFileConfig extends PlaceholderConfig { }

    DecisionTableWrittenCellsTest() {
        super();
    }

    private static void check(Class<?> config) {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",
                    Map.of("limit.price", "4242", "limit.fee", "5151", "limit.note", "real")));
            context.register(config);
            context.refresh();

            DecisionTable table = context.getBean("fee", DecisionTable.class);
            DecisionRow row = table.getRows().get(0);
            assertEquals(new CellSource("> ${limit.price:77}", "> 4242", null), row.getInputSources().get(0));
            assertEquals("= '${limit.note:n}'", row.getOutputSources().get(1).written());
            assertEquals("= 'real'", row.getOutputSources().get(1).resolved());
            assertEquals(new CellSource("${limit.fee:9}", "5151", null), table.getDefaultSource("fee"));
        }
    }

    @Test
    void yaml() { check(YamlConfig.class); }

    @Test
    void json() { check(JsonConfig.class); }

    @Test
    void xml() { check(XmlConfig.class); }

    @Test
    void rowsInAFileOfTheirOwn() { check(RowsFileConfig.class); }
}
