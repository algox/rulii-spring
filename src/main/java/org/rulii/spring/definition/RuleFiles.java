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

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * Finds the files a rule file names: its {@code imports} and the rows file of a decision table. What a path means
 * depends on how it is written, not on the system it is read on.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class RuleFiles {

    private static final Pattern DRIVE = Pattern.compile("^[a-zA-Z]:[/\\\\].*");

    private RuleFiles() {
        super();
    }

    /**
     * Whether a path is absolute as written, on any system: {@code /data/x.csv}, {@code C:\data\x.csv}.
     *
     * @param path the path; never null.
     * @return true when absolute.
     */
    static boolean isAbsolute(String path) {
        return path.startsWith("/") || path.startsWith("\\") || DRIVE.matcher(path).matches();
    }

    /**
     * Whether a path names a file: absolute, relative, {@code classpath:} or {@code file:}. Anything else with a scheme
     * does not.
     *
     * @param path the path; never null.
     * @return true for a file.
     */
    static boolean isFile(String path) {
        return !path.contains(":") || isAbsolute(path) || path.startsWith("classpath:") || path.startsWith("file:");
    }

    /**
     * The file a rule file names: an absolute path, a location with a prefix ({@code classpath:}, {@code file:}), or a
     * path relative to the file naming it.
     *
     * @param path   the path as written.
     * @param from   the file naming it; null when unknown, and the path is then the resource loader's.
     * @param loader resolves a location with a prefix.
     * @return the file, which may not exist.
     * @throws IOException when a relative path is named by something that has no folder.
     */
    static Resource resolve(String path, Resource from, ResourceLoader loader) throws IOException {
        if (isAbsolute(path)) return new FileSystemResource(path);
        if (path.contains(":") || from == null) return loader.getResource(path);
        return from.createRelative(path);
    }
}
