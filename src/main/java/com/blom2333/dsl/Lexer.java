package com.blom2333.dsl;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

final class Lexer {
    enum Kind { NAME, NUMBER, STRING, SYMBOL, END }

    static final class Token {
        final Kind kind;
        final String text;
        final int line, column;

        Token(Kind kind, String text, int line, int column) {
            this.kind = kind;
            this.text = text;
            this.line = line;
            this.column = column;
        }

        String position(String file) {
            return file + ":" + line + ":" + column;
        }
    }

    private static final Set<String> RESERVED = new HashSet<>(Arrays.asList(
            "let", "var", "if", "else", "while", "for", "in", "break", "continue", "fn",
            "return", "true", "false", "null", "div", "class", "self", "export", "import", "as"));
    private static final String[] OPERATORS = {
            "..<", ">>>", "<<", ">>", "<=", ">=", "==", "!=", "&&", "||"
    };

    private final String file, source;
    private int offset, line = 1, lineStart, grouping, count;

    Lexer(String file, String source) {
        this.file = file;
        this.source = source;
        if (source.startsWith("\uFEFF")) offset = lineStart = 1;
    }

    private char peek() {
        return offset < source.length() ? source.charAt(offset) : '\0';
    }

    private TasScript.Error error(int column, String message) {
        return new TasScript.Error(file + ":" + line + ":" + column + ": " + message);
    }

    Token next() {
        while (offset < source.length()) {
            int start = offset;
            int column = start - lineStart + 1;
            char c = source.charAt(offset++);
            if (c == '\r' || c == '\n') {
                if (c == '\r' && peek() == '\n') offset++;
                lineStart = offset;
                line++;
                if (grouping == 0) return new Token(Kind.SYMBOL, "\n", line - 1, column);
                continue;
            }
            if (Character.isWhitespace(c)) continue;
            if (c == '/' && peek() == '/') {
                while (offset < source.length() && peek() != '\r' && peek() != '\n') offset++;
                continue;
            }
            if (++count > 50000) throw error(column, "too many tokens");
            if (c == '"') return new Token(Kind.STRING, string(column), line, column);
            if (c == '_' || Character.isLetter(c)) {
                while (peek() == '_' || Character.isLetterOrDigit(peek())) offset++;
                if (offset - start > 128) throw error(column, "identifier too long");
                String word = source.substring(start, offset);
                return new Token(RESERVED.contains(word) ? Kind.SYMBOL : Kind.NAME, word, line, column);
            }
            if (digit(c)) {
                if (c == '0' && "xXbB".indexOf(peek()) >= 0) {
                    offset++;
                    while (Character.isLetterOrDigit(peek())) offset++;
                } else {
                    while (digit(peek())) offset++;
                    if (peek() == '.' && !source.startsWith("..<", offset)) {
                        offset++;
                        while (digit(peek())) offset++;
                    }
                    if (peek() == 'e' || peek() == 'E') {
                        offset++;
                        if (peek() == '+' || peek() == '-') offset++;
                        while (digit(peek())) offset++;
                    }
                }
                if (offset - start > 256) throw error(column, "number too long");
                return new Token(Kind.NUMBER, source.substring(start, offset), line, column);
            }
            if (c == '(' || c == '[') grouping++;
            if (c == ')' || c == ']') grouping--;
            for (String op : OPERATORS) {
                if (source.startsWith(op, start)) {
                    offset = start + op.length();
                    return new Token(Kind.SYMBOL, op, line, column);
                }
            }
            if ("()[]{}.,;=!~+-*/%<>&^|".indexOf(c) < 0) throw error(column, "unexpected character");
            return new Token(Kind.SYMBOL, String.valueOf(c), line, column);
        }
        return new Token(Kind.END, "", line, offset - lineStart + 1);
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    private String string(int column) {
        StringBuilder value = new StringBuilder();
        while (offset < source.length()) {
            char c = source.charAt(offset++);
            if (c == '"') return value.toString();
            if (c == '\r' || c == '\n') break;
            if (c == '\\') {
                c = peek();
                offset++;
                switch (c) {
                    case 'n': c = '\n'; break;
                    case 't': c = '\t'; break;
                    case '"': case '\\': break;
                    default: throw error(offset - lineStart - 1, "invalid escape");
                }
            }
            value.append(c);
        }
        throw error(column, "unterminated string");
    }
}
