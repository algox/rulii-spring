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
package org.rulii.spring.test.annotation;

import org.junit.jupiter.api.Test;
import org.rulii.model.SourceDefinition;
import org.rulii.rule.Rule;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.config.RuleConfig;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that a rule in an XML file reached through {@code <import>} from a file {@link RuleScan#xmlLocations()}
 * names reports its own file, and the line in that file.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class RuleScanXmlImportTest {

    @Configuration
    @RuleScan(xmlLocations = "classpath:rules/xml-import/orders.xml")
    static class FileConfig {}

    @Configuration
    @RuleScan(xmlLocations = "classpath:rules/xml-import/")
    static class FolderConfig {}

    RuleScanXmlImportTest() {
        super();
    }

    private static SourceDefinition source(AnnotationConfigApplicationContext context, String rule) {
        return context.getBean(rule, Rule.class).getDefinition().getSource();
    }

    private static void assertSource(String file, int line, SourceDefinition source) {
        assertEquals(file + ":" + line, source.getFileName() + ":" + source.getLineNumber());
    }

    @Test
    void anImportedRuleReportsItsOwnFileAndLine() {
        try (var context = new AnnotationConfigApplicationContext(RuleConfig.class, FileConfig.class)) {
            assertSource("classpath:rules/xml-import/orders.xml", 13, source(context, "ImportingRule"));
            assertSource("classpath:rules/xml-import/parts/discounts.xml", 15, source(context, "ImportedRule"));
            assertSource("classpath:rules/xml-import/parts/nested.xml", 20, source(context, "NestedRule"));
        }
    }

    @Test
    void aRuleImportedByAFileOfAFolderScanReportsItsOwnFileAndLine() {
        try (var context = new AnnotationConfigApplicationContext(RuleConfig.class, FolderConfig.class)) {
            assertSource("classpath:rules/xml-import/orders.xml", 13, source(context, "ImportingRule"));

            // Spring gives an import of a scanned folder's file by its full path.
            SourceDefinition imported = source(context, "ImportedRule");
            assertTrue(imported.getFileName().endsWith("discounts.xml]"), imported.getFileName());
            assertEquals(15, imported.getLineNumber());
        }
    }
}
