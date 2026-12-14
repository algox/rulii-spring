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
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.xml.ParserContext;
import org.springframework.util.Assert;

/**
 * What the definition parsers need from the file being read, whatever its format: report an error
 * at an element, record where a definition came from, name and register the beans an element
 * declares inline.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
interface DefinitionContext {

    /**
     * Reports a problem at an element. Fails fast: the reader throws, so code after a call is
     * reached only by a reader that collects problems instead.
     *
     * @param message what is wrong.
     * @param node    where.
     */
    void error(String message, RuliiNode node);

    /**
     * Records the defining file and the element's position on a definition.
     *
     * @param definition the bean definition.
     * @param node       the element that declared it.
     */
    void stampSource(AbstractBeanDefinition definition, RuliiNode node);

    /**
     * A generated name for a definition declared without one.
     *
     * @param definition the bean definition.
     * @return a unique bean name.
     */
    String generateBeanName(BeanDefinition definition);

    /**
     * Where inline definitions are registered.
     *
     * @return the registry.
     */
    BeanDefinitionRegistry registry();

    /**
     * The context of an XML file, through Spring's parser context: everything is done exactly as the
     * parsers did it with the parser context directly.
     *
     * @param parserContext Spring's parser context.
     * @return the definition context.
     */
    static DefinitionContext of(ParserContext parserContext) {
        Assert.notNull(parserContext, "parserContext cannot be null.");
        return new DefinitionContext() {
            @Override
            public void error(String message, RuliiNode node) {
                parserContext.getReaderContext().error(message, node.source());
            }

            @Override
            public void stampSource(AbstractBeanDefinition definition, RuliiNode node) {
                definition.setResource(parserContext.getReaderContext().getResource());
                definition.setSource(parserContext.extractSource(node.source()));
            }

            @Override
            public String generateBeanName(BeanDefinition definition) {
                return parserContext.getReaderContext().generateBeanName(definition);
            }

            @Override
            public BeanDefinitionRegistry registry() {
                return parserContext.getRegistry();
            }
        };
    }
}
