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

import org.springframework.beans.factory.parsing.BeanDefinitionParsingException;
import org.springframework.beans.factory.parsing.Location;
import org.springframework.beans.factory.parsing.Problem;
import org.springframework.core.io.Resource;
import org.springframework.util.StringUtils;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Turns the node tree SnakeYAML composes from a rule file into {@link YamlNode}s, checked against
 * {@link YamlSpec}: unknown and repeated keys, missing required attributes, restricted values and empty
 * scripts are reported here with the file and line. The tree is only ever read as data: no Java object
 * is built from it, and a YAML type tag is refused.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class YamlTranslator {

    private static final Set<Tag> SCALAR_TAGS = Set.of(Tag.STR, Tag.INT, Tag.FLOAT, Tag.BOOL, Tag.NULL, Tag.TIMESTAMP);
    private static final Set<String> TRUE = Set.of("true", "yes", "on");
    private static final Set<String> FALSE = Set.of("false", "no", "off");
    /** What a boolean attribute holds once read: the XML schema's boolean values. */
    private static final Set<String> BOOLEAN_VALUES = Set.of("true", "false", "1", "0");
    /** A whole number or a comma list of them, as the XML schema's int, long and int list types. */
    private static final Pattern INTEGERS = Pattern.compile("\\s*-?\\d+(\\s*,\\s*-?\\d+)*\\s*");

    /**
     * An {@code imports} entry.
     *
     * @param location the location as written.
     * @param line     the line it is on.
     */
    record Import(String location, int line) { }

    /**
     * A translated file.
     *
     * @param root    the root node: {@code scripting} and {@code defaults}, then the definitions in file order.
     * @param imports the files it imports, in order.
     */
    record Result(YamlNode root, List<Import> imports) { }

    private final Resource resource;
    private final String location;
    /** The nodes being translated, one inside the other: one met again is an alias inside the part it names. */
    private final Set<Node> open = new HashSet<>();

    /**
     * @param resource the file, for errors.
     * @param location the label the file is known by, for errors.
     */
    YamlTranslator(Resource resource, String location) {
        super();
        this.resource = resource;
        this.location = location;
    }

    /**
     * @param document the composed document; null for an empty file.
     * @return the translated file.
     */
    Result translate(Node document) {
        YamlNode root = new YamlNode("rulii", "rulii", 1, null);
        List<Import> imports = new ArrayList<>();
        if (document == null || isNull(document)) return new Result(root, imports);

        if (!(document instanceof MappingNode mapping)) {
            throw fail("A rule file is a map with the keys " + rootKeys() + ".", document);
        }

        Set<String> seen = new HashSet<>();
        for (NodeTuple tuple : mapping.getValue()) {
            String key = key(tuple, seen);
            Node value = tuple.getValueNode();
            switch (key) {
                case YamlSpec.SCHEMA -> scalar(value, key); // for editors: read as a plain value, then ignored
                case YamlSpec.SCRIPTING -> root.addChild(element(YamlSpec.SCRIPTING_SPEC, key, value, root));
                case YamlSpec.DEFAULTS -> root.addChild(element(YamlSpec.DEFAULTS_SPEC, key, value, root));
                case YamlSpec.IMPORTS -> {
                    for (Node item : items(value, key)) imports.add(new Import(scalar(item, key), line(item)));
                }
                case YamlSpec.RULES -> definitions(root, YamlSpec.RULE, value, key);
                case YamlSpec.VALIDATION_RULES -> definitions(root, YamlSpec.VALIDATION_RULE, value, key);
                case YamlSpec.RULESETS -> definitions(root, YamlSpec.RULESET, value, key);
                case YamlSpec.RULEFLOWS -> definitions(root, YamlSpec.RULEFLOW, value, key);
                case YamlSpec.DECISION_TABLES -> definitions(root, YamlSpec.DECISION_TABLE, value, key);
                case YamlSpec.VALIDATORS -> {
                    for (Node item : items(value, key)) root.addChild(member(YamlSpec.PREDEFINED, item, root, key));
                }
                default -> throw fail("Unknown key [" + key + "]; a rule file has the keys " + rootKeys() + ".", tuple.getKeyNode());
            }
        }

        return new Result(root, imports);
    }

    private void definitions(YamlNode root, YamlSpec.Element spec, Node value, String key) {
        for (Node item : items(value, key)) root.addChild(element(spec, YamlSpec.yamlKey(spec.name), item, root));
    }

    private YamlNode element(YamlSpec.Element spec, String key, Node value, YamlNode root) {
        if (value == null) return content(spec, key, null, root);
        if (!open.add(value)) {
            throw fail("[" + key + "] contains itself: a YAML alias (*name) cannot stand inside the part it names.", value);
        }
        try {
            return content(spec, key, value, root);
        } finally {
            open.remove(value);
        }
    }

    private YamlNode content(YamlSpec.Element spec, String key, Node value, YamlNode root) {
        YamlNode node = new YamlNode(spec.name, key, line(value), root);

        if (value == null || isNull(value)) {
            // A script left empty is an error even where an empty element means something (returning: {} returns the
            // flow's context): a null here is most often a script that started with an unquoted #.
            if (spec.script) throw emptyScript(key, value);
        } else if (value instanceof ScalarNode) {
            String text = scalar(value, key);
            if (spec.text) {
                if (spec.script && !StringUtils.hasText(text)) throw emptyScript(key, value);
                node.setText(text);
                node.setTextLine(textLine((ScalarNode) value));
            } else if (spec.shorthand != null) {
                node.setAttribute(spec.shorthand, text);
            } else {
                throw fail("[" + key + "] is written as a map, with the keys " + allowedKeys(spec) + ".", value);
            }
        } else if (value instanceof SequenceNode) {
            if (spec.listIsCommands) {
                commands(node, value, root, key);
            } else if (spec.members != null) {
                for (Node item : items(value, key)) node.addChild(member(spec.members, item, root, key));
            } else {
                throw fail("[" + key + "] is written as a map, not a list.", value);
            }
        } else if (value instanceof MappingNode mapping) {
            if (spec.members != null) throw fail("[" + key + "] is a list of one-key maps, such as - " + example(spec.members) + ".", value);
            checkTag(mapping, Tag.MAP);
            Set<String> seen = new HashSet<>();
            for (NodeTuple tuple : mapping.getValue()) {
                String childKey = key(tuple, seen);
                Node childValue = tuple.getValueNode();
                if (spec.commands && YamlSpec.COMMANDS_KEY.equals(childKey)) {
                    commands(node, childValue, root, childKey);
                    continue;
                }
                String attribute = attributeFor(spec, childKey);
                if (attribute != null) {
                    attribute(node, spec, attribute, childKey, childValue);
                    continue;
                }
                YamlSpec.Child child = childFor(spec, childKey);
                if (child == null) {
                    throw fail("Unknown key [" + childKey + "] in " + key + "; allowed: " + allowedKeys(spec) + ".", tuple.getKeyNode());
                }
                if (child.many() && childValue instanceof SequenceNode) {
                    String itemKey = YamlSpec.yamlKey(child.spec().name);
                    for (Node item : items(childValue, childKey)) node.addChild(element(child.spec(), itemKey, item, root));
                } else {
                    node.addChild(element(child.spec(), childKey, childValue, root));
                }
            }
        }

        finish(node, spec, value);
        return node;
    }

    private void finish(YamlNode node, YamlSpec.Element spec, Node at) {
        // the XML schema's attribute defaults, which an XML file gets from validation
        spec.defaults.forEach((attribute, value) -> {
            if (!node.hasAttribute(attribute)) node.setAttribute(attribute, value);
        });

        for (String attribute : spec.required) {
            if (!StringUtils.hasText(node.attribute(attribute))) {
                throw fail(node.key() + " requires [" + YamlSpec.yamlKey(attribute) + "].", at);
            }
        }

        for (String child : spec.requiredChildren) {
            if (node.child(child) == null) {
                throw fail(node.key() + " requires [" + spec.children.get(child).yamlKey() + "].", node.line());
            }
        }

        // The XML schema's types, which an XML file gets from validation.
        for (String attribute : spec.booleans) {
            String value = node.attribute(attribute);
            if (StringUtils.hasText(value) && !BOOLEAN_VALUES.contains(value)) {
                throw fail("[" + YamlSpec.yamlKey(attribute) + "] in " + node.key() + " is true or false (yes/no, on/off, 1/0), not ["
                        + value + "].", at);
            }
        }
        for (String attribute : spec.integers) {
            String value = node.attribute(attribute);
            boolean placeholder = value.contains("${") && !spec.literals.contains(attribute);
            if (StringUtils.hasText(value) && !placeholder && !INTEGERS.matcher(value).matches()) {
                throw fail("[" + YamlSpec.yamlKey(attribute) + "] in " + node.key() + " is a whole number"
                        + (attribute.equals("versions") || attribute.equals("variants") ? " or a comma list of them" : "")
                        + ", not [" + value + "].", at);
            }
        }

        // No enumerated type of the XML schema takes a placeholder.
        spec.allowedValues.forEach((attribute, values) -> {
            String value = node.attribute(attribute);
            if (StringUtils.hasText(value) && !values.contains(value)) {
                throw fail("[" + YamlSpec.yamlKey(attribute) + "] in " + node.key() + " must be one of "
                        + String.join(", ", values) + ", not [" + value + "].", at);
            }
        });
    }

    private void attribute(YamlNode node, YamlSpec.Element spec, String attribute, String key, Node value) {
        if (value == null || isNull(value)) {
            if ("expr".equals(attribute)) throw emptyScript(key, value);
            return;
        }
        if (value instanceof ScalarNode) {
            String text = attributeText(spec, attribute, value, key);
            if ("expr".equals(attribute) && !StringUtils.hasText(text)) throw emptyScript(key, value);
            node.setAttribute(attribute, text);
        } else if (value instanceof SequenceNode sequence && spec.listAttributes.contains(attribute)) {
            checkTag(sequence, Tag.SEQ);
            List<String> parts = new ArrayList<>();
            for (Node item : sequence.getValue()) parts.add(scalar(item, key));
            node.setAttribute(attribute, String.join(",", parts));
        } else {
            throw fail("[" + key + "] takes a single value.", value);
        }
    }

    private void commands(YamlNode node, Node value, YamlNode root, String key) {
        for (Node item : items(value, key)) node.addChild(member(YamlSpec.COMMANDS, item, root, key));
    }

    /** One item of a list of one-key maps (commands, a rule set's rules, validators); a bare name has no content. */
    private YamlNode member(Map<String, YamlSpec.Element> specs, Node item, YamlNode root, String listKey) {
        if (item instanceof ScalarNode && !isNull(item)) {
            String name = scalar(item, listKey);
            return element(memberSpec(specs, name, item, listKey), name, null, root, line(item));
        }
        if (item instanceof MappingNode mapping && mapping.getValue().size() == 1) {
            checkTag(mapping, Tag.MAP);
            NodeTuple tuple = mapping.getValue().get(0);
            String name = key(tuple, new HashSet<>());
            return element(memberSpec(specs, name, tuple.getKeyNode(), listKey), name, tuple.getValueNode(), root);
        }
        throw fail("Each item of [" + listKey + "] is a one-key map naming what it is, such as - " + example(specs) + ".", item);
    }

    private YamlNode element(YamlSpec.Element spec, String key, Node value, YamlNode root, int line) {
        if (value != null) return element(spec, key, value, root);
        if (!spec.emptyAllowed && spec.script) {
            throw fail("[" + key + "] is empty. Quote a script that starts with #: an unquoted # starts a YAML comment.", line);
        }
        YamlNode node = new YamlNode(spec.name, key, line, root);
        if (!spec.emptyAllowed && !spec.required.isEmpty()) {
            throw fail(key + " requires [" + YamlSpec.yamlKey(spec.required.iterator().next()) + "].", line);
        }
        finish(node, spec, null);
        return node;
    }

    private YamlSpec.Element memberSpec(Map<String, YamlSpec.Element> specs, String name, Node at, String listKey) {
        for (YamlSpec.Element spec : specs.values()) {
            if (YamlSpec.yamlKey(spec.name).equals(name)) return spec;
        }
        throw fail("Unknown item [" + name + "] in [" + listKey + "]; allowed: "
                + specs.values().stream().map(spec -> YamlSpec.yamlKey(spec.name)).collect(Collectors.joining(", ")) + ".", at);
    }

    private static String attributeFor(YamlSpec.Element spec, String key) {
        for (String attribute : spec.attributes) {
            if (YamlSpec.yamlKey(attribute).equals(key)) return attribute;
        }
        return null;
    }

    private static YamlSpec.Child childFor(YamlSpec.Element spec, String key) {
        for (YamlSpec.Child child : spec.children.values()) {
            if (child.yamlKey().equals(key)) return child;
        }
        return null;
    }

    private static String allowedKeys(YamlSpec.Element spec) {
        Map<String, Boolean> keys = new LinkedHashMap<>();
        spec.attributes.forEach(attribute -> keys.put(YamlSpec.yamlKey(attribute), true));
        spec.children.values().forEach(child -> keys.put(child.yamlKey(), true));
        if (spec.commands) keys.put(YamlSpec.COMMANDS_KEY, true);
        return String.join(", ", keys.keySet());
    }

    private static String example(Map<String, YamlSpec.Element> specs) {
        return YamlSpec.yamlKey(specs.keySet().iterator().next()) + ": { ... }";
    }

    private static String rootKeys() {
        return String.join(", ", YamlSpec.SCRIPTING, YamlSpec.DEFAULTS, YamlSpec.IMPORTS, YamlSpec.RULES,
                YamlSpec.VALIDATION_RULES, YamlSpec.VALIDATORS, YamlSpec.RULESETS, YamlSpec.RULEFLOWS, YamlSpec.DECISION_TABLES);
    }

    /** A list, or a single item standing for a list of one. */
    private List<Node> items(Node value, String key) {
        if (value == null || isNull(value)) return List.of();
        if (value instanceof SequenceNode sequence) {
            checkTag(sequence, Tag.SEQ);
            return sequence.getValue();
        }
        if (value instanceof MappingNode) throw fail("[" + key + "] is a list.", value);
        return List.of(value);
    }

    private String key(NodeTuple tuple, Set<String> seen) {
        Node keyNode = tuple.getKeyNode();
        if (!(keyNode instanceof ScalarNode) || isNull(keyNode)) throw fail("A key must be a plain name.", keyNode);
        String key = scalar(keyNode, "key");
        if (!seen.add(key)) throw fail("The key [" + key + "] is repeated.", keyNode);
        return key;
    }

    /**
     * A scalar as written (YAML 1.1 reads an unquoted yes/no/on/off as a boolean: its text is kept, so {@code NO}
     * stays {@code NO}); null as empty. Only a boolean attribute reads the boolean forms: see {@link #attributeText}.
     */
    private String scalar(Node node, String key) {
        if (!(node instanceof ScalarNode scalar)) throw fail("[" + key + "] takes a single value.", node);
        if (!SCALAR_TAGS.contains(scalar.getTag())) throw unsupportedTag(scalar);
        if (scalar.getTag().equals(Tag.NULL)) return "";
        return scalar.getValue();
    }

    /**
     * An attribute's scalar: where the attribute is boolean, YAML's boolean forms (true/yes/on, false/no/off, any
     * case, quoted or not: JSON has no yes) as true and false; anything else as written, checked in {@link #finish}.
     */
    private String attributeText(YamlSpec.Element spec, String attribute, Node node, String key) {
        String text = scalar(node, key);
        if (!spec.booleans.contains(attribute)) return text;
        String form = text.strip().toLowerCase(Locale.ROOT);
        return TRUE.contains(form) ? "true" : FALSE.contains(form) ? "false" : text;
    }

    private void checkTag(Node node, Tag expected) {
        if (!node.getTag().equals(expected)) throw unsupportedTag(node);
    }

    private static boolean isNull(Node node) {
        return node instanceof ScalarNode scalar && scalar.getTag().equals(Tag.NULL);
    }

    private BeanDefinitionParsingException unsupportedTag(Node node) {
        return fail("YAML tags such as [" + node.getTag().getValue() + "] are not supported: a rule file is read as data only.", node);
    }

    private BeanDefinitionParsingException emptyScript(String key, Node at) {
        return fail("[" + key + "] is empty. Quote a script that starts with #: an unquoted # starts a YAML comment."
                + ("returning".equals(key) ? " To return the flow's context, write returning: {}." : ""), at);
    }

    /** The line a scalar's text starts on: a block scalar ({@code |}, {@code >}) starts on the line after its indicator. */
    private static int textLine(ScalarNode scalar) {
        DumperOptions.ScalarStyle style = scalar.getScalarStyle();
        boolean block = style == DumperOptions.ScalarStyle.LITERAL || style == DumperOptions.ScalarStyle.FOLDED;
        return line(scalar) + (block ? 1 : 0);
    }

    private static int line(Node node) {
        return node != null && node.getStartMark() != null ? node.getStartMark().getLine() + 1 : 0;
    }

    private BeanDefinitionParsingException fail(String message, Node at) {
        return fail(message, line(at));
    }

    private BeanDefinitionParsingException fail(String message, int line) {
        return failure(resource, location, line, message);
    }

    /**
     * The exception a YAML rule file is rejected with: Spring's, as for an XML file, the message ending
     * with the file and line.
     */
    static BeanDefinitionParsingException failure(Resource resource, String location, int line, String message) {
        String where = line > 0 ? location + ":" + line : location;
        return new BeanDefinitionParsingException(new Problem(message + " [" + where + "]", new Location(resource)));
    }
}
