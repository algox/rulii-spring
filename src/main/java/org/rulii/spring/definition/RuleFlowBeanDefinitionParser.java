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

import org.rulii.spring.definition.RuleFlowCommandDefinition.Apply;
import org.rulii.spring.definition.RuleFlowCommandDefinition.AsyncRun;
import org.rulii.spring.definition.RuleFlowCommandDefinition.Await;
import org.rulii.spring.definition.RuleFlowCommandDefinition.Bind;
import org.rulii.spring.definition.RuleFlowCommandDefinition.Custom;
import org.rulii.spring.definition.RuleFlowCommandDefinition.Execute;
import org.rulii.spring.definition.RuleFlowCommandDefinition.Exit;
import org.rulii.spring.definition.RuleFlowCommandDefinition.ForEach;
import org.rulii.spring.definition.RuleFlowCommandDefinition.Handler;
import org.rulii.spring.definition.RuleFlowCommandDefinition.Run;
import org.rulii.spring.definition.RuleFlowCommandDefinition.Scope;
import org.rulii.spring.definition.RuleFlowCommandDefinition.ThenRun;
import org.rulii.spring.definition.RuleFlowCommandDefinition.When;
import org.rulii.spring.definition.RuleFlowCommandDefinition.WithParam;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.xml.ParserContext;
import org.springframework.util.StringUtils;
import org.w3c.dom.Element;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Parses a {@code <rulii:ruleflow>} element and registers a {@link RuleFlowFactoryBean}
 * bean definition whose name equals the element's {@code name} attribute.
 *
 * <p>The flow's command elements (including arbitrarily nested container bodies) are
 * parsed by a single recursive routine into a {@link RuleFlowCommandDefinition} tree;
 * the factory bean drives {@code RuleFlow.builder()} from that tree at bean creation.
 *
 * @author Max Arulananthan
 * @since 2.0
 */
class RuleFlowBeanDefinitionParser extends AbstractRuliiBeanDefinitionParser {

    /** Direct children of <ruleflow> that are flow-level configuration, not commands. */
    private static final Set<String> FLOW_LEVEL_ELEMENTS =
            Set.of("context", "param", "on-exception", "finalizer", "returning");

    RuleFlowBeanDefinitionParser() {
        super();
    }

    @Override
    protected Class<?> getBeanClass(Element element) {
        return RuleFlowFactoryBean.class;
    }

    @Override
    protected void doParse(Element element, ParserContext parserContext, BeanDefinitionBuilder builder) {
        populate(new DomNode(element), builder, DefinitionContext.of(parserContext));
    }

    static void populate(RuliiNode element, BeanDefinitionBuilder builder, DefinitionContext context) {

        builder.addPropertyValue("name", element.attribute("name"));
        builder.addPropertyValue("description", element.attribute("description"));
        builder.addPropertyValue("category", RuliiNamespaceHandler.getCategory(element));
        builder.addPropertyValue("tags", RuliiNamespaceHandler.getTags(element));
        builder.addPropertyValue("defaultLanguage", RuliiNamespaceHandler.getDefaultLanguage(element));

        // <context ref="..."/> - must be first per the schema sequence
        RuliiNode contextElement = element.child("context");
        if (contextElement != null) builder.addPropertyValue("contextRef", requiredAttribute(contextElement, "ref", context));

        // <param> elements (same grammar as <ruleset>)
        List<RuliiNode> params = element.children("param");
        if (!params.isEmpty()) {
            List<RuleSetFactoryBean.InputParameterDefinition> definitions = new ArrayList<>();
            for (RuliiNode param : params) {
                definitions.add(RuleSetBeanDefinitionParser.parseParam(param, context));
            }
            builder.addPropertyValue("params", definitions);
        }

        // Commands: every direct child that is not flow-level configuration
        List<RuleFlowCommandDefinition> commands = new ArrayList<>();
        for (RuliiNode child : element.children()) {
            if (FLOW_LEVEL_ELEMENTS.contains(child.name())) continue;
            commands.add(parseCommand(child, context));
        }
        builder.addPropertyValue("commands", commands);

        // Flow-level trailers
        RuliiNode onException = element.child("on-exception");
        if (onException != null) builder.addPropertyValue("globalHandler", parseHandler(onException, context));

        ScriptExpression finalizer = ScriptExpression.fromAttributeOrChild(element, "finalizer", context);
        if (finalizer != null) builder.addPropertyValue("finalizer", finalizer);

        String returningAttribute = element.attribute("returning");
        RuliiNode returning = element.child("returning");

        if (StringUtils.hasText(returningAttribute) && returning != null) {
            context.error("<ruleflow> declares [returning] both as an attribute"
                    + " and as a child element; use one or the other.", element);
        }

        if (StringUtils.hasText(returningAttribute)) {
            builder.addPropertyValue("returningDeclared", true);
            builder.addPropertyValue("returningExpression", new ScriptExpression(null, returningAttribute));
        } else if (returning != null) {
            builder.addPropertyValue("returningDeclared", true);
            // <returning/> with no expression maps to builder.returning() - the flow
            // returns its RuleContext; with an expression it maps to returning(Function).
            builder.addPropertyValue("returningExpression", ScriptExpression.tryParse(returning));
        }

        // result-type="..." attribute, or type="..." on <returning>
        String resultType = resultTypeName(element, returning, context);
        if (resultType != null) builder.addPropertyValue("resultTypeName", resultType);
    }

