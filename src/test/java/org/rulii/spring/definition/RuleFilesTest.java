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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.DecisionTableException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A file named in a rule file is found the same way whether it is an import or a decision table's rows, and on
 * every system.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class RuleFilesTest {

    @TempDir
    private Path folder;

    RuleFilesTest() {
        super();
    }

    private static String table(String file) {
        return "decisionTables:\n  - name: T\n    inputs: [ { name: a, type: java.lang.Integer } ]\n"
                + "    outputs: [ { name: b, type: java.lang.Integer } ]\n    rows: { file: '" + file + "' }\n";
    }

    /** Reads a rule file in a folder below the files it names, both as an import and as rows. */
    private void bothFind(String prefix) throws IOException {
        Files.writeString(folder.resolve("rows.csv"), "a,b\n1,2\n");
        Files.writeString(folder.resolve("imported.yaml"), "rules:\n  - { name: Imported, given: \"true\" }\n");
        Path declaring = Files.createDirectories(folder.resolve("sub")).resolve("main.yaml");
        Files.writeString(declaring, "imports: ['" + prefix + "/imported.yaml']\n" + table(prefix + "/rows.csv"));
        try (GenericApplicationContext context = load(new FileSystemResource(declaring))) {
            assertTrue(context.containsBean("Imported"), "the import " + prefix);
            assertEquals(1, context.getBean("T", DecisionTable.class).getRules().size(), "the rows " + prefix);
        }
    }

    private static GenericApplicationContext load(Resource resource) {
        GenericApplicationContext context = new GenericApplicationContext();
        new YamlRuleReader(context).loadDefinitions(resource);
        context.refresh();
        return context;
    }

    private static String rowsFailure(String file) {
        Resource inline = new ByteArrayResource(table(file).getBytes(StandardCharsets.UTF_8), "inline");
        BeanCreationException e = assertThrows(BeanCreationException.class, () -> load(inline));
        return assertInstanceOf(DecisionTableException.class, e.getCause()).getMessage();
    }

    @Test
    void absoluteIsHowAPathIsWritten() {
        for (String path : new String[]{"/data/x.csv", "\\data\\x.csv", "C:\\data\\x.csv", "c:/data/x.csv"}) {
            assertTrue(RuleFiles.isAbsolute(path), path);
        }
        for (String path : new String[]{"x.csv", "../x.csv", "data/x.csv", "classpath:x.csv", "file:/x.csv", "classpath*:x.csv", "C:x.csv"}) {
            assertFalse(RuleFiles.isAbsolute(path), path);
        }
    }

    @Test
    void aRelativePathIsFound() throws IOException {
        bothFind("..");
    }

    @Test
    void aFileLocationIsFound() throws IOException {
        bothFind("file:" + folder.toString().replace('\\', '/'));
    }

    @Test
    void aPathFromTheRootIsFound() throws IOException {
        Path root = folder.toAbsolutePath().getRoot();
        assumeTrue(root.equals(Path.of("").toAbsolutePath().getRoot()), "the temporary folder is on another drive");
        bothFind("/" + root.relativize(folder.toAbsolutePath()).toString().replace('\\', '/'));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aPathWithADriveIsFound() throws IOException {
        bothFind(folder.toAbsolutePath().toString());
    }

    @Test
    void aRowsPatternIsRefusedAsAnyOtherLocation() {
        String message = rowsFailure("classpath*:rows.csv");
        assertTrue(message.startsWith("Decision table [T]: rows are read from a file") && message.contains("not from [classpath*:rows.csv]"), message);
    }

    @Test
    void aRowsFileNamedByAFileWithNoFolderNamesTheTable() {
        assertEquals("Decision table [T]: cannot read the rows file [rows.csv] [Byte array resource [inline]:2].", rowsFailure("rows.csv"));
    }
}
