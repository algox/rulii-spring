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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a YAML rule file may contain: for each element, its attributes (with the XML schema's
 * defaults and the few restricted values), its child elements, and whether it holds commands. The
 * names are the parsers' names, the XML schema's; a YAML key is that name in camelCase
 * ({@link #yamlKey(String)}), so the two spellings cannot drift. A repeated child is written as a list
 * under a plural key ({@code params}, {@code items}).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class YamlSpec {

    /** One element: attributes, children and how a scalar or a list may stand for it. */
    static final class Element {

        final String name;
        final Set<String> attributes = new LinkedHashSet<>();
        final Set<String> required = new LinkedHashSet<>();
        final Map<String, String> defaults = new LinkedHashMap<>();
        final Map<String, Set<String>> allowedValues = new LinkedHashMap<>();
        final Set<String> listAttributes = new LinkedHashSet<>();
        /** Attributes the XML schema types as boolean: YAML's boolean forms (yes, on, ...) are read as true/false there only. */
        final Set<String> booleans = new LinkedHashSet<>();
        /** Attributes the XML schema types as a whole number (or a comma list of them). */
        final Set<String> integers = new LinkedHashSet<>();
        /** The {@link #integers} the XML schema takes no {@code ${...}} placeholder for. */
        final Set<String> literals = new LinkedHashSet<>();
        final Map<String, Child> children = new LinkedHashMap<>();
        /** The children the XML schema requires, by element name; for a repeated one, at least one. */
        final Set<String> requiredChildren = new LinkedHashSet<>();
        /** The element has a text body (a script, or an item's value). */
        boolean text;
        /** The text is a script: an empty one is an error. */
        boolean script;
        /** The element may be written with no content at all: {@code - exit}, {@code returning: {}}. */
        boolean emptyAllowed;
        /** The attribute a plain scalar stands for when the element has no text body. */
        String shorthand;
        /** The element holds commands, under the key {@code commands}. */
        boolean commands;
        /** A plain list stands for the element's commands ({@code then: [ ... ]}). */
        boolean listIsCommands;
        /** The element is a list of one-key maps, each naming its member ({@code rules} in a rule set). */
        Map<String, Element> members;

        Element(String name) {
            super();
            this.name = name;
        }

        Element attributes(String... names) {
            Collections.addAll(attributes, names);
            return this;
        }

        Element required(String... names) {
            Collections.addAll(attributes, names);
            Collections.addAll(required, names);
            return this;
        }

        Element defaultValue(String attribute, String value) {
            attributes.add(attribute);
            defaults.put(attribute, value);
            return this;
        }

        Element allowed(String attribute, String... values) {
            allowedValues.put(attribute, Set.of(values));
            return this;
        }

        Element listAttribute(String attribute) {
            listAttributes.add(attribute);
            return this;
        }

        Element booleans(String... names) {
            Collections.addAll(attributes, names);
            Collections.addAll(booleans, names);
            return this;
        }

        Element integers(String... names) {
            Collections.addAll(attributes, names);
            Collections.addAll(integers, names);
            return this;
        }

        Element literals(String... names) {
            Collections.addAll(literals, names);
            return this;
        }

        Element child(Element child) {
            children.put(child.name, new Child(child, false, yamlKey(child.name)));
            return this;
        }

        Element children(Element child, String pluralKey) {
            children.put(child.name, new Child(child, true, pluralKey));
            return this;
        }

        Element requiredChildren(String... names) {
            Collections.addAll(requiredChildren, names);
            return this;
        }

        @Override
        public String toString() {
            return "YamlSpec.Element{" + name + "}";
        }
    }

    /**
     * A child element as its parent declares it.
     *
     * @param spec    the child's own spec.
     * @param many    whether it may repeat (a list in YAML).
     * @param yamlKey the key it is written under.
     */
    record Child(Element spec, boolean many, String yamlKey) { }

    /** The key a flow body is written under. */
    static final String COMMANDS_KEY = "commands";

    /** The top-level key a JSON file names its schema with, for editors; ignored. */
    static final String SCHEMA = "$schema";

    /** Top-level keys of a file. */
    static final String SCRIPTING = "scripting", DEFAULTS = "defaults", IMPORTS = "imports", RULES = "rules",
            VALIDATION_RULES = "validationRules", VALIDATORS = "validators", RULESETS = "rulesets", RULEFLOWS = "ruleflows",
            DECISION_TABLES = "decisionTables";

    static final Element SCRIPTING_SPEC = scripting();
    static final Element DEFAULTS_SPEC = new Element("defaults").attributes("category", "tags").listAttribute("tags");
    /** The validator options the XML schema types as boolean (kept equal to it by YamlSpecXsdDriftTest); before PREDEFINED. */
    private static final Set<String> VALIDATOR_BOOLEANS = Set.of("failOnNull", "inclusive", "allowSpace", "caseSensitive",
            "allowEmpty", "allowNil", "allowLocal", "allowTopLevelDomain", "anyDomain", "ignoreNonDigitCharacters");
    /** The validator options the XML schema types as whole numbers whatever the validator (min and max depend on it). */
    private static final Set<String> VALIDATOR_INTEGERS = Set.of("checkDigitIndex", "startIndex", "endIndex", "multiplier",
            "weight", "threshold", "port", "maxIntegerDigits", "maxFractionDigits", "versions", "variants");
    static final Element RULE = rule();
    static final Element VALIDATION_RULE = validationRule();
    static final Map<String, Element> PREDEFINED = predefined();
    static final Map<String, Element> COMMANDS = new LinkedHashMap<>();
    static final Element RULESET = ruleset();
    static final Element RULEFLOW = ruleflow();
    static final Element DECISION_TABLE = decisionTable();

    private YamlSpec() {
        super();
    }

    /**
     * The YAML key for a parser name: {@code pre-condition} becomes {@code preCondition}; a name
     * without a hyphen is unchanged.
     *
     * @param name the parser (XML) name.
     * @return the key.
     */
    static String yamlKey(String name) {
        StringBuilder result = new StringBuilder(name.length());
        boolean upper = false;
        for (char c : name.toCharArray()) {
            if (c == '-') {
                upper = true;
            } else {
                result.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return result.toString();
    }

    private static Element script(String name) {
        Element result = new Element(name).attributes("expr", "language");
        result.text = true;
        result.script = true;
        return result;
    }

    private static Element resultScript(String name) {
        return script(name).attributes("type");
    }

    private static Element named(String name) {
        return new Element(name).required("name").attributes("description", "category", "tags").listAttribute("tags");
    }

    private static Element scripting() {
        Element init = new Element("init").attributes("expr", "language", "file");
        init.text = true;
        return new Element("scripting").defaultValue("defaultLanguage", "el").children(init, "init");
    }

    private static Element rule() {
        return named("rule")
                .child(script("pre-condition"))
                .child(script("given"))
                .children(script("then"), "then")
                .child(script("otherwise"));
    }

    private static Element validationRule() {
        return named("validationRule")
                .required("errorCode")
                .defaultValue("severity", "ERROR")
                .attributes("errorMessage", "defaultMessage")
                .allowed("severity", "FATAL", "ERROR", "WARNING", "INFO")
                .child(script("given"));
    }

    private static Map<String, Element> predefined() {
        Map<String, Element> result = new LinkedHashMap<>();
        for (String type : PredefinedValidationRuleFactoryBean.TYPES) {
            Element element = named(type)
                    .attributes("binding", "expr", "language", "errorCode", "severity", "errorMessage")
                    .allowed("severity", "FATAL", "ERROR", "WARNING", "INFO");
            element.text = true;
            element.attributes.addAll(PredefinedValidationRuleFactoryBean.COMMON_OPTIONS);
            element.attributes.addAll(PredefinedValidationRuleFactoryBean.OPTIONS.getOrDefault(type, List.of()));
            switch (type) {
                case "min", "decimalMin", "durationMin" -> element.required("min");
                case "max", "decimalMax", "durationMax" -> element.required("max");
                case "size" -> element.required("min", "max");
                case "codePointLength" -> element.required("min", "max").allowed("normalization", "NFC", "NFD", "NFKC", "NFKD");
                case "digits" -> element.required("maxIntegerDigits", "maxFractionDigits");
                case "pattern" -> element.required("pattern").defaultValue("caseSensitive", "true");
                case "assertEquals", "assertNotEquals" -> element.required("value");
                case "startsWith" -> element.children(item("prefix"), "prefixes").requiredChildren("prefix");
                case "endsWith" -> element.children(item("suffix"), "suffixes").requiredChildren("suffix");
                case "in" -> element.children(item("item"), "items").requiredChildren("item");
                case "normalized" -> element.allowed("form", "NFC", "NFD", "NFKC", "NFKD");
                case "uuid" -> element.allowed("letterCase", "LOWER_CASE", "UPPER_CASE", "INSENSITIVE");
                case "mod11Check" -> element.allowed("processingDirection", "RIGHT_TO_LEFT", "LEFT_TO_RIGHT");
                case "ean" -> element.allowed("type", "EAN13", "EAN8");
                case "isbn" -> element.allowed("type", "ISBN_10", "ISBN_13", "ANY");
                default -> { }
            }
            element.attributes.stream().filter(VALIDATOR_BOOLEANS::contains).forEach(element.booleans::add);
            element.attributes.stream().filter(VALIDATOR_INTEGERS::contains).forEach(element.integers::add);
            if (Set.of("min", "max", "size", "codePointLength").contains(type)) {
                element.attributes.stream().filter(a -> a.equals("min") || a.equals("max")).forEach(element.integers::add);
            }
            result.put(type, element);
        }
        return Collections.unmodifiableMap(result);
    }

    private static Element item(String name) {
        Element result = new Element(name);
        result.text = true;
        return result;
    }

    private static Element param() {
        return new Element("param")
                .required("name", "type")
                .defaultValue("required", "true")
                .booleans("required")
                .attributes("description")
                .child(script("default-value"));
    }

    private static Element ruleset() {
        Element rules = new Element("rules");
        rules.members = new LinkedHashMap<>();
        rules.members.put("rule", RULE);
        rules.members.put("validationRule", VALIDATION_RULE);
        Element beanRef = new Element("bean-ref").required("name");
        beanRef.shorthand = "name";
        rules.members.put("bean-ref", beanRef);
        rules.members.put("class-ref", new Element("class-ref").required("class")
                .children(new Element("arg").attributes("value", "ref", "type"), "args")
                .children(new Element("property").required("name").attributes("value", "ref", "type"), "properties"));
        rules.members.putAll(PREDEFINED);

        return named("ruleset")
                .defaultValue("validating", "false")
                .booleans("validating")
                .attributes("result-type")
                .children(param(), "params")
                .child(script("pre-condition"))
                .child(script("initializer"))
                .child(rules)
                .child(script("stop-condition"))
                .child(script("finalizer"))
                .child(resultScript("result-extractor"))
                .child(script("error-handler"));
    }

    private static Element commandsHolder(String name) {
        Element result = new Element(name);
        result.commands = true;
        return result;
    }

    private static Element handler() {
        Element result = commandsHolder("on-exception").defaultValue("exception", "java.lang.Exception");
        result.listIsCommands = true;
        return result;
    }

    private static Element with() {
        return new Element("with").required("name", "value");
    }

    private static Element ruleflow() {
        Element bind = new Element("bind").required("name").attributes("scope", "value", "ref", "expr", "language");
        bind.text = true;
        Element run = new Element("run").attributes("bean-ref", "name", "class", "as", "scope")
                .children(with(), "with").child(handler());
        run.shorthand = "name";
        Element apply = new Element("apply").attributes("as", "scope", "expr", "language")
                .children(with(), "with").child(handler());
        apply.text = true;
        Element execute = new Element("execute").attributes("expr", "language").child(handler());
        execute.text = true;
        Element thenRun = commandsHolder("then-run").required("result");
        Element asyncRun = new Element("async-run").attributes("bean-ref", "name", "class", "as")
                .defaultValue("context-mode", "shared")
                .allowed("context-mode", "shared", "immutable")
                .child(thenRun).child(handler());
        Element await = timed(new Element("await").required("name"));
        await.shorthand = "name";
        Element awaitAll = timed(new Element("await-all").required("names").listAttribute("names"));
        awaitAll.shorthand = "names";
        Element awaitAny = timed(new Element("await-any").required("names").listAttribute("names"));
        awaitAny.shorthand = "names";
        Element then = commandsHolder("then");
        then.listIsCommands = true;
        Element otherwise = commandsHolder("otherwise");
        otherwise.listIsCommands = true;
        Element when = new Element("when").child(script("condition")).child(then).child(otherwise).requiredChildren("then");
        Element forEach = commandsHolder("for-each").required("item").child(script("source")).child(script("stop-condition"));
        Element scope = commandsHolder("scope").attributes("name");
        Element exit = new Element("exit");
        exit.emptyAllowed = true;
        Element command = commandsHolder("command").required("ref");
        command.shorthand = "ref";

        for (Element element : List.of(bind, run, apply, execute, asyncRun, await, awaitAll, awaitAny, when, forEach,
                scope, exit, command)) {
            COMMANDS.put(element.name, element);
        }

        Element context = new Element("context").required("ref");
        context.shorthand = "ref";
        Element returning = resultScript("returning");
        returning.emptyAllowed = true;

        Element result = named("ruleflow")
                .attributes("result-type")
                .child(context)
                .children(param(), "params")
                .child(handler())
                .child(script("finalizer"))
                .child(returning);
        result.commands = true;
        return result;
    }

    private static Element decisionTable() {
        Element input = new Element("input").required("name", "type")
                .attributes("binding", "expr", "language", "allowedValues").listAttribute("allowedValues");
        Element output = new Element("output").required("name", "type")
                .attributes("default", "language", "allowedValues").listAttribute("allowedValues");
        Element rows = new Element("rows").attributes("file");
        rows.text = true;

        return named("decisionTable")
                .defaultValue("hitPolicy", "FIRST")
                .defaultValue("noMatch", "EMPTY")
                .attributes("language")
                .allowed("hitPolicy", "FIRST", "UNIQUE", "COLLECT")
                .allowed("noMatch", "EMPTY", "ERROR")
                .children(param(), "params")
                .child(script("pre-condition"))
                .child(script("initializer"))
                .children(input, "inputs")
                .children(output, "outputs")
                .child(rows)
                .requiredChildren("input", "output", "rows")
                .child(script("finalizer"))
                .child(script("error-handler"));
    }

    private static Element timed(Element element) {
        return element.integers("timeout").literals("timeout").defaultValue("unit", "seconds")
                .allowed("unit", "nanoseconds", "microseconds", "milliseconds", "seconds", "minutes", "hours", "days");
    }
}
