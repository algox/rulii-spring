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

import org.rulii.spring.definition.XmlSource;
import org.rulii.spring.definition.YamlRuleReader;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

/**
 * The only place {@link RuleRegistrar} reaches {@link YamlRuleReader}. The reader uses SnakeYAML,
 * and the JVM may load SnakeYAML classes as soon as it checks the reader; keeping every use of it
 * in this class means the registrar runs without SnakeYAML when no YAML locations are declared.
 * Call only once SnakeYAML is known to be present.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class YamlRuleFiles {

    private YamlRuleFiles() {
        super();
    }

    static boolean isRuleFile(String fileName) {
        return YamlRuleReader.isRuleFile(fileName);
    }

    /**
     * Reads one file, and the files it imports, into the registry.
     *
     * @param resource       the file.
     * @param label          the label the file is known by in sources and errors; imported files
     *                       get their default label.
     * @param registry       where the definitions are registered.
     * @param resourceLoader resolves imports written with a prefix.
     * @return the number of definitions registered.
     */
    static int load(Resource resource, String label, BeanDefinitionRegistry registry, ResourceLoader resourceLoader) {
        YamlRuleReader reader = new YamlRuleReader(registry, resourceLoader,
                r -> r.equals(resource) ? label : XmlSource.location(r));
        return reader.loadDefinitions(resource);
    }
}
