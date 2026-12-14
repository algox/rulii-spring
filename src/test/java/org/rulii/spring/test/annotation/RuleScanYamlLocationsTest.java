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
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.model.SourceDefinition;
import org.rulii.model.UnrulyException;
import org.rulii.rule.Rule;
import org.rulii.ruleset.RuleSet;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.config.RuleRegistrarMetaInfo;
import org.rulii.spring.definition.RuleFileSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.rulii.spring.config.RuleConfig;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link RuleScan#yamlLocations()}: the three location forms, the files a scan skips, the errors
 * startup fails with, loading next to classes and XML, sources, and the merged meta-info.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class RuleScanYamlLocationsTest {

    RuleScanYamlLocationsTest() {
        super();
    }

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/yaml-scan/scan-more.yml")
    static class FileConfig {}

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/yaml-scan")
    static class FolderWithoutSlashConfig {}

    @Configuration
    @RuleScan(yamlLocations = "classpath*:rules/yaml-scan/**/*")
    static class PatternConfig {}

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/yaml-scan/no-such-file.yaml")
    static class MissingFileConfig {}

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/xml-scan/xml-scan-rules.xml")
    static class XmlFileConfig {}

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/yaml-scan/readme.txt")
    static class TextFileConfig {}

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/no-such-folder/")
    static class EmptyFolderConfig {}

    @Configuration
    @Import(RuleConfig.class)
    @RuleScan(scanBasePackages = "org.rulii.spring.test.rules.xmlscan",
            xmlLocations = "classpath:rules/xml-scan/",
            yamlLocations = "classpath:rules/yaml-mixed/mixed.yaml")
    static class AllThreeConfig {}

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/yaml-scan/scan-more.yml")
    static class SecondScanA {}

    @Configuration
    @RuleScan(xmlLocations = "classpath:rules/xml-scan/", yamlLocations = "classpath:rules/yaml-scan/scan-json.json")
    static class SecondScanB {}

    private static AnnotationConfigApplicationContext start(Class<?>... configs) {
        return new AnnotationConfigApplicationContext(configs);
    }

    private static UnrulyException startupFailure(Class<?> config) {
        Exception ex = assertThrows(Exception.class, () -> {
            try (AnnotationConfigApplicationContext context = start(config)) {
                context.getBeanDefinitionCount();
            }
        });
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof UnrulyException unruly) return unruly;
        }
        return fail("Startup failure should be caused by UnrulyException, but was: " + ex);
    }

    private static RuleContext context(String name, Object value) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind(name, value);
        return RuleContext.builder().with(bindings).build();
    }

    @Test
    void fileLoadsThatFileOnly() {
        try (AnnotationConfigApplicationContext context = start(FileConfig.class)) {
            assertTrue(context.containsBean("YamlDeclaredPositiveRule"));
            assertFalse(context.containsBean("YamlDeclaredAgeRule"));
            assertFalse(context.containsBean("JsonDeclaredRule"));

            RuleRegistrarMetaInfo metaInfo = context.getBean(RuleRegistrarMetaInfo.class);
            assertEquals(List.of("classpath:rules/yaml-scan/scan-more.yml"), metaInfo.yamlFiles(),
                    "a file is known by its location as written");
        }
    }

    @Test
    void loadedRulesRunAndCarryTheirFileAndLine() {
        try (AnnotationConfigApplicationContext context = start(FileConfig.class)) {
            Rule rule = context.getBean("YamlDeclaredPositiveRule", Rule.class);
            assertTrue(rule.isTrue(context("value", 5)));
            assertFalse(rule.isTrue(context("value", -5)));

            SourceDefinition source = rule.getDefinition().getSource();
            assertEquals("classpath:rules/yaml-scan/scan-more.yml", source.getFileName());
            assertEquals(2, source.getLineNumber());

            Object beanSource = context.getBeanFactory().getBeanDefinition("YamlDeclaredPositiveRule").getSource();
            RuleFileSource fileSource = assertInstanceOf(RuleFileSource.class, beanSource);
            assertEquals("classpath:rules/yaml-scan/scan-more.yml", fileSource.location());
            assertEquals(2, fileSource.line());
        }
    }

    @Test
    void folderWithoutTrailingSlashIsAFolder() {
        try (AnnotationConfigApplicationContext context = start(FolderWithoutSlashConfig.class)) {
            assertTrue(context.containsBean("YamlDeclaredAgeRule"));
            assertTrue(context.containsBean("YamlDeclaredPositiveRule"));
            assertTrue(context.containsBean("JsonDeclaredRule"));
            assertFalse(context.containsBean("YamlNestedRule"));

            assertEquals(List.of("classpath:rules/yaml-scan/scan-json.json", "classpath:rules/yaml-scan/scan-more.yml",
                            "classpath:rules/yaml-scan/scan-rules.yaml"),
                    context.getBean(RuleRegistrarMetaInfo.class).yamlFiles().stream().sorted().toList(),
                    "a folder scan labels each file as the folder plus its name");
        }
    }

    @Test
    void patternLoadsMatchesInSubfoldersAndSkipsOtherFiles() {
        try (AnnotationConfigApplicationContext context = start(PatternConfig.class)) {
            assertTrue(context.containsBean("YamlDeclaredAgeRule"));
            assertTrue(context.containsBean("YamlDeclaredPositiveRule"));
            assertTrue(context.containsBean("JsonDeclaredRule"));
            assertTrue(context.containsBean("YamlNestedRule"));

            List<String> files = context.getBean(RuleRegistrarMetaInfo.class).yamlFiles();
            assertEquals(4, files.size(), "readme.txt is skipped: " + files);
            assertTrue(files.stream().noneMatch(f -> f.endsWith(".txt")), files.toString());
        }
    }

    @Test
    void missingFileFailsStartup() {
        UnrulyException e = startupFailure(MissingFileConfig.class);
        assertEquals("YAML rule file not found [classpath:rules/yaml-scan/no-such-file.yaml]", e.getMessage());
    }

    @Test
    void xmlFileFailsStartupAndPointsToXmlLocations() {
        UnrulyException e = startupFailure(XmlFileConfig.class);
        assertEquals("[classpath:rules/xml-scan/xml-scan-rules.xml] is not a YAML or JSON rule file: yamlLocations"
                + " loads .yaml, .yml and .json files; use xmlLocations for XML.", e.getMessage());
    }

    @Test
    void otherFileFailsStartup() {
        UnrulyException e = startupFailure(TextFileConfig.class);
        assertEquals("[classpath:rules/yaml-scan/readme.txt] is not a YAML or JSON rule file: yamlLocations"
                + " loads .yaml, .yml and .json files.", e.getMessage());
    }

    @Test
    void emptyFolderLoadsNothing() {
        try (AnnotationConfigApplicationContext context = start(EmptyFolderConfig.class)) {
            RuleRegistrarMetaInfo metaInfo = context.getBean(RuleRegistrarMetaInfo.class);
            assertEquals(List.of("classpath:rules/no-such-folder/"), metaInfo.yamlLocations());
            assertTrue(metaInfo.yamlFiles().isEmpty());
        }
    }

    @Test
    void classesXmlAndYamlTogether() {
        try (AnnotationConfigApplicationContext context = start(AllThreeConfig.class)) {
            assertTrue(context.containsBean("XmlScanRule1"), "class rule");
            assertTrue(context.containsBean("XmlDeclaredAgeRule"), "XML rule");

            RuleSet<?> ruleSet = context.getBean("MixedRuleSet", RuleSet.class);
            assertEquals(List.of("XmlScanRule1", "XmlDeclaredAgeRule", "MixedInlineRule"),
                    ruleSet.getRules().stream().map(Rule::getName).toList(),
                    "a YAML rule set refers to a class rule and an XML rule");

            RuleRegistrarMetaInfo metaInfo = context.getBean(RuleRegistrarMetaInfo.class);
            assertEquals(List.of("org.rulii.spring.test.rules.xmlscan"), metaInfo.rulePackages());
            assertEquals(List.of("classpath:rules/xml-scan/"), metaInfo.xmlLocations());
            assertEquals(List.of("classpath:rules/xml-scan/xml-scan-rules.xml"), metaInfo.xmlFiles());
            assertEquals(List.of("classpath:rules/yaml-mixed/mixed.yaml"), metaInfo.yamlLocations());
            assertEquals(List.of("classpath:rules/yaml-mixed/mixed.yaml"), metaInfo.yamlFiles());
            assertEquals(2, metaInfo.ruleCount(), "ruleCount counts rule classes only");
        }
    }

    @Test
    void metaInfoOfSeveralScansIsMerged() {
        try (AnnotationConfigApplicationContext context = start(SecondScanA.class, SecondScanB.class)) {
            assertEquals(1, context.getBeansOfType(RuleRegistrarMetaInfo.class).size());
            RuleRegistrarMetaInfo metaInfo = context.getBean(RuleRegistrarMetaInfo.class);
            assertEquals(List.of("classpath:rules/xml-scan/"), metaInfo.xmlLocations());
            assertEquals(List.of("classpath:rules/yaml-scan/scan-more.yml", "classpath:rules/yaml-scan/scan-json.json"),
                    metaInfo.yamlLocations());
            assertEquals(List.of("classpath:rules/yaml-scan/scan-more.yml", "classpath:rules/yaml-scan/scan-json.json"),
                    metaInfo.yamlFiles());
            assertTrue(context.containsBean("YamlDeclaredPositiveRule"));
            assertTrue(context.containsBean("JsonDeclaredRule"));
            assertTrue(context.containsBean("XmlDeclaredAgeRule"));
        }
    }
}
