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

import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.ManagedMap;
import org.springframework.beans.factory.xml.ParserContext;
import org.springframework.util.StringUtils;
import org.w3c.dom.Element;

import java.util.List;
import java.util.Map;

/**
 * Parses all predefined validation rule elements (e.g. {@code <rulii:notNull>},
 * {@code <rulii:min>}, {@code <rulii:pattern>}) and registers a
 * {@link PredefinedValidationRuleFactoryBean} bean definition for each.
 *
 * <p>The element's local name is stored as the {@code type} property and drives dispatch
 * to the appropriate {@link org.rulii.validation.rules.Validators} factory method at startup.
 *
 * <p>Common attributes parsed from every element:
 * <ul>
 *   <li>{@code name} (required) — bean name</li>
 *   <li>{@code binding} — shorthand value source: a named binding from the RuleContext</li>
 *   <li>{@code expr} — script expression value source (alternative to binding)</li>
 *   <li>{@code language} — overrides the default scripting language for expr/body</li>
 *   <li>{@code description}, {@code errorCode}, {@code severity}, {@code errorMessage} — optional overrides</li>
 * </ul>
 *
 * <p>Beyond those, an element carries the values its validator requires (e.g. {@code min}) and one
 * optional attribute per setting of the validator's builder
 * ({@link PredefinedValidationRuleFactoryBean#OPTIONS}).
 *
 * @author Max Arulananthan
 * @since 1.0
 */
class PredefinedValidationRuleBeanDefinitionParser extends AbstractRuliiBeanDefinitionParser {

    PredefinedValidationRuleBeanDefinitionParser() {
        super();
    }

    @Override
    protected Class<?> getBeanClass(Element element) {
        return PredefinedValidationRuleFactoryBean.class;
    }

    @Override
    protected void doParse(Element element, ParserContext parserContext, BeanDefinitionBuilder builder) {
        populate(new DomNode(element), builder, DefinitionContext.of(parserContext));
    }

    /**
     * Populates a {@link BeanDefinitionBuilder} for {@link PredefinedValidationRuleFactoryBean}
     * from the given predefined rule element. Called both by this parser and by
     * {@link RuleSetBeanDefinitionParser} when processing inline predefined rules inside
     * a {@code <rulii:rules>} block.
     *
     * @param element the predefined rule element (e.g. {@code <rulii:notNull>})
     * @param builder the builder to populate
     * @param context the definition context used for error reporting
     */
    static void populate(RuliiNode element, BeanDefinitionBuilder builder, DefinitionContext context) {
        String type = element.name();

        builder.addPropertyValue("type", type);
        builder.addPropertyValue("name", element.attribute("name"));
        builder.addPropertyValue("defaultLanguage", RuliiNamespaceHandler.getDefaultLanguage(element));
        builder.addPropertyValue("valueSource", ValueSource.parse(element, context));

        String description = element.attribute("description");
        String errorCode = element.attribute("errorCode");
        String severity = element.attribute("severity");
        String errorMessage = element.attribute("errorMessage");

        if (StringUtils.hasText(description)) builder.addPropertyValue("description", description);
        builder.addPropertyValue("category", RuliiNamespaceHandler.getCategory(element));
        builder.addPropertyValue("tags", RuliiNamespaceHandler.getTags(element));
        if (StringUtils.hasText(errorCode)) builder.addPropertyValue("errorCode", errorCode);
        if (StringUtils.hasText(severity)) builder.addPropertyValue("severity", severity);
        if (StringUtils.hasText(errorMessage)) builder.addPropertyValue("errorMessage", errorMessage);

        parseTypeSpecificAttributes(type, element, builder);
        builder.addPropertyValue("options", parseOptions(type, element));
    }

    /**
     * Collects the optional settings declared on the element. Only attributes that are present are
     * copied, so a setting left out keeps the default of the validator's builder.
     */
    private static Map<String, String> parseOptions(String type, RuliiNode element) {
        Map<String, String> result = new ManagedMap<>();

        for (String option : PredefinedValidationRuleFactoryBean.COMMON_OPTIONS) {
            if (element.hasAttribute(option)) result.put(option, element.attribute(option));
        }

        for (String option : PredefinedValidationRuleFactoryBean.OPTIONS.getOrDefault(type, List.of())) {
            if (element.hasAttribute(option)) result.put(option, element.attribute(option));
        }

        return result;
    }

    private static void parseTypeSpecificAttributes(String type, RuliiNode element, BeanDefinitionBuilder builder) {
        switch (type) {
            case "min", "decimalMin", "durationMin" ->
                builder.addPropertyValue("min", element.attribute("min"));
            case "max", "decimalMax", "durationMax" ->
                builder.addPropertyValue("max", element.attribute("max"));
            case "size", "codePointLength" -> {
                builder.addPropertyValue("min", element.attribute("min"));
                builder.addPropertyValue("max", element.attribute("max"));
            }
            case "digits" -> {
                builder.addPropertyValue("maxIntegerDigits", element.attribute("maxIntegerDigits"));
                builder.addPropertyValue("maxFractionDigits", element.attribute("maxFractionDigits"));
            }
            case "pattern" -> {
                builder.addPropertyValue("pattern", element.attribute("pattern"));
                builder.addPropertyValue("caseSensitive",
                        RuliiNamespaceHandler.parseBooleanAttribute(element.attribute("caseSensitive"), true));
            }
            case "assertEquals", "assertNotEquals" ->
                builder.addPropertyValue("value", element.attribute("value"));
            case "startsWith" ->
                builder.addPropertyValue("items", parseChildTextContent(element, "prefix"));
            case "endsWith" ->
                builder.addPropertyValue("items", parseChildTextContent(element, "suffix"));
            case "in" ->
                builder.addPropertyValue("items", parseChildTextContent(element, "item"));
        }
    }

    private static List<String> parseChildTextContent(RuliiNode parent, String childTagName) {
        return parent.children(childTagName)
                .stream()
                .map(e -> e.textContent().strip())
                .toList();
    }
}
