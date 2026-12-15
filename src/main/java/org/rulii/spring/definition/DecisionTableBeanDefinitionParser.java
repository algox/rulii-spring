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
import org.springframework.beans.factory.xml.ParserContext;
import org.springframework.util.StringUtils;
import org.w3c.dom.Element;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Parses a decision table, {@code <rulii:decisionTable>} in XML or an entry of {@code decisionTables} in
 * YAML and JSON, into a {@link DecisionTableFactoryBean} definition named after the table.
 *
 * <p>Children: {@code <param>}, {@code <pre-condition>}, {@code <initializer>}, the {@code <input>} and
 * {@code <output>} columns, {@code <rows>} (the rows as text, or {@code file=} a pipe grid or CSV file),
 * {@code <finalizer>} and {@code <error-handler>}. The hit policy supplies the stop condition and the result
 * extractor, so a table has neither.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableBeanDefinitionParser extends AbstractRuliiBeanDefinitionParser {

    DecisionTableBeanDefinitionParser() {
        super();
    }

    @Override
    protected Class<?> getBeanClass(Element element) {
        return DecisionTableFactoryBean.class;
    }

    @Override
    protected void doParse(Element element, ParserContext parserContext, BeanDefinitionBuilder builder) {
        populate(new DomNode(element), builder, DefinitionContext.of(parserContext));
    }

    static void populate(RuliiNode element, BeanDefinitionBuilder builder, DefinitionContext context) {
        String name = element.attribute("name");
        builder.addPropertyValue("name", name);
        builder.addPropertyValue("description", element.attribute("description"));
        builder.addPropertyValue("category", RuliiNamespaceHandler.getCategory(element));
        builder.addPropertyValue("tags", RuliiNamespaceHandler.getTags(element));
        builder.addPropertyValue("defaultLanguage", RuliiNamespaceHandler.getDefaultLanguage(element));
        if (StringUtils.hasText(element.attribute("language"))) builder.addPropertyValue("language", element.attribute("language"));
        builder.addPropertyValue("hitPolicy", textOr(element.attribute("hitPolicy"), "FIRST"));
        builder.addPropertyValue("noMatch", textOr(element.attribute("noMatch"), "EMPTY"));

        List<RuleSetFactoryBean.InputParameterDefinition> params = new ArrayList<>();
        for (RuliiNode param : element.children("param")) params.add(RuleSetBeanDefinitionParser.parseParam(param, context));
        if (!params.isEmpty()) builder.addPropertyValue("params", params);

        ScriptExpression preCondition = ScriptExpression.fromAttributeOrChild(element, "pre-condition", context);
        if (preCondition != null) builder.addPropertyValue("preCondition", preCondition);
        ScriptExpression initializer = ScriptExpression.fromAttributeOrChild(element, "initializer", context);
        if (initializer != null) builder.addPropertyValue("initializer", initializer);
        ScriptExpression finalizer = ScriptExpression.fromAttributeOrChild(element, "finalizer", context);
        if (finalizer != null) builder.addPropertyValue("finalizer", finalizer);
        RuliiNode errorHandler = element.child("error-handler");
        if (errorHandler != null) builder.addPropertyValue("errorHandler", ScriptExpression.parse(errorHandler, context));

        List<DecisionTableFactoryBean.InputDefinition> inputs = new ArrayList<>();
        for (RuliiNode input : element.children("input")) {
            String binding = blankToNull(input.attribute("binding"));
            String expr = blankToNull(input.attribute("expr"));
            if (binding != null && expr != null) {
                context.error(input.display() + " [" + input.attribute("name") + "] reads its value one way: give "
                        + input.key("binding") + " or " + input.key("expr") + ", not both.", input);
            }
            inputs.add(new DecisionTableFactoryBean.InputDefinition(input.attribute("name"), input.attribute("type"),
                    binding, expr, blankToNull(input.attribute("language")), list(input.attribute("allowedValues"))));
        }
        List<DecisionTableFactoryBean.OutputDefinition> outputs = new ArrayList<>();
        for (RuliiNode output : element.children("output")) {
            outputs.add(new DecisionTableFactoryBean.OutputDefinition(output.attribute("name"), output.attribute("type"),
                    output.hasAttribute("default") ? output.attribute("default") : null,
                    blankToNull(output.attribute("language")), list(output.attribute("allowedValues"))));
        }
        if (inputs.isEmpty()) context.error("Decision table [" + name + "] has no " + element.key("input") + " columns.", element);
        if (outputs.isEmpty()) context.error("Decision table [" + name + "] has no " + element.key("output") + " columns.", element);
        builder.addPropertyValue("inputs", inputs);
        builder.addPropertyValue("outputs", outputs);

        RuliiNode rows = element.child("rows");
        String file = rows != null ? blankToNull(rows.attribute("file")) : null;
        String text = rows != null && StringUtils.hasText(rows.text()) ? rows.text() : null;
        if (rows == null || (file == null && text == null)) {
            context.error("Decision table [" + name + "] has no " + element.key("rows") + ": give them as text, or a "
                    + element.key("file") + " to read them from.", rows != null ? rows : element);
        } else if (file != null && text != null) {
            context.error("Decision table [" + name + "] gives its " + element.key("rows") + " twice: as text and as a "
                    + element.key("file") + ". Give one.", rows);
        }
        builder.addPropertyValue("rows", new DecisionTableFactoryBean.RowsDefinition(text, rows != null ? rows.textLine() : 0, file));
    }

    private static String textOr(String value, String otherwise) {
        return StringUtils.hasText(value) ? value : otherwise;
    }

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value : null;
    }

    /** A comma list, as {@code allowedValues="STANDARD,EXPRESS"} or a YAML list gives it. */
    private static List<String> list(String value) {
        if (!StringUtils.hasText(value)) return List.of();
        return Arrays.stream(value.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }
}
