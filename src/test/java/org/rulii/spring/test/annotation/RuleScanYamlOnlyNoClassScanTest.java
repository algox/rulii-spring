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
import org.junit.jupiter.api.extension.ExtendWith;
import org.rulii.registry.RuleRegistry;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.config.RuleRegistrarMetaInfo;
import org.rulii.spring.testrules.yamlonly.YamlOnlyScanConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A {@code yamlLocations}-only {@link RuleScan} loads files only: the folder's YAML, YML and JSON
 * files are registered, and the config class's own package is not scanned
 * ({@code YamlOnlyNeighborRule} must stay unregistered).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = YamlOnlyScanConfig.class)
class RuleScanYamlOnlyNoClassScanTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private RuleRegistry ruleRegistry;

    @Autowired
    private RuleRegistrarMetaInfo metaInfo;

    RuleScanYamlOnlyNoClassScanTest() {
        super();
    }

    @Test
    void yamlYmlAndJsonFilesInTheFolderAreRegistered() {
        assertNotNull(ruleRegistry.getRule("YamlDeclaredAgeRule"), "from scan-rules.yaml");
        assertNotNull(ruleRegistry.getRule("YamlDeclaredPositiveRule"), "from scan-more.yml");
        assertNotNull(ruleRegistry.getRule("JsonDeclaredRule"), "from scan-json.json");
        assertNotNull(ruleRegistry.getRuleSet("YamlDeclaredRuleSet"));
    }

    @Test
    void subfoldersAreNotRead() {
        assertFalse(context.containsBean("YamlNestedRule"), "a folder scan reads the folder's own files only");
    }

    @Test
    void neighborRuleClassIsNotScanned() {
        assertFalse(context.containsBean("YamlOnlyNeighborRule"),
                "yamlLocations-only @RuleScan must not scan the config class's own package");
        assertNull(ruleRegistry.getRule("YamlOnlyNeighborRule"));
    }

    @Test
    void metaInfoReflectsYamlOnlyScan() {
        assertTrue(metaInfo.rulePackages().isEmpty(), "no packages should have been class-scanned");
        assertEquals(0, metaInfo.ruleCount());
        assertTrue(metaInfo.xmlLocations().isEmpty());
        assertTrue(metaInfo.xmlFiles().isEmpty());
        assertEquals(List.of("classpath:rules/yaml-scan/"), metaInfo.yamlLocations());
        assertEquals(List.of("classpath:rules/yaml-scan/scan-json.json", "classpath:rules/yaml-scan/scan-more.yml",
                "classpath:rules/yaml-scan/scan-rules.yaml"), metaInfo.yamlFiles().stream().sorted().toList());
    }
}
