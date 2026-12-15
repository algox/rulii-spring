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
package org.rulii.spring.test.decisiontable;

import java.math.BigDecimal;

/**
 * An order, read by the decision table tests' input scripts ({@code #ctx.order.tier}).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class Order {

    private final String tier;
    private final BigDecimal total;

    public Order(String tier, BigDecimal total) {
        super();
        this.tier = tier;
        this.total = total;
    }

    public String getTier() {
        return tier;
    }

    public BigDecimal getTotal() {
        return total;
    }
}
