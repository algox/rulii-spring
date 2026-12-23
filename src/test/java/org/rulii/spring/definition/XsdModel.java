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

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The rulii XML schema read into a model of its elements: for each, the attributes (with use, default
 * and value type), the child elements (and whether they repeat), the command group it holds, and
 * whether it has a text body. Test support for {@link YamlSpecXsdDriftTest} and
 * {@link YamlSchemaGenerator}; {@link #pair()} lines each {@link YamlSpec} element up with its XSD
 * element.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class XsdModel {

    static final String XSD_RESOURCE = "/org/rulii/spring/xml/rulii-spring.xsd";
    private static final String XS = "http://www.w3.org/2001/XMLSchema";
    private static final String PLACEHOLDER = "\\$\\{[^}]+\\}";
    private static final Set<String> SCRIPT_TYPES = Set.of("conditionType", "actionType", "functionType", "resultFunctionType");

    /**
     * What an attribute's value may be.
     *
     * @param kind        string, boolean, integer, enum, pattern or char.
     * @param values      the allowed values of an enum.
     * @param pattern     the XSD pattern of a pattern kind.
     * @param placeholder whether a {@code ${...}} placeholder is allowed too.
     */
    record ValueType(String kind, List<String> values, String pattern, boolean placeholder) {

        ValueType withPlaceholder() {
            return new ValueType(kind, values, pattern, true);
        }
    }

    record Attr(String name, boolean required, String defaultValue, ValueType type) { }

    /** A child element; required when the element cannot be valid without one (not one of a choice). */
    record ChildRef(XsdElement element, boolean many, boolean required) { }

    /** One element declaration, its type resolved. */
    static final class XsdElement {
        final String name;
        final String typeName;
        final Map<String, Attr> attributes = new LinkedHashMap<>();
        final Map<String, ChildRef> children = new LinkedHashMap<>();
        /** Command groups it holds (ruleFlowCommands). */
        final Set<String> groups = new LinkedHashSet<>();
        boolean text;

        XsdElement(String name, String typeName) {
            this.name = name;
            this.typeName = typeName;
        }

        boolean script() {
            return typeName != null && SCRIPT_TYPES.contains(typeName);
        }

        @Override
        public String toString() {
            return "<" + name + ">";
        }
    }

    final Map<String, XsdElement> globals = new LinkedHashMap<>();
    final Map<String, Map<String, ChildRef>> groupMembers = new LinkedHashMap<>();

    private final Map<String, Element> complexTypes = new HashMap<>();
    private final Map<String, Element> simpleTypes = new HashMap<>();
    private final Map<String, Element> groupDecls = new HashMap<>();
    private final Map<String, Element> globalDecls = new LinkedHashMap<>();
    private final Map<Element, XsdElement> built = new IdentityHashMap<>();

    private XsdModel(Element schema) {
        for (Element e : kids(schema)) {
            switch (e.getLocalName()) {
                case "complexType" -> complexTypes.put(e.getAttribute("name"), e);
                case "simpleType" -> simpleTypes.put(e.getAttribute("name"), e);
                case "group" -> groupDecls.put(e.getAttribute("name"), e);
                case "element" -> globalDecls.put(e.getAttribute("name"), e);
                default -> { }
            }
        }
        globalDecls.forEach((name, decl) -> globals.put(name, element(decl)));
    }

    static XsdModel load() {
        try (InputStream in = XsdModel.class.getResourceAsStream(XSD_RESOURCE)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document document = factory.newDocumentBuilder().parse(in);
            return new XsdModel(document.getDocumentElement());
        } catch (Exception e) {
            throw new IllegalStateException("Cannot read " + XSD_RESOURCE, e);
        }
    }

    private XsdElement element(Element decl) {
        if (decl.hasAttribute("ref")) return element(globalDecls.get(local(decl.getAttribute("ref"))));
        XsdElement existing = built.get(decl);
        if (existing != null) return existing;

        String typeName = decl.hasAttribute("type") ? local(decl.getAttribute("type")) : null;
        XsdElement result = new XsdElement(decl.getAttribute("name"), typeName);
        built.put(decl, result);

        Element complex = typeName != null ? complexTypes.get(typeName) : child(decl, "complexType");
        if (complex == null) {
            result.text = true; // a simple type: the element is its text
        } else {
            walkType(complex, result);
        }
        return result;
    }

    private void walkType(Element complex, XsdElement into) {
        if ("true".equals(complex.getAttribute("mixed"))) into.text = true;
        walk(complex, into, false, false);
    }

    private void walk(Element node, XsdElement into, boolean many, boolean optional) {
        for (Element k : kids(node)) {
            switch (k.getLocalName()) {
                case "attribute" -> into.attributes.put(k.getAttribute("name"), new Attr(k.getAttribute("name"),
                        "required".equals(k.getAttribute("use")), k.hasAttribute("default") ? k.getAttribute("default") : null,
                        attributeType(k)));
                case "element" -> {
                    XsdElement child = element(k);
                    into.children.put(child.name, new ChildRef(child, many || repeats(k), !optional && !mayBeAbsent(k)));
                }
                case "extension" -> {
                    Element base = complexTypes.get(local(k.getAttribute("base")));
                    if (base != null) walkType(base, into);
                    walk(k, into, many, optional);
                }
                case "group" -> {
                    String name = local(k.getAttribute("ref"));
                    into.groups.add(name);
                    if (!groupMembers.containsKey(name)) {
                        // registered before the walk: the group's commands hold the group again
                        XsdElement holder = new XsdElement(name, null);
                        groupMembers.put(name, holder.children);
                        walk(groupDecls.get(name), holder, true, true);
                    }
                }
                case "complexContent" -> {
                    if ("true".equals(k.getAttribute("mixed"))) into.text = true;
                    walk(k, into, many, optional);
                }
                case "choice" -> walk(k, into, many || repeats(k), true);
                case "sequence", "all" -> walk(k, into, many || repeats(k), optional || mayBeAbsent(k));
                case "simpleContent" -> {
                    into.text = true;
                    walk(k, into, many, optional);
                }
                default -> { }
            }
        }
    }

    private ValueType attributeType(Element attribute) {
        if (attribute.hasAttribute("type")) return namedType(attribute.getAttribute("type"));
        Element inline = child(attribute, "simpleType");
        return inline != null ? simpleType(inline) : new ValueType("string", List.of(), null, false);
    }

    private ValueType namedType(String qualified) {
        String name = local(qualified);
        Element declared = qualified.contains(":") ? simpleTypes.get(name) : null;
        if (declared != null) return simpleType(declared);
        return switch (name) {
            case "boolean" -> new ValueType("boolean", List.of(), null, false);
            case "int", "long", "integer" -> new ValueType("integer", List.of(), null, false);
            default -> new ValueType("string", List.of(), null, false);
        };
    }

    private ValueType simpleType(Element simple) {
        Element union = child(simple, "union");
        if (union != null) {
            List<ValueType> members = new ArrayList<>();
            for (Element member : kids(union)) members.add(simpleType(member));
            if (union.hasAttribute("memberTypes")) {
                for (String type : union.getAttribute("memberTypes").trim().split("\\s+")) members.add(namedType(type));
            }
            boolean placeholder = members.removeIf(type -> "pattern".equals(type.kind()) && PLACEHOLDER.equals(type.pattern()));
            if (members.size() != 1) throw new IllegalStateException("Unexpected union in the XSD: " + members);
            return placeholder ? members.get(0).withPlaceholder() : members.get(0);
        }

        Element restriction = child(simple, "restriction");
        List<String> values = new ArrayList<>();
        String pattern = null;
        boolean singleChar = false;
        for (Element facet : kids(restriction)) {
            switch (facet.getLocalName()) {
                case "enumeration" -> values.add(facet.getAttribute("value"));
                case "pattern" -> pattern = facet.getAttribute("value");
                case "length" -> singleChar = "1".equals(facet.getAttribute("value"));
                default -> { }
            }
        }
        if (!values.isEmpty()) return new ValueType("enum", List.copyOf(values), null, false);
        if (pattern != null) return new ValueType("pattern", List.of(), pattern, false);
        if (singleChar) return new ValueType("char", List.of(), null, false);
        return namedType(restriction.getAttribute("base"));
    }

    /**
     * Each YamlSpec element paired with the XSD element it stands for, by walking both from the
     * top-level keys of a file.
     *
     * @return the pairs, by YamlSpec element identity; every pair is reachable from a file.
     */
    Map<YamlSpec.Element, XsdElement> pair() {
        Map<YamlSpec.Element, XsdElement> pairs = new IdentityHashMap<>();
        pair(YamlSpec.SCRIPTING_SPEC, globals.get("scripting"), pairs);
        pair(YamlSpec.DEFAULTS_SPEC, globals.get("defaults"), pairs);
        pair(YamlSpec.RULE, globals.get("rule"), pairs);
        pair(YamlSpec.VALIDATION_RULE, globals.get("validationRule"), pairs);
        YamlSpec.PREDEFINED.forEach((name, spec) -> pair(spec, globals.get(name), pairs));
        pair(YamlSpec.RULESET, globals.get("ruleset"), pairs);
        pair(YamlSpec.RULEFLOW, globals.get("ruleflow"), pairs);
        pair(YamlSpec.DECISION_TABLE, globals.get("decisionTable"), pairs);
        return pairs;
    }

    private void pair(YamlSpec.Element spec, XsdElement xsd, Map<YamlSpec.Element, XsdElement> pairs) {
        if (xsd == null || pairs.containsKey(spec)) return;
        pairs.put(spec, xsd);
        spec.children.forEach((name, child) -> {
            ChildRef ref = xsd.children.get(name);
            if (ref != null) pair(child.spec(), ref.element(), pairs);
        });
        if (spec.members != null) {
            spec.members.forEach((name, member) -> {
                ChildRef ref = xsd.children.get(name);
                if (ref != null) pair(member, ref.element(), pairs);
            });
        }
        if (spec.commands || spec.listIsCommands) {
            for (String group : xsd.groups) {
                Map<String, ChildRef> members = groupMembers.get(group);
                YamlSpec.COMMANDS.forEach((name, command) -> {
                    ChildRef ref = members.get(name);
                    if (ref != null) pair(command, ref.element(), pairs);
                });
            }
        }
    }

    private static boolean repeats(Element particle) {
        String max = particle.getAttribute("maxOccurs");
        return "unbounded".equals(max) || (!max.isEmpty() && Integer.parseInt(max) > 1);
    }

    private static boolean mayBeAbsent(Element particle) {
        return "0".equals(particle.getAttribute("minOccurs"));
    }

    private static String local(String qualified) {
        int i = qualified.indexOf(':');
        return i < 0 ? qualified : qualified.substring(i + 1);
    }

    private static Element child(Element element, String localName) {
        for (Element k : kids(element)) if (k.getLocalName().equals(localName)) return k;
        return null;
    }

    private static List<Element> kids(Node node) {
        List<Element> result = new ArrayList<>();
        if (node == null) return result;
        for (Node c = node.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element e && XS.equals(e.getNamespaceURI())) result.add(e);
        }
        return result;
    }
}
