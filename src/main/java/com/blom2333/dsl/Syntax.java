package com.blom2333.dsl;

import com.blom2333.dsl.Lexer.Token;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Syntax {
    final Block main = new Block(null);
    final Map<String, Function> functions = new HashMap<>();
    final Map<String, ClassDef> classes = new HashMap<>();

    static final class Binding {
        final int slot;
        final boolean mutable;

        Binding(int slot, boolean mutable) {
            this.slot = slot;
            this.mutable = mutable;
        }
    }

    static final class Block {
        final Block parent;
        final Map<String, Binding> locals = new HashMap<>();
        final List<Statement> statements = new ArrayList<>();

        Block(Block parent) {
            this.parent = parent;
        }
    }

    static final class Function {
        final Block body;
        final int arity;

        Function(Block body, int arity) {
            this.body = body;
            this.arity = arity;
        }
    }

    static final class ClassDef {
        final Map<String, Statement> fields = new LinkedHashMap<>();
        final Map<String, Function> methods = new HashMap<>();
    }

    enum Action { DECLARE, ASSIGN, CALL, IF, WHILE, FOR, BREAK, CONTINUE, RETURN }

    static final class Statement {
        final Token at;
        final Action action;
        Binding binding;
        Expr target, value, rangeEnd;
        Block body, otherwise;

        Statement(Token at, Action action) {
            this.at = at;
            this.action = action;
        }
    }

    enum Form { LITERAL, NAME, SELF, LIST, INDEX, FIELD, CALL, UNARY, BINARY }

    static final class Expr {
        final Token at;
        final Form form;
        final Expr[] args;
        final int height;
        Object literal;
        Binding binding;
        int distance;

        Expr(Token at, Form form, Expr... args) {
            this.at = at;
            this.form = form;
            this.args = args;
            int max = 0;
            for (Expr arg : args) max = Math.max(max, arg.height);
            height = max + 1;
        }
    }
}
