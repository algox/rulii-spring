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

import org.springframework.util.Assert;
import org.springframework.util.xml.DomUtils;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.util.List;

/**
 * An element of an XML rule file as a {@link RuliiNode}. Each method does what the parsers did with
 * the DOM before they read {@link RuliiNode}, so XML parses exactly as it did.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class DomNode implements RuliiNode {

    private final Element element;

    DomNode(Element element) {
        super();
        Assert.notNull(element, "element cannot be null.");
        this.element = element;
    }

    /**
     * @param element the element; may be null.
     * @return the node, or null for a null element.
     */
    static DomNode of(Element element) {
        return element != null ? new DomNode(element) : null;
    }

    Element element() {
        return element;
    }

    @Override
    public String name() {
        return element.getLocalName();
    }

    @Override
    public String display() {
        return "<" + element.getLocalName() + ">";
    }

    @Override
    public String key(String attribute) {
        return attribute;
    }

    @Override
    public String scriptForms() {
        return "expr attribute or element body";
    }

    @Override
    public String valueSourceForms() {
        return "a binding attribute or a script expression (" + scriptForms() + ")";
    }

    @Override
    public String beanRefExample(String beanName) {
        return "<bean-ref name=\"" + beanName + "\"/>";
    }

    @Override
    public String attribute(String name) {
        return element.getAttribute(name);
    }

    @Override
    public boolean hasAttribute(String name) {
        return element.hasAttribute(name);
    }

    @Override
    public List<RuliiNode> children() {
        return wrap(DomUtils.getChildElements(element));
    }

    @Override
    public List<RuliiNode> children(String name) {
        return wrap(DomUtils.getChildElementsByTagName(element, name));
    }

    @Override
    public RuliiNode child(String name) {
        return of(DomUtils.getChildElementByTagName(element, name));
    }

    @Override
    public String text() {
        return DomUtils.getTextValue(element);
    }

    @Override
    public String textContent() {
        return element.getTextContent();
    }

    /** The element's own text starts where its start tag does: the text runs on from the tag. */
    @Override
    public int textLine() {
        Integer line = LineTrackingDocumentLoader.lineOf(element);
        return line != null ? line : 0;
    }

    @Override
    public RuliiNode fileLevel(String name) {
        NodeList list = element.getOwnerDocument().getElementsByTagNameNS(RuliiNamespaceHandler.NAMESPACE_URI, name);
        return list.getLength() > 0 ? new DomNode((Element) list.item(0)) : null;
    }

    @Override
    public Object source() {
        return element;
    }

    private static List<RuliiNode> wrap(List<Element> elements) {
        return elements.stream().<RuliiNode>map(DomNode::new).toList();
    }

    @Override
    public String toString() {
        return "DomNode" + display();
    }
}