    /** Parses a command sequence: every child element of the given container is a command. */
    private static List<RuleFlowCommandDefinition> parseCommands(RuliiNode container, DefinitionContext context) {
        List<RuleFlowCommandDefinition> result = new ArrayList<>();
        for (RuliiNode child : container.children()) {
            result.add(parseCommand(child, context));
        }
        return result;
    }

    private static RuleFlowCommandDefinition parseCommand(RuliiNode element, DefinitionContext context) {
        return switch (element.name()) {
            case "bind" -> parseBind(element, context);
            case "run" -> parseRun(element, context);
            case "apply" -> parseApply(element, context);
            case "execute" -> parseExecute(element, context);
            case "async-run" -> parseAsyncRun(element, context);
            case "await" -> parseAwait(element, Await.Kind.ONE, context);
            case "await-all" -> parseAwait(element, Await.Kind.ALL, context);
            case "await-any" -> parseAwait(element, Await.Kind.ANY, context);
            case "when" -> parseWhen(element, context);
            case "for-each" -> parseForEach(element, context);
            case "scope" -> new Scope(optionalAttribute(element, "name"),
                    parseCommands(element, context));
            case "exit" -> new Exit();
            case "command" -> new Custom(requiredAttribute(element, "ref", context),
                    parseCommands(element, context));
            default -> {
                context.error("Unknown ruleflow command element <"
                        + element.name() + ">.", element);
                yield new Exit(); // unreachable with the fail-fast reporter
            }
        };
    }

    private static Bind parseBind(RuliiNode element, DefinitionContext context) {
        String name = requiredAttribute(element, "name", context);
        String value = optionalAttribute(element, "value");
        String ref = optionalAttribute(element, "ref");
        ScriptExpression expression = ScriptExpression.tryParse(element);

        int sources = (value != null ? 1 : 0) + (ref != null ? 1 : 0) + (expression != null ? 1 : 0);
        if (sources != 1) {
            context.error("<bind name=\"" + name + "\"> must declare exactly one of:"
                    + " a value attribute, a ref attribute, or a script expression.", element);
        }

        return new Bind(name, optionalAttribute(element, "scope"), value, ref, expression);
    }

    private static Run parseRun(RuliiNode element, DefinitionContext context) {
        validateSingleTarget(element, context);

        return new Run(optionalAttribute(element, "bean-ref"),
                optionalAttribute(element, "name"),
                optionalAttribute(element, "class"),
                optionalAttribute(element, "as"),
                optionalAttribute(element, "scope"),
                parseWithParams(element, context),
                parseOptionalHandler(element, context));
    }

    private static Apply parseApply(RuliiNode element, DefinitionContext context) {
        return new Apply(ScriptExpression.parse(element, context),
                optionalAttribute(element, "as"),
                optionalAttribute(element, "scope"),
                parseWithParams(element, context),
                parseOptionalHandler(element, context));
    }

    private static Execute parseExecute(RuliiNode element, DefinitionContext context) {
        return new Execute(ScriptExpression.parse(element, context),
                parseOptionalHandler(element, context));
    }

    private static AsyncRun parseAsyncRun(RuliiNode element, DefinitionContext context) {
        validateSingleTarget(element, context);

        ThenRun thenRun = null;
        RuliiNode thenRunElement = element.child("then-run");
        if (thenRunElement != null) {
            thenRun = new ThenRun(requiredAttribute(thenRunElement, "result", context),
                    parseCommands(thenRunElement, context));
        }

        return new AsyncRun(optionalAttribute(element, "bean-ref"),
                optionalAttribute(element, "name"),
                optionalAttribute(element, "class"),
                optionalAttribute(element, "as"),
                "immutable".equals(element.attribute("context-mode")),
                thenRun,
                parseOptionalHandler(element, context));
    }

