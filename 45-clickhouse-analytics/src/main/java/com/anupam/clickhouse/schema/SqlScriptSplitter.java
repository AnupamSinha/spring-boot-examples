package com.anupam.clickhouse.schema;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a SQL script into single statements. The ClickHouse JDBC v2 driver rejects
 * multi-statement SQL, so a script has to be executed one statement at a time.
 *
 * <p>Handles double-dash line comments, C-style block comments and single-quoted strings
 * (including doubled quotes and backslash escapes) so a semicolon inside any of those does not
 * end a statement. Comments are dropped from the output.
 */
public final class SqlScriptSplitter {

    private SqlScriptSplitter() {
    }

    /** Returns the non-empty statements of the script, without trailing semicolons. */
    public static List<String> split(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int length = script.length();
        int i = 0;
        while (i < length) {
            char c = script.charAt(i);
            if (c == '-' && i + 1 < length && script.charAt(i + 1) == '-') {
                while (i < length && script.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && i + 1 < length && script.charAt(i + 1) == '*') {
                int end = script.indexOf("*/", i + 2);
                i = end < 0 ? length : end + 2;
                current.append(' ');
            } else if (c == '\'') {
                i = copyQuoted(script, i, current);
            } else if (c == ';') {
                addIfNotBlank(statements, current);
                current.setLength(0);
                i++;
            } else {
                current.append(c);
                i++;
            }
        }
        addIfNotBlank(statements, current);
        return statements;
    }

    private static int copyQuoted(String script, int start, StringBuilder out) {
        int length = script.length();
        out.append('\'');
        int i = start + 1;
        while (i < length) {
            char c = script.charAt(i);
            out.append(c);
            i++;
            if (c == '\\' && i < length) {
                out.append(script.charAt(i));
                i++;
            } else if (c == '\'') {
                if (i < length && script.charAt(i) == '\'') {
                    out.append('\'');
                    i++;
                } else {
                    return i;
                }
            }
        }
        return i;
    }

    private static void addIfNotBlank(List<String> statements, StringBuilder current) {
        String statement = current.toString().strip();
        if (!statement.isEmpty()) {
            statements.add(statement);
        }
    }
}
