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
package org.rulii.spring.test.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.model.UnrulyException;
import org.rulii.script.Script;
import org.rulii.script.ScriptProcessorManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for init scripts of Spring Expression Language: classes whose static methods expressions call by name.
 *
 * @author Max Arulananthan
 */
public class SpelInitTest {

    public static class Prices {
        public static double round2(double value) { return Math.round(value * 100) / 100.0; }
        public static int count(Object... values) { return values.length; }
        public String notStatic() { return "x"; }
    }

    public static class SameName {
        public static double round2(double value) { return -1; }
    }

    public static class Overloaded {
        public static int size(String value) { return value.length(); }
        public static int size(Object[] value) { return value.length; }
    }

    public static class Reserved {
        public static int ctx() { return 1; }
    }

    public static class NothingStatic {
        public double half(double value) { return value / 2; }
        static double hidden(double value) { return value; }
    }

    private static final String PRICES = "T(" + SpelInitTest.class.getName() + "$Prices)";

    private final ScriptProcessorManager manager = ScriptProcessorManager.getInstance();

    public SpelInitTest() {
        super();
    }

    @AfterEach
    public void clearInits() {
        manager.clearInit("el");
    }

    private static RuleContext context() {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("v", 1.23456);
        return RuleContext.builder().build(bindings);
    }

    private static Object run(String script) {
        return Script.builder().with("el", script).returnType(Object.class).build().run(context());
    }

    @Test
    public void staticMethodsAreCallableByName() {
        RuleContext context = context();
        Script<Object> script = Script.builder().with("el", "#round2(v)").returnType(Object.class).build();
        assertThrows(UnrulyException.class, () -> script.run(context));
        manager.init("el", PRICES);
        assertEquals(1.23, script.run(context));
        assertEquals(1.23, run("#round2(#ctx.v)"));
        assertEquals(3, run("#count(1, 2, 3)"));
        assertThrows(UnrulyException.class, () -> run("#notStatic()"));
    }

    @Test
    public void clearInitTakesOutAll() {
        manager.init("el", PRICES);
        manager.init("el", PRICES);
        assertEquals(1.23, run("#round2(v)"));
        manager.clearInit("el");
        assertThrows(UnrulyException.class, () -> run("#round2(v)"));
    }

    @Test
    public void whatDoesNotWorkIsRefusedAndChangesNothing() {
        manager.init("el", PRICES);
        assertThrows(UnrulyException.class, () -> manager.init("el", "T(com.acme.Nope)"));
        assertThrows(UnrulyException.class, () -> manager.init("el", "1 + 1"));

        for (String name : new String[] {"SameName", "Reserved"}) {
            UnrulyException e = assertThrows(UnrulyException.class, () -> manager.init("el", PRICES.replace("Prices", name)));
            assertTrue(e.getMessage().contains("already taken"), e.getMessage());
        }

        UnrulyException e = assertThrows(UnrulyException.class, () -> manager.init("el", PRICES.replace("Prices", "Overloaded")));
        assertTrue(e.getMessage().contains("[#size]") && e.getMessage().contains("is overloaded"), e.getMessage());

        assertEquals(1.23, run("#round2(v)"));
        assertThrows(UnrulyException.class, () -> run("#size('x')"));
    }

    @Test
    public void classWithoutPublicStaticMethodsIsRefused() {
        manager.init("el", PRICES);
        UnrulyException e = assertThrows(UnrulyException.class, () -> manager.init("el", PRICES.replace("Prices", "NothingStatic")));
        assertTrue(e.getMessage().contains("has no public static method"), e.getMessage());
        assertEquals(1.23, run("#round2(v)"));
    }
}
