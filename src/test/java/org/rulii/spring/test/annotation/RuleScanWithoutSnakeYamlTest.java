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
package org.rulii.spring.test.annotation;

import org.junit.jupiter.api.Test;
import org.rulii.spring.annotation.RuleScan;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.rulii.spring.config.RuleConfig;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SnakeYAML is optional: an application without it that scans classes and XML must start as
 * before, and one that declares {@code yamlLocations} must fail with a message naming the
 * dependency. Each case runs in a class loader that sees the test classpath without
 * {@code org.yaml}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class RuleScanWithoutSnakeYamlTest {

    RuleScanWithoutSnakeYamlTest() {
        super();
    }

    @Configuration
    @Import(RuleConfig.class)
    @RuleScan(scanBasePackages = "org.rulii.spring.test.rules.xmlscan", xmlLocations = "classpath:rules/xml-scan/")
    static class ClassesAndXmlConfig {}

    @Configuration
    @RuleScan(yamlLocations = "classpath:rules/yaml-scan/")
    static class YamlConfig {}

    /**
     * Runs inside the class loader without SnakeYAML.
     *
     * @param configName the simple name of the nested configuration to start.
     * @return what was seen, as text the test compares.
     */
    public static String start(String configName) {
        Class<?> config = "YamlConfig".equals(configName) ? YamlConfig.class : ClassesAndXmlConfig.class;
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(config)) {
            return "started:" + context.containsBean("XmlScanRule1") + "," + context.containsBean("XmlDeclaredAgeRule");
        } catch (Exception e) {
            Throwable cause = e;
            while (cause.getCause() != null) cause = cause.getCause();
            return "failed:" + cause.getMessage();
        }
    }

    private static String startWithoutSnakeYaml(String configName) throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            urls.add(new File(entry).toURI().toURL());
        }

        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        try (URLClassLoader loader = new WithoutSnakeYaml(urls.toArray(new URL[0]))) {
            assertThrows(ClassNotFoundException.class, () -> Class.forName("org.yaml.snakeyaml.Yaml", false, loader));
            Thread.currentThread().setContextClassLoader(loader);
            Method start = loader.loadClass(RuleScanWithoutSnakeYamlTest.class.getName()).getMethod("start", String.class);
            start.setAccessible(true);
            assertNotSame(RuleScanWithoutSnakeYamlTest.class, start.getDeclaringClass(), "must run in the other class loader");
            return (String) start.invoke(null, configName);
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
    }

    @Test
    void classesAndXmlStartWithoutSnakeYaml() throws Exception {
        assertEquals("started:true,true", startWithoutSnakeYaml("ClassesAndXmlConfig"));
    }

    @Test
    void yamlLocationsWithoutSnakeYamlFailWithTheDependencyNamed() throws Exception {
        assertEquals("failed:@RuleScan(yamlLocations) needs SnakeYAML (org.yaml:snakeyaml) on the classpath;"
                + " Spring Boot applications already have it.", startWithoutSnakeYaml("YamlConfig"));
    }

    /** The test classpath, own copy of every class, and no {@code org.yaml}. */
    private static final class WithoutSnakeYaml extends URLClassLoader {

        WithoutSnakeYaml(URL[] urls) {
            super(urls, ClassLoader.getPlatformClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("org.yaml.")) throw new ClassNotFoundException(name);
            return super.loadClass(name, resolve);
        }

        @Override
        public URL findResource(String name) {
            return name.startsWith("org/yaml/") ? null : super.findResource(name);
        }

        @Override
        public Enumeration<URL> findResources(String name) throws IOException {
            return name.startsWith("org/yaml/") ? Collections.emptyEnumeration() : super.findResources(name);
        }
    }
}
