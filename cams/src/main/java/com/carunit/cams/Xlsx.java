package com.carunit.cams;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Reads the cells of every sheet in an .xlsx file, or the rows of a .csv file, as text. */
final class Xlsx {
    static final class Sheet {
        final String name;
        final List<List<String>> rows = new ArrayList<>();

        Sheet(String name) {
            this.name = name == null ? "" : name;
        }
    }

    /** Thrown for the old binary .xls format, which this reader does not open. */
    static final class OldFormat extends IOException {
        OldFormat() {
            super("xls");
        }
    }

    private Xlsx() {}

    static List<Sheet> read(InputStream in) throws IOException {
        byte[] data = readAll(in);
        if (data.length >= 4 && data[0] == 'P' && data[1] == 'K') return readXlsx(data);
        if (data.length >= 4 && (data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF && (data[2] & 0xFF) == 0x11) throw new OldFormat();
        return Collections.singletonList(readCsv(data));
    }

    // ---------------------------------------------------------------- xlsx

    private static List<Sheet> readXlsx(byte[] data) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(data));
        ZipEntry e;
        while ((e = z.getNextEntry()) != null) {
            String n = e.getName().replace('\\', '/');
            while (n.startsWith("/")) n = n.substring(1);
            String l = n.toLowerCase(Locale.ROOT);
            if (l.startsWith("xl/") && (l.endsWith(".xml") || l.endsWith(".rels"))) files.put(l, readAll(z));
        }
        z.close();

