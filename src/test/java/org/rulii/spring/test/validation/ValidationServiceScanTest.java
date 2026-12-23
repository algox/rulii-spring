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
package org.rulii.spring.test.validation;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.rulii.model.UnrulyException;
import org.rulii.spring.annotation.RuleScan;
import org.rulii.spring.fixture.validator.orders.OrderValidator;
import org.rulii.spring.fixture.validator.orders.OrdersApplication;
import org.rulii.spring.fixture.validator.orders.ProfiledValidator;
import org.rulii.spring.fixture.validator.orders.UnmarkedValidator;
import org.rulii.validation.beans.BeanValidator;
import org.rulii.validation.beans.model.IllegalExecutableConstraintException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code @ValidationService} interfaces found by the scan for rules are beans, created by the application's
 * {@link BeanValidator}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class ValidationServiceScanTest {

    private static final String FIXTURES = "org.rulii.spring.fixture.validator.";

    // The package twice: found again, registered once.
    @Configuration
    @EnableAutoConfiguration
    @RuleScan(scanBasePackages = {FIXTURES + "orders", FIXTURES + "orders"})
    static class Scanned {}

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(scanBasePackages = FIXTURES + "refused")
    static class Refused {}

    @Configuration
    @EnableAutoConfiguration
    @RuleScan(scanBasePackages = {FIXTURES + "orders", FIXTURES + "duplicate"})
    static class Duplicate {}

    /** Injected by type, as an application would. */
    record OrderService(OrderValidator validator) {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner();

    ValidationServiceScanTest() {
        super();
    }

    private static Throwable root(Throwable failure) {
        assertNotNull(failure, "start-up should fail");
        Throwable result = failure;
        while (result.getCause() != null) result = result.getCause();
        return result;
    }

    private static void assertValidates(ApplicationContext context) {
        assertArrayEquals(new String[] {"orderValidator"}, context.getBeanNamesForType(OrderValidator.class));
        OrderValidator validator = context.getBean(OrderService.class).validator();
        validator.canPlace(500);
        assertTrue(assertThrows(ConstraintViolationException.class, () -> validator.canPlace(501)).getMessage().contains("over 500"));
        assertEquals(1, validator.check(0).size());
    }

    @Test
    void anInterfaceFoundByRuleScanIsABean() {
        runner.withUserConfiguration(Scanned.class).withBean(OrderService.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertValidates(context);
            assertEquals(0, context.getBeanNamesForType(ProfiledValidator.class).length);
            assertEquals(0, context.getBeanNamesForType(UnmarkedValidator.class).length);
        });
    }

    @Test
    void anInterfaceOfTheApplicationsPackageIsABeanWithoutRuleScan() {
        runner.withUserConfiguration(OrdersApplication.class).withBean(OrderService.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertValidates(context);
        });
    }

    @Test
    void aProfileOnTheInterfaceIsHonoured() {
        runner.withUserConfiguration(Scanned.class).withPropertyValues("spring.profiles.active=audit").run(context ->
                assertEquals(1, context.getBeanNamesForType(ProfiledValidator.class).length));
    }

    @Test
    void aMethodThatCannotDoWhatItSaysFailsStartUp() {
        runner.withUserConfiguration(Refused.class).run(context ->
                assertInstanceOf(IllegalExecutableConstraintException.class, root(context.getStartupFailure())));
    }

    @Test
    void twoInterfacesOfOneNameFailStartUp() {
        runner.withUserConfiguration(Duplicate.class).run(context -> {
            Throwable failure = assertInstanceOf(UnrulyException.class, root(context.getStartupFailure()));
            assertTrue(failure.getMessage().contains("Duplicate bean name [orderValidator]"), failure.getMessage());
        });
    }

    @Test
    void withRuliisValidationTurnedOffStartUpFails() {
        runner.withUserConfiguration(Scanned.class).withPropertyValues("rulii.validation.enabled=false").run(context -> {
            Throwable failure = assertInstanceOf(NoSuchBeanDefinitionException.class, root(context.getStartupFailure()));
            assertTrue(failure.getMessage().contains(BeanValidator.class.getName()), failure.getMessage());
        });
    }

    @Test
    void withoutTheLibraryRulesAreStillScanned() {
        runner.withClassLoader(new FilteredClassLoader("org.rulii.validation.beans")).withUserConfiguration(Scanned.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertTrue(context.containsBean("withinLimit"));
            assertTrue(!context.containsBean("orderValidator"));
        });
    }
}
