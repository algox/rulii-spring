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
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Starts the init scripts of the rule files before anything else in them: every definition read from a rule file
 * depends on every {@link ScriptInitBean} of the application context, whichever file declares it. Whoever is given a
 * rule can run it, also while the application is starting. Registered along with the first init script.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class ScriptInitOrder implements BeanFactoryPostProcessor {

    static final String BEAN_NAME                 = "rulii.scriptInitOrder";
    private static final String DEFINITIONS       = ScriptInitOrder.class.getPackageName() + ".";

    ScriptInitOrder() {
        super();
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        List<String> inits = new ArrayList<>();
        List<BeanDefinition> dependents = new ArrayList<>();

        for (String name : beanFactory.getBeanDefinitionNames()) {
            BeanDefinition definition = beanFactory.getBeanDefinition(name);
            String className = definition.getBeanClassName();
            if (className == null || !className.startsWith(DEFINITIONS) || BEAN_NAME.equals(name)) continue;

            if (className.equals(ScriptInitBean.class.getName())) inits.add(name);
            else dependents.add(definition);
        }

        for (BeanDefinition definition : dependents) {
            definition.setDependsOn(StringUtils.concatenateStringArrays(inits.toArray(String[]::new), definition.getDependsOn()));
        }
    }
}
