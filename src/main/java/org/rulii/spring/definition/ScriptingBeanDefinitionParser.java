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

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.xml.BeanDefinitionParser;
import org.springframework.beans.factory.xml.ParserContext;
import org.springframework.util.StringUtils;
import org.w3c.dom.Element;

import java.util.List;

/**
 * Parser for the {@code <rulii:scripting>} element. Its default language registers no Spring bean
 * and carries no parse-time behavior: it is a purely declarative, file-scoped directive
 * read by the other parsers via {@link RuliiNamespaceHandler#getDefaultLanguage(Element)}.
 * Each {@code <init>} inside it registers a {@link ScriptInitBean}.
 *
 * <p>Because the directive is looked up from the document rather than applied while
 * parsing, it takes effect regardless of its position in the file, and it never affects
 * other XML files parsed by the same reader.
 *
 * @author Max Arulananthan
 * @since 1.0
 */
class ScriptingBeanDefinitionParser implements BeanDefinitionParser {

    ScriptingBeanDefinitionParser() {
        super();
    }

    @Override
    public BeanDefinition parse(Element element, ParserContext parserContext) {
        registerInits(new DomNode(element), DefinitionContext.of(parserContext));
        return null;
    }

    /**
     * Registers a {@link ScriptInitBean} for each init script of a {@code scripting} element.
     *
     * @param scripting the element.
     * @param context   the definition context.
     * @return how many there were.
     */
    static int registerInits(RuliiNode scripting, DefinitionContext context) {
        List<RuliiNode> inits = scripting.children("init");

        for (RuliiNode init : inits) {
            ScriptExpression script = ScriptExpression.tryParse(init);
            String file = init.attribute("file");

            if ((script != null) == StringUtils.hasText(file)) {
                context.error(init.display() + " takes its script one way: as text, or from a [" + init.key("file") + "].", init);
            }

            String language = init.attribute("language");
            BeanDefinitionBuilder builder = BeanDefinitionBuilder.genericBeanDefinition(ScriptInitBean.class);
            builder.addPropertyValue("language", StringUtils.hasText(language) ? language : RuliiNamespaceHandler.getDefaultLanguage(init));
            // Not its text, in which Spring would resolve the placeholders a first time.
            if (script != null) builder.addPropertyValue("script", script);
            else builder.addPropertyValue("file", file);

            AbstractBeanDefinition definition = builder.getBeanDefinition();
            context.stampSource(definition, init);
            context.registry().registerBeanDefinition(context.generateBeanName(definition), definition);
        }

        if (!inits.isEmpty() && !context.registry().containsBeanDefinition(ScriptInitOrder.BEAN_NAME)) {
            context.registry().registerBeanDefinition(ScriptInitOrder.BEAN_NAME,
                    BeanDefinitionBuilder.genericBeanDefinition(ScriptInitOrder.class).getBeanDefinition());
        }

        return inits.size();
    }
}
