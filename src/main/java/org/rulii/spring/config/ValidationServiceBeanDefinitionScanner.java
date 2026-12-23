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
package org.rulii.spring.config;

import org.rulii.validation.beans.ValidationService;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.filter.AnnotationTypeFilter;

/**
 * Scans the classpath for interfaces annotated with {@link ValidationService}, honouring {@code @Profile} and
 * {@code @Conditional} as {@link RuleBeanDefinitionScanner} does for rules. Loaded only with rulii-bean-validation
 * on the classpath.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class ValidationServiceBeanDefinitionScanner extends ClassPathScanningCandidateComponentProvider {

    /**
     * Constructs a new scanner.
     *
     * @param environment    the environment used to evaluate {@code @Profile} / {@code @Conditional}
     * @param resourceLoader the resource loader used to locate candidate interfaces
     */
    ValidationServiceBeanDefinitionScanner(Environment environment, ResourceLoader resourceLoader) {
        super(false, environment);
        if (resourceLoader != null) setResourceLoader(resourceLoader);
        addIncludeFilter(new AnnotationTypeFilter(ValidationService.class));
    }

    /**
     * Anything annotated: Spring's scanner leaves interfaces out, and a class is refused where the validator is created.
     */
    @Override
    protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
        return true;
    }
}
