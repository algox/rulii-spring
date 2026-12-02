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
package org.rulii.spring.test.xml;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.rulii.context.RuleContext;
import org.rulii.context.RuleContextOptions;
import org.rulii.registry.RuleRegistry;
import org.rulii.spring.annotation.RuleScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The failure path of a flow-level {@code <r:on-exception>} (the handler declared directly under
 * {@code <r:ruleflow>}). From rulii 2.3.0 the handler recovers the failed step and the flow continues with
 * the next top-level step; a failure inside a container abandons the rest of that container; {@code <r:exit/>}
 * in the handler stops the flow.
 *
 * @author Max Arulananthan
 * @since 2.3
 */
@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = RuleFlowXmlHandlerTest.Config.class)
class RuleFlowXmlHandlerTest {

    // Plain @Configuration (not @SpringBootConfiguration) so other tests in this package
    // using default configuration resolution do not pick this class up.
    @Configuration
    @EnableAutoConfiguration
    @RuleScan(xmlLocations = "classpath:rules/ruleflow-handler/")
    static class Config {}

    @Autowired
    private RuleRegistry ruleRegistry;

    @Autowired
    private RuleContextOptions options;

    /**
     * A flow's own bindings go with its scope, so what the tests observe is bound here first and the flow
     * writes through to it.
     */
    private RuleContext run(String flowName) {
        RuleContext ctx = RuleContext.builder().with(options).build();
        ctx.getBindings().bind("handled", false);
        ctx.getBindings().bind("after", false);
        ctx.getBindings().bind("inner", false);
        ruleRegistry.getRuleFlow(flowName).run(ctx);
        return ctx;
    }

    @Test
    void handlerRecoversTheStepAndTheFlowContinues() {
        RuleContext ctx = run("HandlerContinueFlow");

        assertEquals(Boolean.TRUE, ctx.getBindings().getValue("handled"), "the flow-level handler must run");
        assertEquals(Boolean.TRUE, ctx.getBindings().getValue("after"), "the step after the failed one must run");
    }

    @Test
    void exitInTheHandlerStopsTheFlow() {
        RuleContext ctx = run("HandlerExitFlow");

        assertEquals(Boolean.TRUE, ctx.getBindings().getValue("handled"), "the flow-level handler must run");
        assertEquals(Boolean.FALSE, ctx.getBindings().getValue("after"), "exit in the handler must stop the flow");
    }

    @Test
    void failureInsideAContainerAbandonsTheContainerOnly() {
        RuleContext ctx = run("HandlerContainerFlow");

        assertEquals(Boolean.TRUE, ctx.getBindings().getValue("handled"), "the flow-level handler must run");
        assertEquals(Boolean.FALSE, ctx.getBindings().getValue("inner"), "the rest of the scope must be abandoned");
        assertEquals(Boolean.TRUE, ctx.getBindings().getValue("after"), "the flow must resume after the scope");
    }
}
