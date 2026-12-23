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

import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.DecisionTableBuilder;
import org.rulii.decisiontable.DecisionTableException;
import org.rulii.decisiontable.HitPolicy;
import org.rulii.decisiontable.InputColumn;
import org.rulii.decisiontable.NoMatchPolicy;
import org.rulii.decisiontable.OutputColumn;
import org.rulii.model.SourceDefinition;
import org.rulii.script.ScriptProcessorManager;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.BeanNameAware;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.context.ResourceLoaderAware;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Spring {@link FactoryBean} that builds a {@link DecisionTable} from a {@code <rulii:decisionTable>} element or a
 * {@code decisionTables} entry of a YAML or JSON rule file.
 *
 * <p>The rows are the text of {@code <rows>}, or a file it names: a path relative to the file declaring the table,
 * {@code classpath:} or {@code file:}, read once as UTF-8 (a name ending in {@code .csv} is read as CSV, any other
 * as a pipe grid). Other locations, URLs among them, are refused: a table is read when the application starts.
 * Literal cells and output defaults go through the scripts' text resolver
 * ({@link ScriptProcessorManager#resolveScriptText}), so {@code ${key:default}} placeholders resolve in them as
 * they do in scripts, and not at all when script placeholders are switched off.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class DecisionTableFactoryBean implements FactoryBean<DecisionTable>, InitializingBean, BeanNameAware,
        BeanFactoryAware, ResourceLoaderAware {

    /** A location with a scheme of two letters or more ({@code https:}); one letter is a Windows drive. */

    private String name;
    private String description;
    private String category;
    private List<String> tags = new ArrayList<>();
    private String defaultLanguage;
    private String language;
    private String hitPolicy = "FIRST";
    private String noMatch = "EMPTY";
    private List<RuleSetFactoryBean.InputParameterDefinition> params = new ArrayList<>();
    private ScriptExpression preCondition;
    private ScriptExpression initializer;
    private ScriptExpression finalizer;
    private ScriptExpression errorHandler;
    private List<InputDefinition> inputs = new ArrayList<>();
    private List<OutputDefinition> outputs = new ArrayList<>();
    private RowsDefinition rows;

    private DecisionTable table;
    private String beanName;
    private BeanFactory beanFactory;
    private ResourceLoader resourceLoader = new DefaultResourceLoader();

    public DecisionTableFactoryBean() {
        super();
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void afterPropertiesSet() throws Exception {
        SourceDefinition source = BeanSources.sourceOf(beanFactory, beanName);
        String declaredAt = source == null ? null
                : source.getLineNumber() != null ? source.getFileName() + ":" + source.getLineNumber() : source.getFileName();

        DecisionTableBuilder builder = DecisionTable.builder().with(name);
        if (description != null && !description.isBlank()) builder.description(description);
        builder.category(category);
        builder.tags(tags);
        String tableLanguage = language != null ? language : defaultLanguage;
        if (tableLanguage != null) builder.language(tableLanguage);
        builder.hitPolicy(HitPolicy.valueOf(hitPolicy));
        builder.noMatch(NoMatchPolicy.valueOf(noMatch));

        for (RuleSetFactoryBean.InputParameterDefinition param : params) {
            Class type = loadClass(param.getType(), "param [" + param.getName() + "]");
            if (param.getDefaultValueExpression() != null) {
                builder.param(param.getName(), type, param.getDefaultValueExpression().toFunction(defaultLanguage), param.getDescription());
            } else {
                builder.param(param.getName(), type, param.isRequired(), param.getDescription());
            }
        }
        if (preCondition != null) builder.preCondition(preCondition.toCondition(defaultLanguage));
        if (initializer != null) builder.initializer(initializer.toAction(defaultLanguage));
        if (finalizer != null) builder.finalizer(finalizer.toAction(defaultLanguage));
        if (errorHandler != null) builder.errorHandler(errorHandler.toFunction(defaultLanguage));

        for (InputDefinition input : inputs) {
            InputColumn column = InputColumn.of(input.name(), loadClass(input.type(), "input [" + input.name() + "]"));
            if (input.binding() != null) column = column.binding(input.binding());
            if (input.expr() != null) column = column.expr(input.expr());
            if (input.language() != null) column = column.language(input.language());
            if (!input.allowedValues().isEmpty()) column = column.allowedValues(input.allowedValues().toArray(String[]::new));
            builder.input(column);
        }
        for (OutputDefinition output : outputs) {
            OutputColumn column = OutputColumn.of(output.name(), loadClass(output.type(), "output [" + output.name() + "]"));
            if (output.defaultValue() != null) column = column.defaultValue(output.defaultValue());
            if (output.language() != null) column = column.language(output.language());
            if (!output.allowedValues().isEmpty()) column = column.allowedValues(output.allowedValues().toArray(String[]::new));
            builder.output(column);
        }

        builder.cellResolver(ScriptProcessorManager.getInstance()::resolveScriptText);
        // Without the line the rows start on (plain Spring loading), a line number is one of the rows text, not of the file.
        boolean lineKnown = rows == null || rows.text() == null || rows.line() > 0;
        if (rows != null && rows.text() != null) {
            if (lineKnown) builder.rows(rows.text(), source != null ? source.getFileName() : null, rows.line());
            else builder.rows(rows.text());
        } else if (rows != null && rows.file() != null) {
            String label = rowsLabel(rows.file(), source);
            Resource resource = rowsResource(rows.file(), label, declaredAt);
            if (!resource.exists()) {
                throw new DecisionTableException("Decision table [" + name + "]: no rows file at [" + label + "]"
                        + where(declaredAt) + ".");
            }
            try {
                builder.rows(new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8), label);
            } catch (IOException e) {
                throw unreadable(label, declaredAt, e);
            } catch (DecisionTableException e) {
                throw new DecisionTableException(e.getMessage() + where(declaredAt), e);
            }
        }

        if (source != null) builder.source(source);
        try {
            table = builder.build();
        } catch (DecisionTableException e) {
            boolean lineOfRows = !lineKnown && e.getMessage().contains("[line ");
            throw new DecisionTableException(e.getMessage() + (lineOfRows
                    ? " [" + (declaredAt != null ? declaredAt + ", " : "") + "lines counted from the start of its rows]"
                    : where(declaredAt)), e);
        }
    }

    /**
     * The rows file: relative to the file declaring the table, or {@code classpath:}, {@code file:}, or an absolute
     * path. Anything else with a scheme is refused.
     */
    private Resource rowsResource(String file, String label, String declaredAt) {
        if (file.contains(":") && !RuleFiles.isAbsolute(file) && !file.startsWith("classpath:") && !file.startsWith("file:")) {
            throw new DecisionTableException("Decision table [" + name + "]: rows are read from a file, a path relative "
                    + "to this file, classpath: or file:, not from [" + file + "]" + where(declaredAt) + ".");
        }
        try {
            return RuleFiles.resolve(file, declaringResource(), resourceLoader);
        } catch (IOException e) {
            throw unreadable(label, declaredAt, e);
        }
    }

    private DecisionTableException unreadable(String label, String declaredAt, IOException cause) {
        return new DecisionTableException("Decision table [" + name + "]: cannot read the rows file [" + label + "]"
                + where(declaredAt) + ".", cause);
    }

    /**
     * The name the rows file is known by: as written in the rule file, relative to the declaring file's label, so it
     * is the same on every machine (a folder scan resolves to absolute file or jar URLs) and ends in the file's name,
     * which tells CSV from a pipe grid.
     */
    private static String rowsLabel(String file, SourceDefinition source) {
        if (file.startsWith("classpath:") || file.startsWith("file:") || RuleFiles.isAbsolute(file)
                || source == null || source.getFileName() == null) return file;
        return StringUtils.cleanPath(StringUtils.applyRelativePath(source.getFileName(), file));
    }

    private Resource declaringResource() {
        if (beanName == null || !(beanFactory instanceof ConfigurableListableBeanFactory factory)
                || !factory.containsBeanDefinition(beanName)) return null;
        return factory.getBeanDefinition(beanName) instanceof AbstractBeanDefinition definition ? definition.getResource() : null;
    }

    private static String where(String declaredAt) {
        return declaredAt != null ? " [" + declaredAt + "]" : "";
    }

    private Class<?> loadClass(String className, String where) {
        try {
            return ClassUtils.forName(className, Thread.currentThread().getContextClassLoader());
        } catch (ClassNotFoundException e) {
            throw new DecisionTableException("Decision table [" + name + "] " + where + ": cannot load the class ["
                    + className + "].", e);
        }
    }

    @Override
    public DecisionTable getObject() {
        return table;
    }

    @Override
    public Class<?> getObjectType() {
        return DecisionTable.class;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public void setTags(List<String> tags) {
        this.tags = tags != null ? tags : new ArrayList<>();
    }

    public void setDefaultLanguage(String defaultLanguage) {
        this.defaultLanguage = defaultLanguage;
    }

    /** The language of the table's script cells and input expressions, when it differs from the file's. */
    public void setLanguage(String language) {
        this.language = language;
    }

    public void setHitPolicy(String hitPolicy) {
        this.hitPolicy = hitPolicy;
    }

    public void setNoMatch(String noMatch) {
        this.noMatch = noMatch;
    }

    public void setParams(List<RuleSetFactoryBean.InputParameterDefinition> params) {
        this.params = params != null ? params : new ArrayList<>();
    }

    public void setPreCondition(ScriptExpression preCondition) {
        this.preCondition = preCondition;
    }

    public void setInitializer(ScriptExpression initializer) {
        this.initializer = initializer;
    }

    public void setFinalizer(ScriptExpression finalizer) {
        this.finalizer = finalizer;
    }

    public void setErrorHandler(ScriptExpression errorHandler) {
        this.errorHandler = errorHandler;
    }

    public void setInputs(List<InputDefinition> inputs) {
        this.inputs = inputs != null ? inputs : new ArrayList<>();
    }

    public void setOutputs(List<OutputDefinition> outputs) {
        this.outputs = outputs != null ? outputs : new ArrayList<>();
    }

    public void setRows(RowsDefinition rows) {
        this.rows = rows;
    }

    @Override
    public void setBeanName(String beanName) {
        this.beanName = beanName;
    }

    @Override
    public void setBeanFactory(BeanFactory beanFactory) throws BeansException {
        this.beanFactory = beanFactory;
    }

    @Override
    public void setResourceLoader(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
    }

    /**
     * An input column as declared.
     *
     * @param name          the column's name.
     * @param type          the fully-qualified class name of its type.
     * @param binding       the binding it reads, when not the one of its own name; may be null.
     * @param expr          the script it reads its value with; may be null.
     * @param language      the script's language; may be null.
     * @param allowedValues the values its cells and inputs may take; empty for any.
     */
    public record InputDefinition(String name, String type, String binding, String expr, String language,
                                  List<String> allowedValues) { }

    /**
     * An output column as declared.
     *
     * @param name          the column's name.
     * @param type          the fully-qualified class name of its type.
     * @param defaultValue  the value given when no row matches, as text or {@code = script}; null for none.
     * @param language      the language of its script cells; may be null.
     * @param allowedValues the values it may take; empty for any.
     */
    public record OutputDefinition(String name, String type, String defaultValue, String language,
                                   List<String> allowedValues) { }

    /**
     * The rows: their text, with the line it starts on in the declaring file, or the file to read them from.
     *
     * @param text the rows as a pipe grid; null when read from a file.
     * @param line the line the text starts on; 0 when unknown.
     * @param file the file to read; null when the text is given.
     */
    public record RowsDefinition(String text, int line, String file) { }
}
