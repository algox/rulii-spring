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
import org.springframework.beans.factory.support.ManagedList;
import org.springframework.beans.factory.xml.ParserContext;
import org.springframework.util.StringUtils;
import org.w3c.dom.Element;

import java.util.List;

/**
 * Parses a {@code <rulii:rule>} element and registers a {@link RuleFactoryBean} bean
 * definition whose name equals the element's {@code name} attribute.
 *
 * <p>Supported child elements:
 * <ul>
 *   <li>{@code <pre-condition>} — guard evaluated before the main condition</li>
 *   <li>{@code <given>} — main boolean condition</li>
 *   <li>{@code <then>} — one or more side-effect actions (executed in order)</li>
 *   <li>{@code <otherwise>} — action executed when the condition is false</li>
 * </ul>
 *
 * <p>Each child element accepts either an {@code expr} attribute or inline text as the script
 * body, plus an optional {@code language} override.
 *
 * @author Max Arulananthan
 * @since 1.0
 */
class RuleBeanDefinitionParser extends AbstractRuliiBeanDefinitionParser {

    RuleBeanDefinitionParser() {
        super();
    }

    @Override
    protected Class<?> getBeanClass(Element element) {
        return RuleFactoryBean.class;
    }

    @Override
    protected void doParse(Element element, ParserContext parserContext, BeanDefinitionBuilder builder) {
        populate(new DomNode(element), builder, DefinitionContext.of(parserContext));
    }

    /**
     * Populates a {@link BeanDefinitionBuilder} for {@link RuleFactoryBean} from the given
     * {@code <rule>} element. Called both by this parser and by
     * {@link RuleSetBeanDefinitionParser} when processing inline rules inside a
     * {@code <rulii:rules>} block, so both declaration styles always parse identically.
     *
     * @param element the {@code <rule>} element
     * @param builder the builder to populate
     * @param context the definition context used for error reporting
     */
    static void populate(RuliiNode element, BeanDefinitionBuilder builder, DefinitionContext context) {

        builder.addPropertyValue("name", element.attribute("name"));
        builder.addPropertyValue("description", element.attribute("description"));
        builder.addPropertyValue("category", RuliiNamespaceHandler.getCategory(element));
        builder.addPropertyValue("tags", RuliiNamespaceHandler.getTags(element));
        builder.addPropertyValue("defaultLanguage", RuliiNamespaceHandler.getDefaultLanguage(element));

        ScriptExpression preCondition = ScriptExpression.fromAttributeOrChild(element, "pre-condition", context);
        if (preCondition != null) {
            builder.addPropertyValue("preCondition", preCondition);
        }

        ScriptExpression given = ScriptExpression.fromAttributeOrChild(element, "given", context);
        if (given != null) {
            builder.addPropertyValue("condition", given);
        }

        String thenAttribute = element.attribute("then");
        List<RuliiNode> actions = element.children("then");

        if (StringUtils.hasText(thenAttribute) && !actions.isEmpty()) {
            context.error(element.display()
                    + " declares [then] both as an attribute and as child element(s); use one or the other.", element);
        }

        if (StringUtils.hasText(thenAttribute)) {
            ManagedList<ScriptExpression> thenActions = new ManagedList<>();
            thenActions.add(new ScriptExpression(null, thenAttribute));
            builder.addPropertyValue("thenActions", thenActions);
        } else if (!actions.isEmpty()) {
            ManagedList<ScriptExpression> thenActions = new ManagedList<>();
            actions.forEach(e -> thenActions.add(ScriptExpression.parse(e, context)));
            builder.addPropertyValue("thenActions", thenActions);
        }

        ScriptExpression otherwise = ScriptExpression.fromAttributeOrChild(element, "otherwise", context);
        if (otherwise != null) {
            builder.addPropertyValue("otherwiseAction", otherwise);
        }
    }
}
