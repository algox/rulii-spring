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
package org.rulii.spring.fixture.validator.orders;

import jakarta.validation.constraints.Min;
import org.rulii.annotation.Param;
import org.rulii.validation.beans.BeanValidationResult;
import org.rulii.validation.beans.Bind;
import org.rulii.validation.beans.Validate;
import org.rulii.validation.beans.ValidationService;

/** Found by the scan, its rule being a bean of the same scan. */
@ValidationService
public interface OrderValidator {

    @Validate("withinLimit") @Bind(name = "limit", value = "500", type = Integer.class)
    void canPlace(@Param("total") Integer total);

    BeanValidationResult<?> check(@Min(1) int quantity);
}