        List<String> shared = sharedStrings(files.get("xl/sharedstrings.xml"));
        List<Sheet> out = new ArrayList<>();
        Map<String, String> rels = rels(files.get("xl/_rels/workbook.xml.rels"));
        byte[] wb = files.get("xl/workbook.xml");
        if (wb != null) {
            Xml x = new Xml(utf8(wb));
            while (x.next() != Xml.EOF) {
                if (x.type == Xml.START && x.name.equals("sheet")) {
                    String target = rels.get(x.attr("id"));
                    if (target == null) continue;
                    byte[] sheet = files.get(target);
                    if (sheet == null) continue;
                    Sheet s = new Sheet(x.attr("name"));
                    parseSheet(sheet, shared, s);
                    out.add(s);
                }
            }
        }
        if (out.isEmpty()) {
            TreeMap<String, byte[]> sheets = new TreeMap<>();
            for (Map.Entry<String, byte[]> f : files.entrySet()) {
                if (f.getKey().startsWith("xl/worksheets/") && f.getKey().endsWith(".xml")) sheets.put(f.getKey(), f.getValue());
            }
            for (Map.Entry<String, byte[]> f : sheets.entrySet()) {
                String n = f.getKey().substring("xl/worksheets/".length());
                Sheet s = new Sheet(n.replace(".xml", ""));
                parseSheet(f.getValue(), shared, s);
                out.add(s);
            }
        }
        return out;
    }

    private static Map<String, String> rels(byte[] b) {
        Map<String, String> m = new HashMap<>();
        if (b == null) return m;
        Xml x = new Xml(utf8(b));
        while (x.next() != Xml.EOF) {
            if (x.type == Xml.START && x.name.equals("Relationship")) {
                String t = x.attr("Target").replace('\\', '/');
                if (t.startsWith("/")) t = t.substring(1);
                else if (!t.startsWith("xl/")) t = "xl/" + t;
                m.put(x.attr("Id"), t.toLowerCase(Locale.ROOT));
            }
        }
        return m;
    }

    private static List<String> sharedStrings(byte[] b) {
        List<String> out = new ArrayList<>();
        if (b == null) return out;
        Xml x = new Xml(utf8(b));
        StringBuilder cur = null;
        boolean inT = false;
        int phonetic = 0;
        while (x.next() != Xml.EOF) {
            if (x.type == Xml.START) {
                if (x.name.equals("si")) cur = new StringBuilder();
                else if (x.name.equals("rPh")) phonetic++;
                else if (x.name.equals("t") && phonetic == 0) inT = true;
            } else if (x.type == Xml.END) {
                if (x.name.equals("si")) {
                    out.add(cur == null ? "" : cur.toString());
                    cur = null;
                } else if (x.name.equals("rPh")) phonetic = Math.max(0, phonetic - 1);
                else if (x.name.equals("t")) inT = false;
            } else if (x.type == Xml.TEXT && inT && cur != null) {
                cur.append(x.text);
            }
        }
        return out;
    }

    private static void parseSheet(byte[] b, List<String> shared, Sheet sheet) {
        Xml x = new Xml(utf8(b));
        List<String> row = null;
        int col = -1;
        String cellType = "";
        StringBuilder val = null;
        boolean inV = false;
        boolean inT = false;
        boolean inIs = false;
        int phonetic = 0;
        while (x.next() != Xml.EOF) {
            if (x.type == Xml.START) {
                switch (x.name) {
                    case "row": {
                        int r = parseIntSafe(x.attr("r"));
                        while (r > 0 && sheet.rows.size() < r - 1) sheet.rows.add(new ArrayList<String>());
                        row = new ArrayList<>();
                        col = -1;
                        break;
                    }
                    case "c": {
                        String ref = x.attr("r");
                        int ci = ref.isEmpty() ? -1 : colIndex(ref);
                        col = ci >= 0 ? ci : col + 1;
                        cellType = x.attr("t");
                        val = new StringBuilder();
                        break;
                    }
                    case "v":
                        inV = true;
                        break;
                    case "is":
                        inIs = true;
                        break;
                    case "rPh":
                        phonetic++;
                        break;
                    case "t":
                        if (inIs && phonetic == 0) inT = true;
                        break;
                    default:
                        break;
                }
            } else if (x.type == Xml.TEXT) {
                if (val != null && (inV || inT)) val.append(x.text);
            } else if (x.type == Xml.END) {
                switch (x.name) {
                    case "v":
                        inV = false;
                        break;
                    case "t":
                        inT = false;
                        break;
                    case "is":
                        inIs = false;
                        break;
                    case "rPh":
                        phonetic = Math.max(0, phonetic - 1);
                        break;
                    case "c": {
                        if (row != null && col >= 0 && val != null) {
                            String v = val.toString();
                            if ("s".equals(cellType)) {
                                int k = parseIntSafe(v);
                                v = k >= 0 && k < shared.size() ? shared.get(k) : "";
                            } else if ("b".equals(cellType)) {
                                v = "1".equals(v.trim()) ? "TRUE" : "FALSE";
                            } else if ("e".equals(cellType)) {
                                v = "";
                            }
                            while (row.size() <= col) row.add("");
                            row.set(col, v);
                        }
                        val = null;
                        break;
                    }
                    case "row":
                        if (row != null) sheet.rows.add(row);
                        row = null;
                        break;
                    default:
                        break;
                }
            }
        }
        while (!sheet.rows.isEmpty() && blank(sheet.rows.get(sheet.rows.size() - 1))) sheet.rows.remove(sheet.rows.size() - 1);
    }

    static int colIndex(String ref) {
        int n = 0;
        int i = 0;
        while (i < ref.length()) {
            char c = Character.toUpperCase(ref.charAt(i));
            if (c < 'A' || c > 'Z') break;
            n = n * 26 + (c - 'A' + 1);
            i++;
        }
        return i == 0 ? -1 : n - 1;
    }

    // ---------------------------------------------------------------- csv

    private static Sheet readCsv(byte[] data) {
        String text = decodeText(data);
        Sheet s = new Sheet("csv");
        int nl = text.indexOf('\n');
        String first = nl >= 0 ? text.substring(0, nl) : text;
        char sep = ',';
        int best = count(first, ',');
        if (count(first, ';') > best) {
            sep = ';';
            best = count(first, ';');
        }
        if (count(first, '\t') > best) sep = '\t';
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == sep) {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString());
                cell.setLength(0);
                s.rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(c);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            s.rows.add(row);
        }
        while (!s.rows.isEmpty() && blank(s.rows.get(s.rows.size() - 1))) s.rows.remove(s.rows.size() - 1);
        return s;
    }

    private static String decodeText(byte[] data) {
        int off = 0;
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) off = 3;
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE) {
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16LE);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data, off, data.length - off)).toString();
        } catch (CharacterCodingException e) {
            try {
                // Excel on Arabic Windows saves CSV in this code page.
                return new String(data, off, data.length - off, Charset.forName("windows-1256"));
            } catch (RuntimeException e2) {
                return new String(data, off, data.length - off, StandardCharsets.ISO_8859_1);
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    static boolean blank(List<String> row) {
        for (String c : row) if (c != null && !c.trim().isEmpty()) return false;
        return true;
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static String utf8(byte[] b) {
        int off = 0;
        if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) off = 3;
        return new String(b, off, b.length - off, StandardCharsets.UTF_8);
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            o.write(buf, 0, n);
            if (o.size() > 64 * 1024 * 1024) throw new IOException("too big");
        }
        return o.toByteArray();
    }
}
