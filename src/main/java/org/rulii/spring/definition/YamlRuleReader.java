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

import org.springframework.beans.factory.BeanDefinitionStoreException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionReaderUtils;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.env.Environment;
import org.springframework.core.env.EnvironmentCapable;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.util.Assert;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.Node;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * Reads rule definitions from YAML and JSON files into a bean definition registry, as Spring's XML
 * reader does for the rulii namespace: the same definitions, built by the same parsers, with the file
 * and line of each recorded as a {@link RuleFileSource}. A file's {@code imports} are read first;
 * an imported XML file goes through Spring's XML reader.
 *
 * <p>Needs SnakeYAML on the classpath (Spring Boot applications have it). The file is only ever read
 * as data: SnakeYAML composes a node tree and no Java object is built from it.</p>
 *
 * <p>An instance is not thread-safe, and remembers every file it has read (so each registers once): use one per
 * load, as {@code @RuleScan} does.</p>
 *
 * <p>Editors can check a file against {@code rulii-spring.schema.json}, shipped beside this class and
 * published at {@code https://www.rulii.org/spring/rulii-spring.schema.json}. A top-level
 * {@code $schema} key naming it is ignored.</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class YamlRuleReader {

    private final BeanDefinitionRegistry registry;
    private final ResourceLoader resourceLoader;
    private final Environment environment;
    private final Function<Resource, String> locator;
    private final Deque<String> loading = new ArrayDeque<>();
    // Every file read, so a file reached twice (scanned and imported, or imported by two files) registers once.
    private final Set<String> loaded = new HashSet<>();

    /**
     * @param registry where the definitions are registered; its environment, when it has one (an application context
     *                 does), is the one XML imports read their {@code <beans profile="...">} sections against, as
     *                 Spring's own readers take it.
     */
    public YamlRuleReader(BeanDefinitionRegistry registry) {
        this(registry, new DefaultResourceLoader(),
                registry instanceof EnvironmentCapable capable ? capable.getEnvironment() : new StandardEnvironment(),
                XmlSource::location);
    }

    /**
     * @param registry       where the definitions are registered.
     * @param resourceLoader resolves {@code imports} written with a prefix ({@code classpath:...}).
     * @param environment    the application's environment: XML files imported from YAML read their
     *                       {@code <beans profile="...">} sections against its active profiles.
     * @param locator        the label a file is known by in sources and errors.
     */
    public YamlRuleReader(BeanDefinitionRegistry registry, ResourceLoader resourceLoader, Environment environment,
                          Function<Resource, String> locator) {
        super();
        Assert.notNull(registry, "registry cannot be null.");
        Assert.notNull(resourceLoader, "resourceLoader cannot be null.");
        Assert.notNull(environment, "environment cannot be null.");
        Assert.notNull(locator, "locator cannot be null.");
        this.registry = registry;
        this.resourceLoader = resourceLoader;
        this.environment = environment;
        this.locator = locator;
    }

    /**
     * Whether a file name is one this reader reads: {@code .yaml}, {@code .yml} or {@code .json}.
     *
     * @param fileName the file name; may be null.
     * @return true for a YAML or JSON file.
     */
    public static boolean isRuleFile(String fileName) {
        if (fileName == null) return false;
        String name = fileName.toLowerCase(Locale.ROOT);
        return name.endsWith(".yaml") || name.endsWith(".yml") || name.endsWith(".json");
    }

    /**
     * Reads a file and the files it imports, registering every definition in them. A file this reader has already
     * read (scanned and imported, or imported by two files) is skipped: each file registers once.
     *
     * @param resource the file.
     * @return the number of definitions registered, imports included.
     * @throws BeanDefinitionStoreException when a file cannot be read or is not a valid rule file.
     */
    public int loadDefinitions(Resource resource) throws BeanDefinitionStoreException {
        Assert.notNull(resource, "resource cannot be null.");
        String location = locator.apply(resource);
        String identity = identity(resource);

        if (!loaded.add(identity)) return 0;

        loading.push(identity);
        try {
            YamlTranslator.Result file = new YamlTranslator(resource, location).translate(compose(resource, location));
            int count = 0;
            for (YamlTranslator.Import entry : file.imports()) count += loadImport(resource, location, entry);
            DefinitionContext context = context(resource, location);
            for (RuliiNode node : file.root().children()) {
                if (YamlSpec.DEFAULTS.equals(node.name())) continue;
                if (YamlSpec.SCRIPTING.equals(node.name())) {
                    count += ScriptingBeanDefinitionParser.registerInits(node, context);
                    continue;
                }
                register(node, context);
                count++;
            }
            return count;
        } finally {
            loading.pop();
        }
    }

    private int loadImport(Resource from, String location, YamlTranslator.Import entry) {
        Resource target;
        try {
            target = RuleFiles.resolve(entry.location(), from, resourceLoader);
        } catch (IOException e) {
            throw YamlTranslator.failure(from, location, entry.line(), "Cannot resolve the import [" + entry.location() + "]: " + e.getMessage());
        }

        if (!target.exists()) {
            throw YamlTranslator.failure(from, location, entry.line(), "The imported file [" + entry.location() + "] does not exist.");
        }
        if (loading.contains(identity(target))) {
            throw YamlTranslator.failure(from, location, entry.line(), "Import cycle: [" + entry.location()
                    + "] is already being read; it imports this file, directly or through other files.");
        }

        String name = target.getFilename();
        if (isRuleFile(name)) return loadDefinitions(target);

        if (name != null && name.toLowerCase(Locale.ROOT).endsWith(".xml")) {
            XmlBeanDefinitionReader reader = new XmlBeanDefinitionReader(registry);
            // The registry alone is often not EnvironmentCapable: without this the reader falls back to a fresh
            // StandardEnvironment and silently skips <beans profile="..."> sections (as RuleRegistrar notes).
            reader.setEnvironment(environment);
            reader.setResourceLoader(resourceLoader);
            reader.setDocumentLoader(new LineTrackingDocumentLoader());
            reader.setSourceExtractor(new XmlSourceExtractor(locator));
            return reader.loadBeanDefinitions(target);
        }

        throw YamlTranslator.failure(from, location, entry.line(), "The import [" + entry.location()
                + "] is not a rule file: imports name .yaml, .yml, .json or .xml files.");
    }

    private void register(RuliiNode node, DefinitionContext context) {
        BeanDefinitionBuilder builder;
        switch (node.name()) {
            case "rule" -> {
                builder = BeanDefinitionBuilder.genericBeanDefinition(RuleFactoryBean.class);
                RuleBeanDefinitionParser.populate(node, builder, context);
            }
            case "validationRule" -> {
                builder = BeanDefinitionBuilder.genericBeanDefinition(ValidationRuleFactoryBean.class);
                ValidationRuleBeanDefinitionParser.populate(node, builder, context);
            }
            case "ruleset" -> {
                builder = BeanDefinitionBuilder.genericBeanDefinition(RuleSetFactoryBean.class);
                RuleSetBeanDefinitionParser.populate(node, builder, context);
            }
            case "decisionTable" -> {
                builder = BeanDefinitionBuilder.genericBeanDefinition(DecisionTableFactoryBean.class);
                DecisionTableBeanDefinitionParser.populate(node, builder, context);
            }
            case "ruleflow" -> {
                builder = BeanDefinitionBuilder.genericBeanDefinition(RuleFlowFactoryBean.class);
                RuleFlowBeanDefinitionParser.populate(node, builder, context);
            }
            default -> {
                builder = BeanDefinitionBuilder.genericBeanDefinition(PredefinedValidationRuleFactoryBean.class);
                PredefinedValidationRuleBeanDefinitionParser.populate(node, builder, context);
            }
        }

        AbstractBeanDefinition definition = builder.getBeanDefinition();
        context.stampSource(definition, node);
        String beanName = AbstractRuliiBeanDefinitionParser.resolveBeanName(node.attribute("name"), definition, context);
        registry.registerBeanDefinition(beanName, definition);
    }

    private DefinitionContext context(Resource resource, String location) {
        return new DefinitionContext() {
            @Override
            public void error(String message, RuliiNode node) {
                throw YamlTranslator.failure(resource, location, ((YamlNode) node).line(), message);
            }

            @Override
            public void stampSource(AbstractBeanDefinition definition, RuliiNode node) {
                definition.setResource(resource);
                definition.setSource(new RuleFileSource(resource, location, ((YamlNode) node).line()));
            }

            @Override
            public String generateBeanName(BeanDefinition definition) {
                return BeanDefinitionReaderUtils.generateBeanName(definition, registry);
            }

            @Override
            public BeanDefinitionRegistry registry() {
                return registry;
            }
        };
    }

    private static Node compose(Resource resource, String location) {
        try (Reader reader = new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)) {
            return new Yaml(new SafeConstructor(new LoaderOptions())).compose(reader);
        } catch (MarkedYAMLException e) {
            Mark mark = e.getProblemMark() != null ? e.getProblemMark() : e.getContextMark();
            throw YamlTranslator.failure(resource, location, mark != null ? mark.getLine() + 1 : 0,
                    "Not valid YAML: " + (e.getProblem() != null ? e.getProblem() : e.getMessage()) + ".");
        } catch (YAMLException e) {
            throw YamlTranslator.failure(resource, location, 0, "Not valid YAML: " + e.getMessage());
        } catch (IOException e) {
            throw new BeanDefinitionStoreException(location, "Cannot read the rule file [" + location + "]", e);
        }
    }

    private static String identity(Resource resource) {
        try {
            return resource.getURI().toString();
        } catch (IOException e) {
            return resource.getDescription();
        }
    }

    @Override
    public String toString() {
        return "YamlRuleReader{registry=" + registry.getClass().getSimpleName() + "}";
    }
}
