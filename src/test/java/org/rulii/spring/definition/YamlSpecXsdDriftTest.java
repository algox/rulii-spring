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

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link YamlSpec} against the XML schema, element by element: what a YAML file may contain must be
 * what an XML file may contain. A change to one that is not made to the other fails here.
 *
 * <p>The intended differences are not compared: a YAML key is the camelCase of the XML name; a
 * script that XML takes as an attribute or as a child element is one key in YAML; a repeated child is
 * a list under a plural key; YAML's shorthands, {@code listAttribute}s and the {@code commands} key
 * have no XML counterpart.</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class YamlSpecXsdDriftTest {

    /** The XSD pattern of intListOrPlaceholder: a comma list of whole numbers. */
    private static final String INT_LIST = "\\s*\\d+(\\s*,\\s*\\d+)*\\s*";

    private static final Set<String> FILE_ELEMENTS = Set.of("scripting", "defaults", "rule", "validationRule", "ruleset", "ruleflow",
            "decisionTable");

    private final XsdModel xsd = XsdModel.load();

    YamlSpecXsdDriftTest() {
        super();
    }

    @Test
    void everyTopLevelXsdElementHasAYamlKey() {
        Set<String> expected = new TreeSet<>(xsd.globals.keySet());
        Set<String> yaml = new TreeSet<>(FILE_ELEMENTS);
        yaml.addAll(YamlSpec.PREDEFINED.keySet());
        assertEquals(expected, yaml, "top-level elements of the XSD against rules, rulesets, validators, ...");
    }

    @Test
    void everyYamlSpecElementHasAnXsdElement() {
        Map<YamlSpec.Element, XsdModel.XsdElement> pairs = xsd.pair();
        List<String> unpaired = new ArrayList<>();
        for (YamlSpec.Element spec : reachable()) {
            if (!pairs.containsKey(spec)) unpaired.add(spec.name);
        }
        assertTrue(unpaired.isEmpty(), "YamlSpec elements with no XSD element: " + unpaired);
    }

    @Test
    void yamlSpecMatchesTheXsd() {
        List<String> problems = new ArrayList<>();
        xsd.pair().forEach((spec, element) -> compare(spec, element, problems));
        assertTrue(problems.isEmpty(), "YamlSpec and rulii-spring.xsd differ:\n  " + String.join("\n  ", problems));
    }

    @Test
    void theCommandsAreTheXsdCommandGroup() {
        Map<String, XsdModel.ChildRef> group = xsd.groupMembers.get("ruleFlowCommands");
        assertEquals(group.keySet(), YamlSpec.COMMANDS.keySet());
    }

    private void compare(YamlSpec.Element spec, XsdModel.XsdElement element, List<String> problems) {
        String at = spec.name + ": ";

        if (spec.text != element.text) problems.add(at + "text body " + spec.text + " in YamlSpec, " + element.text + " in the XSD");
        if (spec.script != element.script()) problems.add(at + "script " + spec.script + " in YamlSpec, " + element.script() + " in the XSD");

        // an XSD attribute with the name of a child element is the terse form of that child: one key in YAML
        Map<String, XsdModel.Attr> attributes = new LinkedHashMap<>(element.attributes);
        attributes.keySet().removeAll(element.children.keySet());

        same(at + "attributes", attributes.keySet(), spec.attributes, problems);

        Set<String> required = new LinkedHashSet<>();
        Map<String, String> defaults = new LinkedHashMap<>();
        Map<String, Set<String>> allowed = new LinkedHashMap<>();
        Set<String> booleans = new LinkedHashSet<>();
        Set<String> integers = new LinkedHashSet<>();
        Set<String> literals = new LinkedHashSet<>();
        attributes.values().forEach(attr -> {
            if ("boolean".equals(attr.type().kind())) booleans.add(attr.name());
            if ("integer".equals(attr.type().kind()) || INT_LIST.equals(attr.type().pattern())) integers.add(attr.name());
            if ("integer".equals(attr.type().kind()) && !attr.type().placeholder()) literals.add(attr.name());
            if (attr.required()) required.add(attr.name());
            if (attr.defaultValue() != null) defaults.put(attr.name(), attr.defaultValue());
            if ("enum".equals(attr.type().kind())) allowed.put(attr.name(), new HashSet<>(attr.type().values()));
        });
        same(at + "required attributes", required, spec.required, problems);
        same(at + "boolean attributes", booleans, spec.booleans, problems);
        same(at + "integer attributes", integers, spec.integers, problems);
        same(at + "integer attributes without a placeholder", literals, spec.literals, problems);
        if (!defaults.equals(spec.defaults)) problems.add(at + "defaults " + spec.defaults + " in YamlSpec, " + defaults + " in the XSD");
        if (!allowed.equals(new LinkedHashMap<>(spec.allowedValues))) {
            problems.add(at + "allowed values " + spec.allowedValues + " in YamlSpec, " + allowed + " in the XSD");
        }

        Map<String, Boolean> children = new LinkedHashMap<>();
        spec.children.forEach((name, child) -> children.put(name, child.many()));
        if (spec.members != null) spec.members.keySet().forEach(name -> children.put(name, true));
        Map<String, Boolean> xsdChildren = new LinkedHashMap<>();
        element.children.forEach((name, ref) -> xsdChildren.put(name, ref.many()));
        if (!xsdChildren.equals(children)) {
            problems.add(at + "child elements (name=repeats) " + children + " in YamlSpec, " + xsdChildren + " in the XSD");
        }

        Set<String> requiredChildren = new LinkedHashSet<>();
        element.children.forEach((name, ref) -> {
            if (ref.required()) requiredChildren.add(name);
        });
        same(at + "required child elements", requiredChildren, spec.requiredChildren, problems);

        boolean commands = spec.commands || spec.listIsCommands;
        if (commands != !element.groups.isEmpty()) {
            problems.add(at + "holds commands " + commands + " in YamlSpec, " + !element.groups.isEmpty() + " in the XSD");
        }
    }

    private static void same(String what, Set<String> xsdNames, Set<String> specNames, List<String> problems) {
        if (new HashSet<>(xsdNames).equals(new HashSet<>(specNames))) return;
        Set<String> onlyXsd = new TreeSet<>(xsdNames);
        onlyXsd.removeAll(specNames);
        Set<String> onlySpec = new TreeSet<>(specNames);
        onlySpec.removeAll(xsdNames);
        problems.add(what + ": only in the XSD " + onlyXsd + ", only in YamlSpec " + onlySpec);
    }

    /** Every YamlSpec element a file can reach. */
    private static Set<YamlSpec.Element> reachable() {
        Set<YamlSpec.Element> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        List<YamlSpec.Element> roots = new ArrayList<>(List.of(YamlSpec.SCRIPTING_SPEC, YamlSpec.DEFAULTS_SPEC,
                YamlSpec.RULE, YamlSpec.VALIDATION_RULE, YamlSpec.RULESET, YamlSpec.RULEFLOW, YamlSpec.DECISION_TABLE));
        roots.addAll(YamlSpec.PREDEFINED.values());
        roots.addAll(YamlSpec.COMMANDS.values());
        for (YamlSpec.Element root : roots) visit(root, seen);
        return seen;
    }

    private static void visit(YamlSpec.Element spec, Set<YamlSpec.Element> seen) {
        if (!seen.add(spec)) return;
        spec.children.values().forEach(child -> visit(child.spec(), seen));
        if (spec.members != null) spec.members.values().forEach(member -> visit(member, seen));
    }
}
