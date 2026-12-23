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

import org.rulii.annotation.Given;
import org.rulii.annotation.Otherwise;
import org.rulii.annotation.Rule;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.Severity;

/** The rule {@link OrderValidator} names. */
@Rule(name = "withinLimit")
public class WithinLimitRule {

    public WithinLimitRule() {
        super();
    }

    @Given
    public boolean isWithinLimit(Integer total, Integer limit) {
        return total <= limit;
    }

    @Otherwise
    public void report(RuleViolations violations, Integer limit) {
        violations.add("withinLimit", "over", Severity.ERROR, "over " + limit);
    }
}
