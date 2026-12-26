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

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes {@code rulii-spring.schema.json}, the JSON Schema of YAML and JSON rule files, from
 * {@link YamlSpec}: the keys, required attributes, defaults and allowed values the reader checks, with
 * the value types (boolean, integer, patterns, where a {@code ${...}} placeholder is allowed) taken from
 * the XML schema. {@link YamlSchemaFileTest} keeps the shipped file equal to what this writes.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class YamlSchemaGenerator {

    static final String SCHEMA_RESOURCE = "/org/rulii/spring/definition/rulii-spring.schema.json";
    static final String SCHEMA_ID = "https://www.rulii.org/spring/rulii-spring.schema.json";

    /** YAML 1.1's booleans, which SnakeYAML reads, and XML Schema's 1 and 0. */
    private static final String YAML_BOOLEAN = "^(true|True|TRUE|false|False|FALSE|yes|Yes|YES|no|No|NO|on|On|ON|off|Off|OFF|1|0)$";

    /**
     * What the parsers refuse without content, though no single key is required: one target of three, a script,
     * a condition and then, or rows or an init script given as text or a file.
     */
    private static final Set<String> NEEDS_CONTENT = Set.of("run", "apply", "execute", "async-run", "when", "rows", "init");

    /** What the parsers need in a map though the XML schema cannot say so: there it may be written another way. */
    private static final Map<String, List<String>> PARSER_NEEDS = Map.of("when", List.of("condition"),
            "for-each", List.of("source"), "validationRule", List.of("given"), "rows", List.of("file"));

    /** Hover text for the top-level keys. */
    private static final Map<String, String> KEY_DESCRIPTIONS = new LinkedHashMap<>();
    /** Hover text for elements and commands, by YAML key. */
    private static final Map<String, String> DESCRIPTIONS = new LinkedHashMap<>();

    static {
        KEY_DESCRIPTIONS.put("$schema", "The schema of this file, for editors. Ignored by rulii.");
        KEY_DESCRIPTIONS.put(YamlSpec.SCRIPTING, "The script language used where a script names none, and init scripts: common functions for every script of a language.");
        KEY_DESCRIPTIONS.put(YamlSpec.DEFAULTS, "The category and tags of every definition in this file.");
        KEY_DESCRIPTIONS.put(YamlSpec.IMPORTS, "Files read before this one: .yaml, .yml, .json or .xml, relative to this file or with a prefix such as classpath:.");
        KEY_DESCRIPTIONS.put(YamlSpec.RULES, "Rules: a condition (given) and actions (then, otherwise).");
        KEY_DESCRIPTIONS.put(YamlSpec.VALIDATION_RULES, "Validation rules: a condition that records a violation with an error code when it is false.");
        KEY_DESCRIPTIONS.put(YamlSpec.VALIDATORS, "Predefined validators, each a one-key map naming its type: - notNull: { name: X, binding: y }.");
        KEY_DESCRIPTIONS.put(YamlSpec.RULESETS, "Rule sets: rules run in order, with parameters and lifecycle scripts.");
        KEY_DESCRIPTIONS.put(YamlSpec.RULEFLOWS, "Rule flows: commands run in order, with branches, loops, scopes and async runs.");
        KEY_DESCRIPTIONS.put(YamlSpec.DECISION_TABLES, "Decision tables: input and output columns, a hit policy and rows, as text or from a file.");

        DESCRIPTIONS.put("rule", "A rule. given is its condition; then and otherwise are its actions.");
        DESCRIPTIONS.put("validationRule", "A validation rule: when given is false, a violation with errorCode is recorded.");
        DESCRIPTIONS.put("ruleset", "A rule set: its rules run in order.");
        DESCRIPTIONS.put("ruleflow", "A rule flow: its commands run in order.");
        DESCRIPTIONS.put("decisionTable", "A decision table: each row is a rule; the hit policy (FIRST, UNIQUE, COLLECT) decides which rows give the result.");
        DESCRIPTIONS.put("input", "An input column: the binding of its name, another binding, or the value of expr.");
        DESCRIPTIONS.put("output", "An output column, with an optional default for when no row matches.");
        DESCRIPTIONS.put("rows", "The rows: a pipe grid as text, or { file: ... } naming a pipe grid or .csv file (relative to this file, classpath: or file:).");
        DESCRIPTIONS.put("init", "Common functions for a script language, added before any rule is built: the script as text, as { language, expr }, or as { language, file } (relative to this file, classpath: or file:).");
        DESCRIPTIONS.put("bind", "Binds a value: value, ref (a bean) or expr (a script).");
        DESCRIPTIONS.put("run", "Runs a rule, rule set or rule flow: a name, a beanRef or a class.");
        DESCRIPTIONS.put("apply", "Runs a script and keeps its result under as.");
        DESCRIPTIONS.put("execute", "Runs a script for its effect.");
        DESCRIPTIONS.put("asyncRun", "Starts a rule, rule set or rule flow on another thread; await it by its as name.");
        DESCRIPTIONS.put("await", "Waits for one async run.");
        DESCRIPTIONS.put("awaitAll", "Waits for all of the named async runs.");
        DESCRIPTIONS.put("awaitAny", "Waits for the first of the named async runs.");
        DESCRIPTIONS.put("when", "Runs then when condition is true, otherwise when it is false.");
        DESCRIPTIONS.put("forEach", "Runs its commands once for each value of source, bound as item.");
        DESCRIPTIONS.put("scope", "Runs its commands in a new scope.");
        DESCRIPTIONS.put("exit", "Ends the flow.");
        DESCRIPTIONS.put("command", "Runs a custom command bean (ref) around its commands.");
        DESCRIPTIONS.put("onException", "Runs when the step fails with exception (java.lang.Exception unless named).");
        DESCRIPTIONS.put("script", "A script: written as a string, or as { language, expr }.");
        DESCRIPTIONS.put("commands", "Flow commands, each a one-key map naming the command: - run: MyRule.");
    }

    private final XsdModel xsd = XsdModel.load();
    private final Map<YamlSpec.Element, XsdModel.XsdElement> pairs = xsd.pair();
    private final Map<YamlSpec.Element, String> names = new IdentityHashMap<>();
    private final Map<String, Object> defs = new LinkedHashMap<>();

    private YamlSchemaGenerator() {
        super();
    }

    /** @return the schema, as the file holds it. */
    static String generate() {
        return new YamlSchemaGenerator().write();
    }

    private String write() {
        defs.put("scalar", map("type", List.of("string", "number", "boolean")));
        defs.put("nonBlank", map("type", List.of("string", "number", "boolean"), "pattern", "\\S"));
        defs.put("placeholder", map("type", "string", "pattern", "^\\$\\{[^}]+\\}$"));
        defs.put("boolean", map("anyOf", List.of(map("type", "boolean"), map("enum", List.of(0, 1)),
                map("type", "string", "pattern", YAML_BOOLEAN))));
        defs.put("integer", map("anyOf", List.of(map("type", "integer"), map("type", "string", "pattern", "^\\s*-?\\d+\\s*$"))));

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("$schema", described("$schema", map("type", "string")));
        properties.put(YamlSpec.SCRIPTING, described(YamlSpec.SCRIPTING, ref(YamlSpec.SCRIPTING_SPEC, null)));
        properties.put(YamlSpec.DEFAULTS, described(YamlSpec.DEFAULTS, ref(YamlSpec.DEFAULTS_SPEC, null)));
        properties.put(YamlSpec.IMPORTS, described(YamlSpec.IMPORTS, map("anyOf", List.of(
                map("type", "array", "items", map("type", "string")), map("type", "string"), map("type", "null")))));
        properties.put(YamlSpec.RULES, described(YamlSpec.RULES, list(ref(YamlSpec.RULE, null))));
        properties.put(YamlSpec.VALIDATION_RULES, described(YamlSpec.VALIDATION_RULES, list(ref(YamlSpec.VALIDATION_RULE, null))));
        properties.put(YamlSpec.VALIDATORS, described(YamlSpec.VALIDATORS, list(members("validator", YamlSpec.PREDEFINED))));
        properties.put(YamlSpec.RULESETS, described(YamlSpec.RULESETS, list(ref(YamlSpec.RULESET, null))));
        properties.put(YamlSpec.RULEFLOWS, described(YamlSpec.RULEFLOWS, list(ref(YamlSpec.RULEFLOW, null))));
        properties.put(YamlSpec.DECISION_TABLES, described(YamlSpec.DECISION_TABLES, list(ref(YamlSpec.DECISION_TABLE, null))));

        unqualifyNames(properties);

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        schema.put("$id", SCHEMA_ID);
        schema.put("title", "rulii rule file");
        schema.put("description", "Rules, validation rules, validators, rule sets, rule flows and decision tables for rulii-spring, in YAML or JSON."
                + " Load with @RuleScan(yamlLocations = ...). Generated from the reader's own specification; do not edit.");
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("additionalProperties", false);
        schema.put("$defs", defs);

        StringBuilder out = new StringBuilder();
        json(schema, 0, out);
        return out.append('\n').toString();
    }

    /** A list of definitions: a YAML list, or nothing. */
    private static Map<String, Object> list(Object item) {
        return map("anyOf", List.of(map("type", "array", "items", item), map("type", "null")));
    }

    private static Map<String, Object> described(String key, Map<String, Object> schema) {
        Map<String, Object> result = new LinkedHashMap<>();
        String text = KEY_DESCRIPTIONS.get(key);
        if (text != null) result.put("description", text);
        result.putAll(schema);
        return result;
    }

    /** A {@code $ref} to the definition of an element, writing the definition on first use. */
    private Map<String, Object> ref(YamlSpec.Element spec, String parentName) {
        return map("$ref", "#/$defs/" + define(spec, parentName));
    }

    private String define(YamlSpec.Element spec, String parentName) {
        String existing = names.get(spec);
        if (existing != null) return existing;

        String base = baseName(spec);
        String candidate = base;
        if (defs.containsKey(candidate) && parentName != null) candidate = parentName + "." + base;
        for (int n = 2; defs.containsKey(candidate); n++) candidate = base + n;
        String name = candidate;
        names.put(spec, name);
        defs.put(name, null); // reserved: commands refer to themselves

        Map<String, Object> body = body(spec, name);
        // a named element (each validator, each command) keeps its own definition, even when identical
        boolean generic = spec.script || "text".equals(base) || !name.equals(base);
        if (generic && !refersTo(body, "#/$defs/" + name)) {
            // identical definitions (the many scripts, each command's onException) share one
            for (Map.Entry<String, Object> entry : defs.entrySet()) {
                if (!entry.getKey().equals(name) && body.equals(entry.getValue())) {
                    defs.remove(name);
                    names.put(spec, entry.getKey());
                    return entry.getKey();
                }
            }
        }
        if (!generic) {
            // an identical definition named after a parent (run.onException) gives way to this plain one
            for (String other : new ArrayList<>(defs.keySet())) {
                if (other.endsWith("." + name) && body.equals(defs.get(other))) {
                    defs.remove(other);
                    names.replaceAll((element, n) -> n.equals(other) ? name : n);
                    rewriteRefs(defs, "#/$defs/" + other, "#/$defs/" + name);
                    rewriteRefs(body, "#/$defs/" + other, "#/$defs/" + name);
                }
            }
        }
        defs.put(name, body);
        return name;
    }

    /**
     * Gives a definition named after its parent ({@code run.onException}) its plain name when nothing
     * else has it: a qualified name is only needed while another definition holds the plain one.
     */
    private void unqualifyNames(Map<String, Object> properties) {
        Map<String, String> renames = new LinkedHashMap<>();
        for (String name : defs.keySet()) {
            int dot = name.lastIndexOf('.');
            if (dot < 0) continue;
            String plain = name.substring(dot + 1);
            if (!defs.containsKey(plain) && !renames.containsValue(plain)) renames.put(name, plain);
        }
        if (renames.isEmpty()) return;

        Map<String, Object> renamed = new LinkedHashMap<>();
        defs.forEach((name, body) -> renamed.put(renames.getOrDefault(name, name), body));
        defs.clear();
        defs.putAll(renamed);
        renames.forEach((from, to) -> {
            rewriteRefs(defs, "#/$defs/" + from, "#/$defs/" + to);
            rewriteRefs(properties, "#/$defs/" + from, "#/$defs/" + to);
        });
    }

    @SuppressWarnings("unchecked")
    private static void rewriteRefs(Object value, String from, String to) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> m = (Map<String, Object>) map;
            if (from.equals(m.get("$ref"))) m.put("$ref", to);
            m.values().forEach(v -> rewriteRefs(v, from, to));
        } else if (value instanceof List<?> list) {
            list.forEach(v -> rewriteRefs(v, from, to));
        }
    }

    private static boolean refersTo(Object value, String ref) {
        if (value instanceof Map<?, ?> map) return map.values().stream().anyMatch(v -> ref.equals(v) || refersTo(v, ref));
        if (value instanceof List<?> list) return list.stream().anyMatch(v -> refersTo(v, ref));
        return false;
    }

    private static String baseName(YamlSpec.Element spec) {
        if (spec.script) {
            return "script" + (spec.attributes.contains("type") ? "WithType" : "") + (spec.emptyAllowed ? "OrEmpty" : "");
        }
        if (spec.text && spec.attributes.isEmpty() && spec.children.isEmpty()) return "text";
        return YamlSpec.yamlKey(spec.name);
    }

    /** Whether an element may be written with no content at all, as the reader and the parsers take it. */
    private static boolean mayBeEmpty(YamlSpec.Element spec) {
        return spec.emptyAllowed || (spec.required.isEmpty() && !spec.script && !NEEDS_CONTENT.contains(spec.name));
    }

    /** What may be written as the value of an element's key. */
    private Map<String, Object> body(YamlSpec.Element spec, String name) {
        List<Object> forms = new ArrayList<>();
        boolean noRequired = spec.required.isEmpty();

        if (mayBeEmpty(spec)) forms.add(map("type", "null"));

        if (spec.text && noRequired) {
            forms.add(map("$ref", spec.script || NEEDS_CONTENT.contains(spec.name) ? "#/$defs/nonBlank" : "#/$defs/scalar"));
        } else if (spec.shorthand != null && spec.required.stream().allMatch(spec.shorthand::equals)) {
            forms.add(attributeValue(spec, spec.shorthand, false));
        }

        if (spec.listIsCommands) forms.add(map("$ref", "#/$defs/" + commands()));
        if (spec.members != null) forms.add(members(name + "Members", spec.members));

        if (spec.members == null) forms.add(object(spec, name));

        Map<String, Object> result = new LinkedHashMap<>();
        String text = DESCRIPTIONS.get(spec.script ? "script" : YamlSpec.yamlKey(spec.name));
        if (text != null) result.put("description", text);
        if (forms.size() == 1) {
            result.putAll(asMap(forms.get(0)));
        } else {
            result.put("anyOf", forms);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return (Map<String, Object>) value;
    }

    private Map<String, Object> object(YamlSpec.Element spec, String name) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (String attribute : spec.attributes) properties.put(YamlSpec.yamlKey(attribute), attributeValue(spec, attribute, true));
        spec.children.values().forEach(child -> {
            Map<String, Object> one = ref(child.spec(), name);
            properties.put(child.yamlKey(), child.many()
                    ? map("anyOf", List.of(spec.requiredChildren.contains(child.spec().name)
                            ? map("type", "array", "items", one, "minItems", 1) : map("type", "array", "items", one), one))
                    : one);
        });
        if (spec.commands) properties.put(YamlSpec.COMMANDS_KEY, map("$ref", "#/$defs/" + commands()));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "object");
        if (properties.isEmpty()) {
            result.put("maxProperties", 0);
            return result;
        }
        result.put("properties", properties);
        List<String> required = new ArrayList<>();
        spec.required.forEach(attribute -> required.add(YamlSpec.yamlKey(attribute)));
        if (spec.script && !spec.emptyAllowed) required.add("expr");
        spec.requiredChildren.forEach(child -> required.add(spec.children.get(child).yamlKey()));
        PARSER_NEEDS.getOrDefault(spec.name, List.of()).forEach(need -> required.add(YamlSpec.yamlKey(need)));
        if (!required.isEmpty()) result.put("required", required);
        if (spec.name.equals("init")) result.put("oneOf", List.of(map("required", List.of("expr")), map("required", List.of("file"))));
        result.put("additionalProperties", false);
        return result;
    }

    /** The definition of the flow commands list, written on first use. */
    private String commands() {
        if (!defs.containsKey("commands")) {
            defs.put("commands", null);
            Map<String, Object> item = members("command", YamlSpec.COMMANDS);
            defs.put("commands", map("description", DESCRIPTIONS.get("commands"), "type", "array", "items", item));
        }
        return "commands";
    }

    /**
     * The definition of one item of a list of one-key maps: the map naming its member, or the bare name
     * of a member that may be written with no content ({@code - exit}).
     */
    private Map<String, Object> members(String name, Map<String, YamlSpec.Element> specs) {
        String defName = name.endsWith("Members") ? name : name + "Item";
        if (!defs.containsKey(defName)) {
            defs.put(defName, null);
            Map<String, Object> properties = new LinkedHashMap<>();
            List<String> bare = new ArrayList<>();
            specs.values().forEach(spec -> {
                String key = YamlSpec.yamlKey(spec.name);
                properties.put(key, ref(spec, null));
                if (mayBeEmpty(spec)) bare.add(key);
            });
            Map<String, Object> object = map("type", "object", "properties", properties,
                    "minProperties", 1, "maxProperties", 1, "additionalProperties", false);
            Map<String, Object> item = bare.isEmpty() ? object : map("anyOf", List.of(map("enum", bare), object));
            defs.put(defName, name.endsWith("Members") ? map("type", "array", "items", item) : item);
        }
        return map("$ref", "#/$defs/" + defName);
    }

    /**
     * The value of one attribute: its XSD type, the reader's allowed values and the XSD default.
     *
     * @param inObject true for a key of the element's map, false for the element's shorthand value.
     */
    private Map<String, Object> attributeValue(YamlSpec.Element spec, String attribute, boolean inObject) {
        XsdModel.XsdElement element = pairs.get(spec);
        XsdModel.Attr attr = element != null ? element.attributes.get(attribute) : null;
        XsdModel.ValueType type = attr != null ? attr.type() : new XsdModel.ValueType("string", List.of(), null, false);

        Map<String, Object> value = switch (type.kind()) {
            case "boolean" -> map("$ref", "#/$defs/boolean");
            case "integer" -> map("$ref", "#/$defs/integer");
            case "enum" -> map("enum", type.values()); // the reader's allowed values: YamlSpecXsdDriftTest keeps them equal
            case "pattern" -> "1".matches(type.pattern())
                    ? map("anyOf", List.of(map("type", "integer", "minimum", 0), map("type", "string", "pattern", "^(?:" + type.pattern() + ")$")))
                    : map("type", "string", "pattern", "^(?:" + type.pattern() + ")$");
            case "char" -> map("anyOf", List.of(map("type", "string", "minLength", 1, "maxLength", 1),
                    map("type", "integer", "minimum", 0, "maximum", 9)));
            // the reader refuses a blank script, required key or shorthand
            default -> map("$ref", !inObject || "expr".equals(attribute) || spec.required.contains(attribute)
                    || PARSER_NEEDS.getOrDefault(spec.name, List.of()).contains(attribute)
                    || spec.name.equals("init") && attribute.equals("file")
                    ? "#/$defs/nonBlank" : "#/$defs/scalar");
        };
        if (type.placeholder()) value = map("anyOf", List.of(value, map("$ref", "#/$defs/placeholder")));
        // in a map a list attribute may be a YAML list; as a shorthand (- awaitAll: a, b) it is a plain value
        if (inObject && spec.listAttributes.contains(attribute)) {
            value = map("anyOf", List.of(value, map("type", "array", "items", map("$ref", "#/$defs/scalar"))));
        }

        String defaultValue = spec.defaults.get(attribute);
        if (inObject && defaultValue != null) {
            Map<String, Object> result = new LinkedHashMap<>(value);
            result.put("default", "boolean".equals(type.kind()) ? (Object) Boolean.valueOf(defaultValue) : defaultValue);
            return result;
        }
        return value;
    }

    private static Map<String, Object> map(Object... keysAndValues) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) result.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return result;
    }

    // ---- JSON writer: two-space indent, lists of plain values on one line ----

    private static void json(Object value, int indent, StringBuilder out) {
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                out.append("{}");
                return;
            }
            out.append("{\n");
            int i = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                pad(indent + 1, out);
                string(entry.getKey().toString(), out);
                out.append(": ");
                json(entry.getValue(), indent + 1, out);
                out.append(++i < map.size() ? ",\n" : "\n");
            }
            pad(indent, out);
            out.append('}');
        } else if (value instanceof List<?> list) {
            boolean plain = list.stream().noneMatch(item -> item instanceof Map || item instanceof List);
            if (plain) {
                out.append('[');
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) out.append(", ");
                    json(list.get(i), indent, out);
                }
                out.append(']');
                return;
            }
            out.append("[\n");
            for (int i = 0; i < list.size(); i++) {
                pad(indent + 1, out);
                json(list.get(i), indent + 1, out);
                out.append(i + 1 < list.size() ? ",\n" : "\n");
            }
            pad(indent, out);
            out.append(']');
        } else if (value instanceof String text) {
            string(text, out);
        } else {
            out.append(value);
        }
    }

    private static void pad(int indent, StringBuilder out) {
        out.append("  ".repeat(indent));
    }

    private static void string(String text, StringBuilder out) {
        out.append('"');
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        out.append('"');
    }
}
