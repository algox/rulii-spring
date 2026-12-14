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

import org.springframework.core.io.Resource;
import org.springframework.util.Assert;

/**
 * Where a definition read from a YAML or JSON rule file was declared: the file and the line. The
 * counterpart of {@link XmlSource} for XML; the rule's {@code SourceDefinition} is built from it.
 *
 * @param resource the file; may be null.
 * @param location the label the file is known by, e.g. {@code classpath:rules/orders.yaml}.
 * @param line     the 1-based line; null when unknown.
 * @author Max Arulananthan
 * @since 2.4
 */
public record RuleFileSource(Resource resource, String location, Integer line) {

    public RuleFileSource {
        Assert.hasText(location, "location cannot be empty/null.");
    }

    /**
     * @return {@code location:line}, or the location alone when the line is unknown.
     */
    public String describe() {
        return line != null ? location + ":" + line : location;
    }

    @Override
    public String toString() {
        return "RuleFileSource{" + describe() + "}";
    }
}
