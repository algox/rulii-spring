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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An element of a YAML (or JSON) rule file as a {@link RuliiNode}, built by {@link YamlTranslator}
 * from the YAML tree: parser names, attributes as strings, children in file order, and the line the
 * element starts on. Errors name it by its YAML key.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class YamlNode implements RuliiNode {

    private final String name;
    private final String key;
    private final int line;
    private final YamlNode root;
    private final Map<String, String> attributes = new LinkedHashMap<>();
    private final List<RuliiNode> children = new ArrayList<>();
    private String text = "";
    private int textLine;

    /**
     * @param name the parser name, e.g. {@code pre-condition}.
     * @param key  the YAML key it was written under, e.g. {@code preCondition}.
     * @param line the 1-based line it starts on.
     * @param root the file's root node; null for the root itself.
     */
    YamlNode(String name, String key, int line, YamlNode root) {
        super();
        this.name = name;
        this.key = key;
        this.line = line;
        this.root = root;
    }

    int line() {
        return line;
    }

    String key() {
        return key;
    }

    void setAttribute(String attribute, String value) {
        attributes.put(attribute, value);
    }

    void addChild(YamlNode child) {
        children.add(child);
    }

    void setText(String text) {
        this.text = text;
    }

    void setTextLine(int textLine) {
        this.textLine = textLine;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String display() {
        return key;
    }

    @Override
    public String key(String attribute) {
        return YamlSpec.yamlKey(attribute);
    }

    @Override
    public String scriptForms() {
        return "a string, or expr in a map";
    }

    @Override
    public String valueSourceForms() {
        return "binding or expr";
    }

    @Override
    public String beanRefExample(String beanName) {
        return "- beanRef: " + beanName;
    }

    @Override
    public String attribute(String attribute) {
        String value = attributes.get(attribute);
        return value != null ? value : "";
    }

    @Override
    public boolean hasAttribute(String attribute) {
        return attributes.containsKey(attribute);
    }

    @Override
    public List<RuliiNode> children() {
        return Collections.unmodifiableList(children);
    }

    @Override
    public List<RuliiNode> children(String childName) {
        return children.stream().filter(child -> child.name().equals(childName)).toList();
    }

    @Override
    public RuliiNode child(String childName) {
        return children.stream().filter(child -> child.name().equals(childName)).findFirst().orElse(null);
    }

    @Override
    public String text() {
        return text;
    }

    @Override
    public String textContent() {
        return text;
    }

    @Override
    public int textLine() {
        return textLine;
    }

    @Override
    public RuliiNode fileLevel(String childName) {
        return (root != null ? root : this).child(childName);
    }

    @Override
    public Object source() {
        return this;
    }

    @Override
    public String toString() {
        return "YamlNode{" + key + " at line " + line + "}";
    }
}
