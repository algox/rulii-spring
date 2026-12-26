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

import org.rulii.model.SourceDefinition;
import org.rulii.model.UnrulyException;
import org.rulii.script.ScriptProcessorManager;
import org.rulii.spring.config.ScriptProcessorFactoryRegistration;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.BeanNameAware;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ResourceLoaderAware;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * An init script declared in a rule file: added to its language when the application context starts, before any
 * definition of a rule file is built ({@link ScriptInitOrder}). Init scripts are process-wide
 * ({@link ScriptProcessorManager#init(String, String)}): once added, every script of the language can call what they
 * define, whichever file it is in. When the context closes, every init script of the language is taken out
 * ({@link ScriptProcessorManager#clearInit(String)}), those of another context in the same JVM included. In a test suite
 * this happens when Spring closes one of its cached contexts ({@code @DirtiesContext}, a full cache): the rules of the
 * others then fail for want of the functions.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class ScriptInitBean implements InitializingBean, DisposableBean, BeanNameAware, BeanFactoryAware, ResourceLoaderAware {

    private String language;
    private ScriptExpression script;
    private String file;
    private String beanName;
    private BeanFactory beanFactory;
    private ResourceLoader resourceLoader = new DefaultResourceLoader();
    private boolean added;

    public ScriptInitBean() {
        super();
    }

    @Override
    public void afterPropertiesSet() {
        // A factory of the application's own replaces the language's stock one, init scripts and all: register it first.
        if (beanFactory != null) beanFactory.getBeanProvider(ScriptProcessorFactoryRegistration.class).getIfAvailable();

        SourceDefinition source = BeanSources.sourceOf(beanFactory, beanName);
        String declaredAt = source != null ? source.getFileName() + (source.getLineNumber() != null ? ":" + source.getLineNumber() : "") : null;
        String text = file != null ? read(declaredAt) : script.getExpression();

        try {
            ScriptProcessorManager.getInstance().init(language, text);
        } catch (RuntimeException e) {
            // Not only an UnrulyException: a placeholder that cannot be resolved is an IllegalArgumentException.
            throw failure("does not work: " + e.getMessage(), declaredAt, e);
        }

        added = true;
    }

    @Override
    public void destroy() {
        if (added) ScriptProcessorManager.getInstance().clearInit(language);
        added = false;
    }

    private String read(String declaredAt) {
        if (!RuleFiles.isFile(file)) throw failure("is read from a file, a path relative to this file, classpath: or file:", declaredAt, null);

        String result;

        try {
            Resource resource = RuleFiles.resolve(file, BeanSources.resourceOf(beanFactory, beanName), resourceLoader);
            if (!resource.exists()) throw failure("does not exist", declaredAt, null);

            try (InputStream in = resource.getInputStream()) {
                result = StreamUtils.copyToString(in, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw failure("cannot be read", declaredAt, e);
        }

        if (!StringUtils.hasText(result)) throw failure("is empty", declaredAt, null);
        return result;
    }

    private UnrulyException failure(String problem, String declaredAt, Exception cause) {
        return new UnrulyException("The init script" + (file != null ? " [" + file + "]" : "") + " of language [" + language
                + "] " + problem + (declaredAt != null ? " [" + declaredAt + "]" : ""), cause);
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    /** The init script; null when it is read from a file. */
    public void setScript(ScriptExpression script) {
        this.script = script;
    }

    /** The file to read the init script from; null when its text is given. */
    public void setFile(String file) {
        this.file = file;
    }

    @Override
    public void setBeanName(String beanName) {
        this.beanName = beanName;
    }

    @Override
    public void setBeanFactory(BeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    @Override
    public void setResourceLoader(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
    }
}
