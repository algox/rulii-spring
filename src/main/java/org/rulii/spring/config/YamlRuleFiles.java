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
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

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
     * Reads the files a scan found, and the files they import, into the registry, through one reader: a file reached
     * more than once (scanned and imported, or imported by two files) registers once, and is known by its scan label
     * whichever way reaches it first.
     *
     * @param files          the files found, in load order, with the label each is known by in sources and errors;
     *                       files reached only by an import get their default label.
     * @param registry       where the definitions are registered.
     * @param resourceLoader resolves imports written with a prefix.
     * @param environment    the application's environment, for the profiles of imported XML files.
     * @return the number of definitions registered.
     */
    static int load(Map<Resource, String> files, BeanDefinitionRegistry registry, ResourceLoader resourceLoader,
                    Environment environment) {
        Map<String, String> labels = new HashMap<>();
        files.forEach((resource, label) -> labels.putIfAbsent(identity(resource), label));
        YamlRuleReader reader = new YamlRuleReader(registry, resourceLoader, environment,
                r -> labels.getOrDefault(identity(r), XmlSource.location(r)));
        int count = 0;
        for (Resource resource : files.keySet()) count += reader.loadDefinitions(resource);
        return count;
    }

    /** A file's identity, as the reader keys it: its URI. */
    private static String identity(Resource resource) {
        try {
            return resource.getURI().toString();
        } catch (IOException e) {
            return resource.getDescription();
        }
    }
}
