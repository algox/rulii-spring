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
package org.rulii.spring.definition;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanDefinitionStoreException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.io.ByteArrayResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code rulii-spring.schema.json} judges files as the reader does: every YAML and JSON rule file
 * among the test resources passes, and each snippet below is accepted by both or rejected by both.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class YamlSchemaValidationTest {

    private static final List<Path> FIXTURE_FOLDERS = List.of(Path.of("src/test/resources/yaml"),
            Path.of("src/test/resources/rules/yaml-scan"), Path.of("src/test/resources/rules/yaml-mixed"),
            Path.of("src/test/resources/rules/script-init"));

    private final Schema schema = load();

    YamlSchemaValidationTest() {
        super();
    }

    private static Schema load() {
        try (InputStream in = YamlSchemaValidationTest.class.getResourceAsStream(YamlSchemaGenerator.SCHEMA_RESOURCE)) {
            assertNotNull(in, YamlSchemaGenerator.SCHEMA_RESOURCE);
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<Error> validate(String text, String fileName) {
        return schema.validate(text, fileName.endsWith(".json") ? InputFormat.JSON : InputFormat.YAML);
    }

    /** Null when the reader takes the file, else its message. */
    private static String readerError(String text) {
        try {
            new YamlRuleReader(new DefaultListableBeanFactory())
                    .loadDefinitions(new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8), "inline"));
            return null;
        } catch (BeanDefinitionStoreException e) {
            return e.getMessage();
        }
    }

    @Test
    void everyRuleFileAmongTheTestResourcesIsValid() throws IOException {
        Map<Path, List<Error>> failures = new LinkedHashMap<>();
        int checked = 0;
        for (Path folder : FIXTURE_FOLDERS) {
            try (Stream<Path> files = Files.walk(folder)) {
                // the twins of the XML error files are meant to be refused
                for (Path file : files.filter(p -> YamlRuleReader.isRuleFile(p.getFileName().toString()))
                        .filter(p -> !p.toString().replace('\\', '/').contains("twins/expr-error/")).toList()) {
                    List<Error> errors = validate(Files.readString(file), file.toString());
                    if (!errors.isEmpty()) failures.put(file, errors);
                    checked++;
                }
            }
        }
        assertTrue(checked >= 10, "fixtures found: " + checked);
        assertTrue(failures.isEmpty(), "schema errors: " + failures);
    }

    @Test
    void shorthandsAndPlainValuesAreAcceptedByBoth() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("flow.yaml", """
                # yaml-language-server: $schema=https://www.rulii.org/spring/rulii-spring.schema.json
                scripting: { defaultLanguage: el }
                defaults: { category: Orders, tags: [a, b] }
                ruleflows:
                  - name: Flow
                    tags: x, y
                    params: { name: n, type: java.lang.Integer, required: no }
                    context: myContext
                    commands:
                      - bind: { name: total, value: 0 }
                      - run: SomeRule
                      - run: { beanRef: SomeRule, with: { name: a, value: "1" }, onException: [ exit ] }
                      - asyncRun: { beanRef: SomeRule, as: a }
                      - asyncRun: { beanRef: SomeRule, as: b, contextMode: immutable }
                      - await: a
                      - awaitAll: a, b
                      - awaitAny: { names: [a, b], timeout: 5, unit: minutes }
                      - apply: "#ctx.total * 2"
                      - execute: { expr: "#ctx.done = true", onException: { exception: java.lang.RuntimeException, commands: [ exit ] } }
                      - when:
                          condition: "#ctx.n > 0"
                          then: [ { execute: "#ctx.x = 1" } ]
                          otherwise:
                            - exit
                      - forEach: { item: i, source: "{1, 2}", commands: [ { execute: "#ctx.i" } ] }
                      - scope
                      - command: { ref: myCommand, commands: [ exit ] }
                      - exit
                    finalizer: "#ctx.f = true"
                    returning: {}
                """);
        files.put("rules.yaml", """
                rules:
                  - name: R
                    preCondition: { language: el, expr: "#ctx.a != null" }
                    given: "#ctx.a > 1"
                    then: "#ctx.b = 1"
                rulesets:
                  - name: S
                    validating: yes
                    params:
                      - { name: a, type: java.lang.Integer, defaultValue: "0" }
                      - { name: b, type: java.lang.Integer, defaultValue: 0 }
                      - { name: c, type: java.lang.Boolean, defaultValue: { expr: true } }
                    rules:
                      - beanRef: R
                      - classRef: { class: com.example.Rule, args: [ { value: "1" } ], properties: { name: p, value: v } }
                      - notNull: { name: N, binding: a, severity: WARNING }
                      - in: { name: I, binding: a, items: [1, 2] }
                    resultExtractor: { type: java.lang.String, expr: "'x'" }
                validators:
                  - uuid: { name: U, binding: id, letterCase: LOWER_CASE, versions: "4" }
                  - mod11Check: { name: M, binding: code, treatCheck10As: X, processingDirection: LEFT_TO_RIGHT }
                  - pattern: { name: P, binding: s, pattern: "[a-z]+", flags: CASE_INSENSITIVE, caseSensitive: off }
                """);
        files.put("rules.json", """
                { "$schema": "https://www.rulii.org/spring/rulii-spring.schema.json",
                  "rules": [ { "name": "J", "given": "#ctx.a > 1", "then": ["#ctx.b = 1", "#ctx.c = 2"] } ] }
                """);

        files.forEach((name, text) -> {
            assertTrue(validate(text, name).isEmpty(), name + ": " + validate(text, name));
            String error = readerError(text);
            assertTrue(error == null, name + ": the reader refused it: " + error);
        });
    }

    @Test
    void brokenFilesAreRejectedByBoth() {
        Map<String, String> broken = new LinkedHashMap<>();
        broken.put("unknown top-level key", "rule:\n  - name: A\n");
        broken.put("unknown key in a rule", "rules:\n  - { name: A, given: \"#ctx.a\", when: \"#ctx.b\" }\n");
        broken.put("missing name", "rules:\n  - { given: \"#ctx.a\" }\n");
        broken.put("empty script", "rules:\n  - { name: A, given: \"\" }\n");
        broken.put("script map without expr", "rules:\n  - { name: A, given: { language: el } }\n");
        broken.put("bad severity", "validationRules:\n  - { name: V, errorCode: e, severity: SEVERE, given: \"#ctx.a\" }\n");
        broken.put("validator missing its option", "validators:\n  - min: { name: M, binding: x }\n");
        broken.put("bad letterCase", "validators:\n  - uuid: { name: U, binding: x, letterCase: lower }\n");
        broken.put("two keys in one item", "validators:\n  - notNull: { name: A }\n    notBlank: { name: B }\n");
        broken.put("misspelled command", "ruleflows:\n  - name: F\n    commands:\n      - runn: X\n");
        broken.put("bare command that needs content", "ruleflows:\n  - name: F\n    commands:\n      - bind\n");
        broken.put("bad hit policy", "decisionTables:\n  - name: T\n    hitPolicy: ANY\n    inputs: [ { name: a, type: x } ]\n    outputs: [ { name: b, type: x } ]\n    rows: \"| a | b |\"\n");
        broken.put("unknown key in an input", "decisionTables:\n  - name: T\n    inputs: [ { name: a, type: x, bindng: y } ]\n    outputs: [ { name: b, type: x } ]\n    rows: \"| a | b |\"\n");
        broken.put("bad unit", "ruleflows:\n  - name: F\n    commands:\n      - await: { name: a, unit: weeks }\n");
        broken.put("list as a shorthand", "ruleflows:\n  - name: F\n    commands:\n      - awaitAll: [a, b]\n");
        for (String step : List.of("run", "apply", "execute", "asyncRun", "when")) {
            broken.put("bare " + step, "ruleflows:\n  - name: F\n    commands:\n      - " + step + "\n");
            broken.put(step + " with nothing after it", "ruleflows:\n  - name: F\n    commands:\n      - " + step + ":\n");
        }
        broken.put("blank run", "ruleflows:\n  - name: F\n    commands:\n      - run: \" \"\n");
        broken.put("placeholder severity", "validators:\n  - notNull: { name: N, binding: x, severity: \"${s}\" }\n");
        broken.put("placeholder timeout", "ruleflows:\n  - name: F\n    commands:\n      - await: { name: a, timeout: \"${t}\" }\n");
        broken.put("empty required value", "validators:\n  - assertEquals: { name: A, binding: x, value: \"\" }\n");
        broken.put("blank name", "rules:\n  - { name: \" \", given: \"#ctx.a\" }\n");
        broken.put("blank expr", "rules:\n  - { name: A, given: { expr: \" \" } }\n");
        String inputs = "    inputs: [ { name: a, type: x } ]\n";
        String outputs = "    outputs: [ { name: b, type: x } ]\n";
        String rows = "    rows: \"| a | b |\"\n";
        String table = "decisionTables:\n  - name: T\n";
        broken.put("table without inputs", table + outputs + rows);
        broken.put("table with an empty inputs list", table + "    inputs: []\n" + outputs + rows);
        broken.put("table without outputs", table + inputs + rows);
        broken.put("table without rows", table + inputs + outputs);
        broken.put("rows with nothing after it", table + inputs + outputs + "    rows:\n");
        broken.put("rows without a file", table + inputs + outputs + "    rows: {}\n");
        broken.put("blank rows", table + inputs + outputs + "    rows: \" \"\n");
        broken.put("init without a script", "scripting: { init: [ { language: js } ] }\n");
        broken.put("init with a script and a file", "scripting: { init: [ { expr: x, file: a.js } ] }\n");
        broken.put("blank init", "scripting: { init: \" \" }\n");
        broken.put("init with a blank file", "scripting: { init: { file: \" \" } }\n");
        broken.put("empty init", "scripting: { init: {} }\n");
        broken.put("init with an unknown key", "scripting: { init: { fil: a.js } }\n");
        broken.put("rows with a blank file", table + inputs + outputs + "    rows: { file: \" \" }\n");
        for (String validator : List.of("in", "startsWith", "endsWith")) {
            broken.put(validator + " with nothing to compare to", "validators:\n  - " + validator + ": { name: I, binding: x }\n");
        }
        broken.put("in with an empty list", "validators:\n  - in: { name: I, binding: x, items: [] }\n");
        broken.put("when without then", "ruleflows:\n  - name: F\n    commands:\n      - when: { condition: \"true\" }\n");
        broken.put("when without a condition", "ruleflows:\n  - name: F\n    commands:\n      - when: { then: [ exit ] }\n");
        broken.put("forEach without a source", "ruleflows:\n  - name: F\n    commands:\n      - forEach: { item: i, commands: [ exit ] }\n");
        broken.put("a map where a list goes", "rules:\n  name: A\n");
        broken.put("a scalar rule", "rules:\n  - A\n");

        List<String> problems = new ArrayList<>();
        broken.forEach((what, text) -> {
            if (validate(text, "broken.yaml").isEmpty()) problems.add(what + ": the schema accepts it");
            if (readerError(text) == null) problems.add(what + ": the reader accepts it");
        });
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /** The reader leaves this one to the bean, so it is the schema's alone. */
    @Test
    void aValidationRuleWithoutGivenIsFlagged() {
        assertFalse(validate("validationRules:\n  - { name: V, errorCode: e }\n", "broken.yaml").isEmpty());
        assertTrue(validate("validationRules:\n  - { name: V, errorCode: e, given: \"#ctx.a\" }\n", "fine.yaml").isEmpty());
    }

    @Test
    void theReaderIgnoresASchemaKey() {
        assertFalse(readerError("{ \"$schema\": \"https://www.rulii.org/spring/rulii-spring.schema.json\" }") != null);
    }
}
