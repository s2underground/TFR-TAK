package com.atakmap.android.tfr.plugin.golden;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.Locale;

/**
 * Writes an Android view tree as text: every property the TFR-TAK pane sets
 * (layout, padding, minimum sizes, gravity, backgrounds down to the stroke
 * and dash, text, size, colour, typeface, letter spacing, line limits,
 * selectable, enabled, alpha, clickable, click listener, content
 * description, visibility). Sizes in pixels at the test density. Nothing
 * that depends on measuring text, so the output does not depend on fonts.
 */
final class ViewDump {

    private ViewDump() {
    }

    static String of(View v) {
        StringBuilder b = new StringBuilder();
        write(b, v, "");
        return b.toString();
    }

    private static void write(StringBuilder b, View v, String indent) {
        b.append(indent).append(line(v)).append('\n');
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++)
                write(b, g.getChildAt(i), indent + "  ");
        }
    }

    /** One view, without its children. */
    static String line(View v) {
        StringBuilder b = new StringBuilder();
        if (v instanceof ScrollView) {
            b.append("Scroll");
            if (((ScrollView) v).isFillViewport())
                b.append(" fill");
        } else if (v instanceof LinearLayout) {
            LinearLayout l = (LinearLayout) v;
            b.append(l.getOrientation() == LinearLayout.VERTICAL ? "V" : "H");
            if (l.getGravity() != DEFAULT_GRAVITY)
                b.append(" grav=").append(gravity(l.getGravity()));
        } else if (v instanceof TextView) {
            TextView t = (TextView) v;
            b.append("T ").append(quote(t.getText().toString()));
            b.append(" size=").append(num(t.getTextSize()));
            b.append(" color=").append(argb(t.getCurrentTextColor()));
            b.append(" font=").append(font(t.getTypeface()));
            if (t.getLetterSpacing() != 0f)
                b.append(" ls=").append(num(t.getLetterSpacing()));
            if (t.getGravity() != DEFAULT_GRAVITY)
                b.append(" grav=").append(gravity(t.getGravity()));
            if (t.getMaxLines() != Integer.MAX_VALUE)
                b.append(" maxLines=").append(t.getMaxLines());
            if (t.getEllipsize() != null)
                b.append(" ellipsize=").append(t.getEllipsize());
            if (t.isTextSelectable())
                b.append(" selectable");
            if (t.getMinWidth() > 0)
                b.append(" minWidth=").append(t.getMinWidth());
            if (t.getMinHeight() > 0)
                b.append(" minHeight=").append(t.getMinHeight());
        } else {
            b.append(v.getClass() == View.class ? "View" : v.getClass().getName());
        }
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null) {
            b.append(" lp=").append(dim(lp.width)).append('x').append(dim(lp.height));
            if (lp instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams ll = (LinearLayout.LayoutParams) lp;
                if (ll.weight != 0f)
                    b.append(" weight=").append(num(ll.weight));
                if (ll.gravity != -1)
                    b.append(" lpGrav=").append(gravity(ll.gravity));
            }
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) lp;
                if (m.leftMargin != 0 || m.topMargin != 0 || m.rightMargin != 0
                        || m.bottomMargin != 0)
                    b.append(" margin=").append(m.leftMargin).append(',').append(m.topMargin)
                            .append(',').append(m.rightMargin).append(',')
                            .append(m.bottomMargin);
            }
        }
        if (v.getPaddingLeft() != 0 || v.getPaddingTop() != 0 || v.getPaddingRight() != 0
                || v.getPaddingBottom() != 0)
            b.append(" pad=").append(v.getPaddingLeft()).append(',').append(v.getPaddingTop())
                    .append(',').append(v.getPaddingRight()).append(',')
                    .append(v.getPaddingBottom());
        if (v.getMinimumWidth() != 0)
            b.append(" minW=").append(v.getMinimumWidth());
        if (v.getMinimumHeight() != 0)
            b.append(" minH=").append(v.getMinimumHeight());
        if (v.getBackground() != null)
            b.append(" bg=").append(drawable(v.getBackground()));
        if (v.getVisibility() != View.VISIBLE)
            b.append(v.getVisibility() == View.GONE ? " GONE" : " INVISIBLE");
        if (!v.isEnabled())
            b.append(" disabled");
        if (v.getAlpha() != 1f)
            b.append(" alpha=").append(num(v.getAlpha()));
        if (v.isClickable())
            b.append(" clickable");
        if (v.hasOnClickListeners())
            b.append(" onClick");
        if (v.getContentDescription() != null)
            b.append(" desc=").append(quote(v.getContentDescription().toString()));
        return b.toString();
    }

    private static final int DEFAULT_GRAVITY = android.view.Gravity.START
            | android.view.Gravity.TOP;

    static String drawable(Drawable d) {
        if (d instanceof ColorDrawable)
            return argb(((ColorDrawable) d).getColor());
        if (d instanceof GradientDrawable) {
            GradientDrawable g = (GradientDrawable) d;
            Object st = g.getConstantState();
            StringBuilder b = new StringBuilder("{");
            int shape = (Integer) field(st, "mShape");
            b.append(shape == GradientDrawable.OVAL ? "oval"
                    : shape == GradientDrawable.RECTANGLE ? "rect" : "shape" + shape);
            ColorStateList fill = (ColorStateList) field(st, "mSolidColors");
            b.append(" fill=").append(fill == null ? "none" : argb(fill.getDefaultColor()));
            float r = (Float) field(st, "mRadius");
            if (r != 0f)
                b.append(" r=").append(num(r));
            int sw = (Integer) field(st, "mStrokeWidth");
            if (sw >= 0) {
                ColorStateList sc = (ColorStateList) field(st, "mStrokeColors");
                b.append(" stroke=").append(sw).append(' ')
                        .append(sc == null ? "none" : argb(sc.getDefaultColor()));
                float dw = (Float) field(st, "mStrokeDashWidth");
                float dg = (Float) field(st, "mStrokeDashGap");
                if (dw != 0f || dg != 0f)
                    b.append(" dash=").append(num(dw)).append('/').append(num(dg));
            }
            return b.append('}').toString();
        }
        return d.getClass().getName();
    }

    private static Object field(Object o, String name) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("no " + name + " in " + o.getClass(), e);
        }
    }

    static String font(Typeface t) {
        if (t == null || t == Typeface.DEFAULT)
            return "sans";
        if (t == Typeface.DEFAULT_BOLD)
            return "sans-bold";
        if (t == Typeface.create(Typeface.MONOSPACE, Typeface.BOLD))
            return "mono-bold";
        if (t == Typeface.MONOSPACE)
            return "mono";
        return "other-" + t.getStyle();
    }

    static String dim(int d) {
        return d == ViewGroup.LayoutParams.MATCH_PARENT ? "M"
                : d == ViewGroup.LayoutParams.WRAP_CONTENT ? "W" : String.valueOf(d);
    }

    static String gravity(int g) {
        return "0x" + Integer.toHexString(g);
    }

    static String argb(int c) {
        return String.format(Locale.US, "#%08X", c);
    }

    static String num(float f) {
        if (f == Math.rint(f))
            return String.valueOf((long) f);
        return String.format(Locale.US, "%.3f", f).replaceAll("0+$", "");
    }

    static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n')
                b.append("\\n");
            else if (c == '"' || c == '\\')
                b.append('\\').append(c);
            else
                b.append(c);
        }
        return b.append('"').toString();
    }

    /** Short name of a view for the tap list. */
    static String name(View v) {
        if (v.getContentDescription() != null)
            return quote(v.getContentDescription().toString());
        String t = firstText(v);
        return t == null ? v.getClass().getSimpleName() : quote(t);
    }

    static String firstText(View v) {
        if (v instanceof TextView)
            return ((TextView) v).getText().toString();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                String t = firstText(g.getChildAt(i));
                if (t != null && !TextUtils.isEmpty(t))
                    return t;
            }
        }
        return null;
    }
}
