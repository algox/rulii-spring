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
package org.rulii.spring.test.yaml;

import org.rulii.spring.definition.DecisionTableFactoryBean;
import org.springframework.beans.PropertyValue;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.config.ConstructorArgumentValues;
import org.springframework.beans.factory.config.RuntimeBeanReference;
import org.springframework.beans.factory.config.TypedStringValue;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Renders the bean definitions of a factory as text, deeply: class, properties, constructor arguments,
 * nested definitions, and the fields of the values the rulii parsers build (scripts, flow commands).
 * The source and resource of each definition are left out: they are where a definition was read from,
 * which is what differs between an XML file and its YAML twin.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class BeanDefinitionDump {

    private BeanDefinitionDump() {
        super();
    }

    /** @return each bean name with its rendered definition, by name. */
    static Map<String, String> of(DefaultListableBeanFactory factory) {
        String[] names = factory.getBeanDefinitionNames();
        Arrays.sort(names);
        Map<String, String> result = new LinkedHashMap<>();
        for (String name : names) result.put(name, render(factory.getBeanDefinition(name), new IdentityHashMap<>(), "  "));
        return result;
    }

    private static String render(Object o, IdentityHashMap<Object, Boolean> seen, String indent) {
        if (o == null) return "null";
        if (o instanceof String s) return "\"" + s + "\"";
        if (o instanceof Number || o instanceof Boolean || o instanceof Enum<?> || o instanceof Class<?>) return String.valueOf(o);
        if (o instanceof RuntimeBeanReference r) return "ref(" + r.getBeanName() + ")";
        if (o instanceof TypedStringValue t) return "typed(" + t.getValue() + "|" + t.getTargetTypeName() + ")";
        if (o instanceof DecisionTableFactoryBean.RowsDefinition rows) {
            // sources aside: the line the text starts on, and the indentation XML and YAML give it
            String text = rows.text() == null ? null : String.join("\n", rows.text().lines().map(String::strip)
                    .filter(line -> !line.isEmpty()).toList());
            return "rows(text=" + render(text, seen, indent) + ", file=" + render(rows.file(), seen, indent) + ")";
        }
        if (seen.containsKey(o)) return "<cycle " + o.getClass().getSimpleName() + ">";
        seen.put(o, true);
        String next = indent + "  ";
        if (o instanceof BeanDefinitionHolder h) return "holder(" + h.getBeanName() + ", " + render(h.getBeanDefinition(), seen, next) + ")";
        if (o instanceof BeanDefinition bd) {
            StringBuilder sb = new StringBuilder("def(class=" + bd.getBeanClassName() + ", factoryMethod=" + bd.getFactoryMethodName()
                    + ", scope=" + bd.getScope() + ", lazy=" + bd.isLazyInit());
            for (PropertyValue pv : bd.getPropertyValues().getPropertyValues()) {
                sb.append("\n").append(next).append("prop ").append(pv.getName()).append(" = ").append(render(pv.getValue(), seen, next));
            }
            ConstructorArgumentValues cav = bd.getConstructorArgumentValues();
            for (Map.Entry<Integer, ConstructorArgumentValues.ValueHolder> e : new TreeMap<>(cav.getIndexedArgumentValues()).entrySet()) {
                sb.append("\n").append(next).append("arg[").append(e.getKey()).append("] = ")
                        .append(render(e.getValue().getValue(), seen, next)).append(" type=").append(e.getValue().getType());
            }
            int i = 0;
            for (ConstructorArgumentValues.ValueHolder vh : cav.getGenericArgumentValues()) {
                sb.append("\n").append(next).append("garg").append(i++).append(" = ").append(render(vh.getValue(), seen, next))
                        .append(" type=").append(vh.getType());
            }
            return sb.append(")").toString();
        }
        if (o instanceof Map<?, ?> m) {
            StringBuilder sb = new StringBuilder(o.getClass().getSimpleName() + "{");
            for (Map.Entry<?, ?> e : m.entrySet()) sb.append(render(e.getKey(), seen, next)).append("=").append(render(e.getValue(), seen, next)).append(", ");
            return sb.append("}").toString();
        }
        if (o instanceof Collection<?> c) {
            StringBuilder sb = new StringBuilder(o.getClass().getSimpleName() + "[");
            for (Object e : c) sb.append("\n").append(next).append(render(e, seen, next));
            return sb.append("]").toString();
        }
        // anything else: its fields, deeply (the parsers' own value classes and records)
        StringBuilder sb = new StringBuilder(o.getClass().getName() + "{");
        for (Class<?> k = o.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
            if (k.getName().startsWith("java.")) {
                sb.append("toString=").append(o);
                break;
            }
            for (Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    sb.append(f.getName()).append("=").append(render(f.get(o), seen, next)).append(", ");
                } catch (Exception e) {
                    sb.append(f.getName()).append("=<").append(e.getClass().getSimpleName()).append(">, ");
                }
            }
        }
        return sb.append("}").toString();
    }
}