    private static Await parseAwait(RuliiNode element, Await.Kind kind, DefinitionContext context) {
        List<String> names = kind == Await.Kind.ONE
                ? List.of(requiredAttribute(element, "name", context))
                : Arrays.stream(StringUtils.commaDelimitedListToStringArray(
                        requiredAttribute(element, "names", context)))
                        .map(String::strip).filter(StringUtils::hasText).toList();

        if (names.isEmpty()) {
            context.error(element.display()
                    + " must declare at least one binding name.", element);
        }

        Long timeout = null;
        TimeUnit unit = TimeUnit.SECONDS;
        String timeoutAttr = optionalAttribute(element, "timeout");

        if (timeoutAttr != null) {
            timeout = Long.parseLong(timeoutAttr);
            String unitAttr = optionalAttribute(element, "unit");
            if (unitAttr != null) unit = TimeUnit.valueOf(unitAttr.toUpperCase(Locale.ROOT));
        }

        return new Await(kind, names, timeout, unit);
    }

    private static When parseWhen(RuliiNode element, DefinitionContext context) {
        ScriptExpression condition = ScriptExpression.fromAttributeOrChild(element, "condition", context);
        RuliiNode then = element.child("then");
        RuliiNode otherwise = element.child("otherwise");

        if (condition == null || then == null) {
            context.error(
                    "<when> requires a condition (attribute or <condition> child) and a <then> body.", element);
        }

        return new When(condition,
                parseCommands(then, context),
                otherwise != null ? parseCommands(otherwise, context) : null);
    }

    private static ForEach parseForEach(RuliiNode element, DefinitionContext context) {
        ScriptExpression source = ScriptExpression.fromAttributeOrChild(element, "source", context);

        if (source == null) {
            context.error(
                    "<for-each> requires a source function (attribute or <source> child).", element);
        }

        List<RuleFlowCommandDefinition> body = new ArrayList<>();
        for (RuliiNode child : element.children()) {
            String localName = child.name();
            if ("source".equals(localName) || "stop-condition".equals(localName)) continue;
            body.add(parseCommand(child, context));
        }

        return new ForEach(requiredAttribute(element, "item", context),
                source,
                ScriptExpression.fromAttributeOrChild(element, "stop-condition", context),
                body);
    }

    private static List<WithParam> parseWithParams(RuliiNode element, DefinitionContext context) {
        List<WithParam> result = new ArrayList<>();
        for (RuliiNode with : element.children("with")) {
            result.add(new WithParam(requiredAttribute(with, "name", context),
                    requiredAttribute(with, "value", context)));
        }
        return result;
    }

    private static Handler parseOptionalHandler(RuliiNode element, DefinitionContext context) {
        RuliiNode handler = element.child("on-exception");
        return handler != null ? parseHandler(handler, context) : null;
    }

    private static Handler parseHandler(RuliiNode element, DefinitionContext context) {
        String exceptionClass = optionalAttribute(element, "exception");
        return new Handler(exceptionClass != null ? exceptionClass : "java.lang.Exception",
                parseCommands(element, context));
    }

    private static void validateSingleTarget(RuliiNode element, DefinitionContext context) {
        int targets = (StringUtils.hasText(element.attribute("bean-ref")) ? 1 : 0)
                + (StringUtils.hasText(element.attribute("name")) ? 1 : 0)
                + (StringUtils.hasText(element.attribute("class")) ? 1 : 0);

        if (targets != 1) {
            context.error(element.display()
                    + " must declare exactly one target: " + element.key("bean-ref") + " (Spring bean), name (registry lookup),"
                    + " or class (registry lookup by rule class).", element);
        }
    }

    private static String requiredAttribute(RuliiNode element, String name, DefinitionContext context) {
        String value = element.attribute(name);
        if (!StringUtils.hasText(value)) {
            context.error(element.display()
                    + " requires a non-empty [" + name + "] attribute.", element);
        }
        return value;
    }

    private static String optionalAttribute(RuliiNode element, String name) {
        String value = element.attribute(name);
        return StringUtils.hasText(value) ? value : null;
    }
}
