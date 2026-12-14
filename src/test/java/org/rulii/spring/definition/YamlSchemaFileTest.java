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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The shipped {@code rulii-spring.schema.json} is what {@link YamlSchemaGenerator} writes from
 * {@link YamlSpec}: a change to the reader's specification that is not carried into the schema fails
 * here.
 *
 * <p>To refresh the file after changing {@code YamlSpec} or the XSD, run this test with
 * {@code -Drulii.schema.write=true}, or copy the fresh one this test leaves in {@code target/}.</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class YamlSchemaFileTest {

    private static final Path SOURCE = Path.of("src/main/resources" + YamlSchemaGenerator.SCHEMA_RESOURCE);
    private static final Path FRESH = Path.of("target/rulii-spring.schema.json");

    YamlSchemaFileTest() {
        super();
    }

    @Test
    void theShippedSchemaIsTheGeneratedOne() throws IOException {
        String generated = YamlSchemaGenerator.generate();

        if (Boolean.getBoolean("rulii.schema.write")) {
            Files.createDirectories(SOURCE.getParent());
            Files.writeString(SOURCE, generated, StandardCharsets.UTF_8);
            return;
        }

        String shipped;
        try (InputStream in = YamlSchemaFileTest.class.getResourceAsStream(YamlSchemaGenerator.SCHEMA_RESOURCE)) {
            assertNotNull(in, YamlSchemaGenerator.SCHEMA_RESOURCE + " is missing; run this test with -Drulii.schema.write=true");
            shipped = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        if (!normalize(shipped).equals(normalize(generated))) {
            Files.createDirectories(FRESH.getParent());
            Files.writeString(FRESH, generated, StandardCharsets.UTF_8);
            fail("rulii-spring.schema.json is out of date with YamlSpec or the XSD. Copy " + FRESH.toAbsolutePath()
                    + " over " + SOURCE + ", or run this test with -Drulii.schema.write=true.");
        }
    }

    /** Line endings as checked out. */
    private static String normalize(String text) {
        return text.replace("\r\n", "\n");
    }
}
