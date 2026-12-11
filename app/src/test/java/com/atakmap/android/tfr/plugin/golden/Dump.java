package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.LatLon;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;

/**
 * Writes any value as indented text from its public fields, so a golden
 * file locks everything an object exposes without a hand-written printer
 * per class. Deterministic: fields by name, hash maps by key text, doubles
 * at fixed precision, no default locale. Private fields (caches, indexes)
 * are left out on purpose: they are not part of what the core produces.
 */
final class Dump {

    private final StringBuilder b = new StringBuilder();
    private final IdentityHashMap<Object, Boolean> path = new IdentityHashMap<>();

    private Dump() {
    }

    static String of(Object o) {
        Dump d = new Dump();
        d.value(o, 0);
        return d.b.toString();
    }

    /** "name = value" lines at the given indent, ending with a newline. */
    static void line(StringBuilder out, String name, Object value) {
        out.append(name).append(" = ").append(of(value)).append('\n');
    }

    private void indent(int depth) {
        b.append('\n');
        for (int i = 0; i < depth; i++)
            b.append("  ");
    }

    private void value(Object o, int depth) {
        if (o == null) {
            b.append("null");
            return;
        }
        if (depth > 14) {
            b.append("<too deep>");
            return;
        }
        if (o instanceof String) {
            str((String) o);
            return;
        }
        if (o instanceof Double || o instanceof Float) {
            b.append(Golden.num(((Number) o).doubleValue(), 7));
            return;
        }
        if (o instanceof Number || o instanceof Boolean) {
            b.append(o);
            return;
        }
        if (o instanceof Character) {
            str(String.valueOf(o));
            return;
        }
        if (o instanceof Enum) {
            b.append(((Enum<?>) o).name());
            return;
        }
        if (o instanceof LatLon) {
            // One line per point: outlines are long.
            LatLon p = (LatLon) o;
            b.append(Golden.num(p.lat, 7)).append(',').append(Golden.num(p.lon, 7));
            return;
        }
        if (path.containsKey(o)) {
            b.append("<cycle>");
            return;
        }
        path.put(o, Boolean.TRUE);
        try {
            if (o.getClass().isArray()) {
                int n = Array.getLength(o);
                b.append('[').append(n).append(']');
                for (int i = 0; i < n; i++) {
                    indent(depth + 1);
                    b.append(i).append(": ");
                    value(Array.get(o, i), depth + 1);
                }
            } else if (o instanceof Collection) {
                Collection<?> c = (Collection<?>) o;
                b.append('[').append(c.size()).append(']');
                int i = 0;
                for (Object x : ordered(c)) {
                    indent(depth + 1);
                    b.append(i++).append(": ");
                    value(x, depth + 1);
                }
            } else if (o instanceof Map) {
                map((Map<?, ?>) o, depth);
            } else {
                object(o, depth);
            }
        } finally {
            path.remove(o);
        }
    }

    /**
     * Lists and ordered sets keep their order; a hash set (whose order can
     * follow identity hash codes) is sorted by the text of its elements.
     */
    private static Collection<?> ordered(Collection<?> c) {
        if (!(c instanceof Set) || c instanceof LinkedHashSet || c instanceof SortedSet
                || c instanceof EnumSet)
            return c;
        List<String> keys = new ArrayList<>();
        final Map<String, List<Object>> byKey = new HashMap<>();
        for (Object x : c) {
            String k = of(x);
            if (!byKey.containsKey(k)) {
                byKey.put(k, new ArrayList<>());
                keys.add(k);
            }
            byKey.get(k).add(x);
        }
        Collections.sort(keys);
        List<Object> out = new ArrayList<>();
        for (String k : keys)
            out.addAll(byKey.get(k));
        return out;
    }

    private void map(Map<?, ?> m, int depth) {
        List<Map.Entry<?, ?>> es = new ArrayList<>(m.entrySet());
        boolean ordered = m instanceof LinkedHashMap || m instanceof EnumMap
                || m instanceof SortedMap;
        if (!ordered) {
            Collections.sort(es, new Comparator<Map.Entry<?, ?>>() {
                @Override
                public int compare(Map.Entry<?, ?> a, Map.Entry<?, ?> c) {
                    return of(a.getKey()).compareTo(of(c.getKey()));
                }
            });
        }
        b.append('{').append(es.size()).append('}');
        for (Map.Entry<?, ?> e : es) {
            indent(depth + 1);
            b.append(of(e.getKey())).append(": ");
            value(e.getValue(), depth + 1);
        }
    }

    private void object(Object o, int depth) {
        List<Field> fs = new ArrayList<>();
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields())
                if (Modifier.isPublic(f.getModifiers()) && !Modifier.isStatic(f.getModifiers()))
                    fs.add(f);
        Collections.sort(fs, new Comparator<Field>() {
            @Override
            public int compare(Field a, Field c) {
                return a.getName().compareTo(c.getName());
            }
        });
        b.append(o.getClass().getSimpleName());
        if (fs.isEmpty()) {
            // No public state: use its own toString(), never Object's
            // (which carries an identity hash and changes every run).
            b.append(' ');
            if (overridesToString(o.getClass()))
                str(String.valueOf(o));
            else
                b.append("<opaque>");
            return;
        }
        for (Field f : fs) {
            indent(depth + 1);
            b.append(f.getName()).append(" = ");
            try {
                value(f.get(o), depth + 1);
            } catch (IllegalAccessException e) {
                b.append("<no access>");
            }
        }
    }

    private static boolean overridesToString(Class<?> c) {
        try {
            return c.getMethod("toString").getDeclaringClass() != Object.class;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    private void str(String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    b.append("\\\"");
                    break;
                case '\\':
                    b.append("\\\\");
                    break;
                case '\n':
                    b.append("\\n");
                    break;
                case '\r':
                    b.append("\\r");
                    break;
                case '\t':
                    b.append("\\t");
                    break;
                default:
                    if (c < 0x20)
                        b.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
                    else
                        b.append(c);
            }
        }
        b.append('"');
    }
}
