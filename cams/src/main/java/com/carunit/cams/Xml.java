package com.carunit.cams;

import java.util.HashMap;
import java.util.Map;

/** A small pull reader for the XML inside .xlsx files. Names lose their namespace prefix. */
final class Xml {
    static final int START = 1;
    static final int END = 2;
    static final int TEXT = 3;
    static final int EOF = 4;

    private final String s;
    private int i;
    private String pendingEnd;

    int type;
    String name = "";
    String text = "";
    final Map<String, String> attrs = new HashMap<>();

    Xml(String s) {
        this.s = s == null ? "" : s;
    }

    String attr(String n) {
        String v = attrs.get(n);
        return v == null ? "" : v;
    }

    int next() {
        attrs.clear();
        text = "";
        if (pendingEnd != null) {
            name = pendingEnd;
            pendingEnd = null;
            return type = END;
        }
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != '<') {
                int j = s.indexOf('<', i);
                if (j < 0) j = s.length();
                text = decode(s.substring(i, j));
                i = j;
                return type = TEXT;
            }
            if (s.startsWith("<?", i)) {
                i = skipPast("?>", i + 2);
                continue;
            }
            if (s.startsWith("<!--", i)) {
                i = skipPast("-->", i + 4);
                continue;
            }
            if (s.startsWith("<![CDATA[", i)) {
                int j = s.indexOf("]]>", i + 9);
                if (j < 0) j = s.length();
                text = s.substring(i + 9, j);
                i = Math.min(s.length(), j + 3);
                return type = TEXT;
            }
            if (s.startsWith("<!", i)) {
                i = skipPast(">", i + 2);
                continue;
            }
            if (s.startsWith("</", i)) {
                int j = s.indexOf('>', i);
                if (j < 0) j = s.length();
                name = local(s.substring(i + 2, j).trim());
                i = Math.min(s.length(), j + 1);
                return type = END;
            }
            return readStart();
        }
        return type = EOF;
    }

    private int readStart() {
        int j = i + 1;
        while (j < s.length() && !Character.isWhitespace(s.charAt(j)) && s.charAt(j) != '>' && s.charAt(j) != '/') j++;
        name = local(s.substring(i + 1, j));
        boolean selfClose = false;
        while (j < s.length()) {
            char c = s.charAt(j);
            if (c == '>') {
                j++;
                break;
            }
            if (c == '/') {
                selfClose = true;
                j++;
                continue;
            }
            if (Character.isWhitespace(c)) {
                j++;
                continue;
            }
            int k = j;
            while (k < s.length() && s.charAt(k) != '=' && !Character.isWhitespace(s.charAt(k)) && s.charAt(k) != '>' && s.charAt(k) != '/') k++;
            String an = local(s.substring(j, k));
            while (k < s.length() && Character.isWhitespace(s.charAt(k))) k++;
            String val = "";
            if (k < s.length() && s.charAt(k) == '=') {
                k++;
                while (k < s.length() && Character.isWhitespace(s.charAt(k))) k++;
                if (k < s.length() && (s.charAt(k) == '"' || s.charAt(k) == '\'')) {
                    char q = s.charAt(k);
                    int e = s.indexOf(q, k + 1);
                    if (e < 0) e = s.length();
                    val = decode(s.substring(k + 1, e));
                    k = Math.min(s.length(), e + 1);
                }
            }
            attrs.put(an, val);
            j = k;
        }
        i = j;
        if (selfClose) pendingEnd = name;
        return type = START;
    }

    private int skipPast(String end, int from) {
        int j = s.indexOf(end, from);
        return j < 0 ? s.length() : j + end.length();
    }

    private static String local(String n) {
        int c = n.indexOf(':');
        return c >= 0 ? n.substring(c + 1) : n;
    }

    static String decode(String t) {
        if (t.indexOf('&') < 0) return t;
        StringBuilder b = new StringBuilder(t.length());
        int i = 0;
        while (i < t.length()) {
            char c = t.charAt(i);
            if (c == '&') {
                int semi = t.indexOf(';', i);
                if (semi > i && semi - i <= 10) {
                    String ent = t.substring(i + 1, semi);
                    String rep = null;
                    if (ent.equals("amp")) rep = "&";
                    else if (ent.equals("lt")) rep = "<";
                    else if (ent.equals("gt")) rep = ">";
                    else if (ent.equals("quot")) rep = "\"";
                    else if (ent.equals("apos")) rep = "'";
                    else if (ent.startsWith("#x") || ent.startsWith("#X")) rep = cp(ent.substring(2), 16);
                    else if (ent.startsWith("#")) rep = cp(ent.substring(1), 10);
                    if (rep != null) {
                        b.append(rep);
                        i = semi + 1;
                        continue;
                    }
                }
            }
            b.append(c);
            i++;
        }
        return b.toString();
    }

    private static String cp(String digits, int radix) {
        try {
            return new String(Character.toChars(Integer.parseInt(digits, radix)));
        } catch (RuntimeException e) {
            return null;
        }
    }
}
