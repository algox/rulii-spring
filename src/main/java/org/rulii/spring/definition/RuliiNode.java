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

import java.util.List;

/**
 * A read-only view of one element of a rule definition file, whatever its format. The definition
 * parsers read only this, so one copy of the parsing rules serves every format: {@link DomNode} is
 * an element of an XML file.
 *
 * <p>Names are the parsers' names, the ones the XML schema uses ({@code pre-condition},
 * {@code bean-ref}, {@code errorCode}). A missing attribute reads as the empty string, as a DOM
 * attribute does, so the parsers test with {@code StringUtils.hasText} as before.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
interface RuliiNode {

    /**
     * The element name, e.g. {@code rule} or {@code pre-condition}.
     *
     * @return the name; never null.
     */
    String name();

    /**
     * How errors name this element, e.g. {@code <rule>} for XML.
     *
     * @return the display name; never null.
     */
    String display();

    /**
     * How errors name one of this element's attributes: the parser name for XML ({@code bean-ref}),
     * the YAML key for YAML ({@code beanRef}).
     *
     * @param attribute the parser name of the attribute.
     * @return the name as the file spells it.
     */
    String key(String attribute);

    /**
     * How an error tells the reader to write a script, in the file's own terms: for XML
     * {@code expr attribute or element body}.
     *
     * @return the phrase; never null.
     */
    String scriptForms();

    /**
     * How an error tells the reader to give a validator its value, in the file's own terms: for XML
     * {@code a binding attribute or a script expression (expr attribute or element body)}.
     *
     * @return the phrase; never null.
     */
    String valueSourceForms();

    /**
     * How an error shows a reference to an existing rule, in the file's own terms: for XML
     * {@code <bean-ref name="X"/>}.
     *
     * @param beanName the rule's bean name.
     * @return the example; never null.
     */
    String beanRefExample(String beanName);

    /**
     * An attribute's value.
     *
     * @param name the attribute name.
     * @return the value, or the empty string when the attribute is absent.
     */
    String attribute(String name);

    /**
     * Whether the attribute is present, even when empty.
     *
     * @param name the attribute name.
     * @return true when present.
     */
    boolean hasAttribute(String name);

    /**
     * The child elements, in file order.
     *
     * @return the children; never null.
     */
    List<RuliiNode> children();

    /**
     * The child elements with the given name, in file order.
     *
     * @param name the element name.
     * @return the matching children; never null.
     */
    List<RuliiNode> children(String name);

    /**
     * The first child element with the given name.
     *
     * @param name the element name.
     * @return the child, or null when there is none.
     */
    RuliiNode child(String name);

    /**
     * The element's own text: its direct text and CDATA, not the text of child elements.
     *
     * @return the text, not stripped; never null.
     */
    String text();

    /**
     * All text inside the element, child elements included.
     *
     * @return the text, not stripped; never null.
     */
    String textContent();

    /**
     * The line the element's own text starts on, so a reader of that text (a decision table's rows)
     * can name lines in the file.
     *
     * @return the 1-based line, or 0 when unknown.
     */
    int textLine();

    /**
     * The first element with the given name anywhere in the same file, for file-level settings
     * such as {@code defaults} and {@code scripting}.
     *
     * @param name the element name.
     * @return the element, or null when the file has none.
     */
    RuliiNode fileLevel(String name);

    /**
     * What a source extractor and an error report are given for this element: the DOM node for XML.
     *
     * @return the source object; never null.
     */
    Object source();
}
