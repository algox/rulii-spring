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
package org.rulii.spring.metrics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The meters of one kind by the name of what they measure, up to a number of names; the names after that share the
 * meters of {@code other}. By name and not by object, so that a rule built anew for every request is one entry.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class NamedMeters<M> {

    static final String OTHER = "other";

    private static final Logger LOGGER = LoggerFactory.getLogger(NamedMeters.class);

    private final String meter;
    private final int maxNames;
    private final Function<String, M> factory;
    private final Map<String, M> meters = new ConcurrentHashMap<>();
    /** The meters of the names there was no room for; null until there is one. */
    private volatile M other;

    NamedMeters(String meter, int maxNames, Function<String, M> factory) {
        super();
        this.meter = meter;
        this.maxNames = maxNames;
        this.factory = factory;
    }

    M get(String name) {
        M result = meters.get(name);
        if (result != null) return result;
        return other != null ? other : add(name);
    }

    private synchronized M add(String name) {
        M result = meters.get(name);
        if (result != null) return result;

        if (meters.size() < maxNames) {
            result = factory.apply(name);
            meters.put(name, result);
            return result;
        }

        if (other == null) {
            LOGGER.warn("There are more than {} names for the meter [{}]. [{}] and further ones are counted together as [{}]. "
                    + "See maxNames (rulii.metrics.maxNames).", maxNames, meter, name, OTHER);
            other = factory.apply(OTHER);
        }
        return other;
    }
}
