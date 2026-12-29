package com.blom2333.dsl;

import com.blom2333.dsl.Lexer.Kind;
import com.blom2333.dsl.Lexer.Token;
import com.blom2333.dsl.Syntax.*;

import java.util.ArrayList;
import java.util.List;

final class Parser {
    private final String file;
    private final Lexer lexer;
    private final Syntax program = new Syntax();
    private final List<Runnable> checks = new ArrayList<>();
    private Token token;
    private Block scope = program.main;
    private int loops, nesting;
    private boolean inFunction, inClass, initializer;

    Parser(String file, String source) {
        this.file = file;
        lexer = new Lexer(file, source);
        token = lexer.next();
    }

    Syntax parse() {
        separators();
        while (token.kind != Kind.END) {
            if (take("fn")) function(null);
            else if (take("class")) classDefinition();
            else if (is("import") || is("export")) throw error(token, "only single-file scripts are supported");
            else statement();
            separators();
        }
        // Resolve after parsing, so declarations can be referenced before their definition.
        for (Runnable check : checks) check.run();
        return program;
    }

    private TasScript.Error error(Token at, String reason) {
        return new TasScript.Error(at.position(file) + ": " + reason);
    }

    private Token advance() {
        Token old = token;
        token = lexer.next();
        return old;
    }

    private boolean is(String text) {
        return token.kind == Kind.SYMBOL && token.text.equals(text);
    }

    private boolean take(String text) {
        if (!is(text)) return false;
        advance();
        return true;
    }

    private void expect(String text) {
        if (!take(text)) throw error(token, "expected '" + text + "'");
    }

    private Token name() {
        if (token.kind != Kind.NAME) throw error(token, "expected identifier");
        return advance();
    }

    private void lines() {
        while (take("\n")) { }
    }

    private void separators() {
        while (take("\n") || take(";")) { }
    }

    private boolean atEnd() {
        return is("\n") || is(";") || is("}") || token.kind == Kind.END;
    }

    private void end() {
        if (!atEnd()) throw error(token, "expected newline or ';'");
    }

    private void enter() {
        if (++nesting > 96) throw error(token, "syntax nesting limit exceeded");
    }

    private boolean callable(String name) {
        return program.functions.containsKey(name) || program.classes.containsKey(name)
                || Values.arity(name) >= 0;
    }

    private void unique(Token name, ClassDef owner) {
        String key = name.text;
        boolean used = owner != null ? owner.fields.containsKey(key) || owner.methods.containsKey(key)
                : scope.locals.containsKey(key) || (scope == program.main && (callable(key) || key.equals("PI")));
        if (used) throw error(name, "duplicate name " + key);
    }

    private Binding declare(Token name, boolean mutable) {
        unique(name, null);
        if (scope.locals.size() >= 1024) throw error(name, "too many bindings in block");
        Binding binding = new Binding(scope.locals.size(), mutable);
        scope.locals.put(name.text, binding);
        return binding;
    }

    private void classDefinition() {
        Token name = name();
        unique(name, null);
        ClassDef type = new ClassDef();
        program.classes.put(name.text, type);
        inClass = true;
        lines();
        expect("{");
        separators();
        while (!take("}")) {
            if (take("fn")) {
                function(type);
            } else {
                if (!is("let") && !is("var")) throw error(token, "expected field or method");
                boolean mutable = advance().text.equals("var");
                Token field = name();
                unique(field, type);
                Statement st = new Statement(field, Action.DECLARE);
                st.binding = new Binding(type.fields.size(), mutable);
                expect("=");
                lines();
                st.value = expression();
                end();
                type.fields.put(field.text, st);
            }
            separators();
        }
        inClass = false;
    }

    private void function(ClassDef owner) {
        Token name = name();
        unique(name, owner);
        scope = new Block(program.main);
        expect("(");
        if (!is(")")) {
            do { declare(name(), true); } while (take(","));
        }
        expect(")");
        Function fn = new Function(scope, scope.locals.size());
        if (owner == null) program.functions.put(name.text, fn);
        else owner.methods.put(name.text, fn);
        inFunction = true;
        initializer = owner != null && name.text.equals("init");
        body();
        inFunction = initializer = false;
        scope = program.main;
    }

    private void body() {
        enter();
        lines();
        expect("{");
        separators();
        while (!take("}")) {
            if (token.kind == Kind.END) throw error(token, "expected '}'");
            statement();
            separators();
        }
        nesting--;
    }

    private Block block(Token loopVariable) {
        Block block = new Block(scope);
        scope = block;
        if (loopVariable != null) declare(loopVariable, false);
        body();
        scope = block.parent;
        return block;
    }

    private void statement() {
        Token at = token;
        Statement st;
        if (is("let") || is("var")) {
            boolean mutable = advance().text.equals("var");
            st = new Statement(at, Action.DECLARE);
            st.binding = declare(name(), mutable);
            expect("=");
            lines();
            st.value = expression();
        } else if (take("if")) {
            st = new Statement(at, Action.IF);
            st.value = expression();
            st.body = block(null);
            lines();
            if (take("else")) {
                lines();
                if (is("if")) {
                    enter();
                    st.otherwise = new Block(scope);
                    scope = st.otherwise;
                    statement();
                    scope = scope.parent;
                    nesting--;
                } else st.otherwise = block(null);
            }
        } else if (is("while") || is("for")) {
            boolean iterate = advance().text.equals("for");
            st = new Statement(at, iterate ? Action.FOR : Action.WHILE);
            Token variable = null;
            if (iterate) {
                variable = name();
                expect("in");
            }
            st.value = expression();
            if (iterate && take("..<")) {
                lines();
                st.rangeEnd = expression();
            }
            loops++;
            st.body = block(variable);
            loops--;
        } else if (is("break") || is("continue")) {
            if (loops == 0) throw error(at, at.text + " outside loop");
            st = new Statement(at, advance().text.equals("break") ? Action.BREAK : Action.CONTINUE);
        } else if (take("return")) {
            if (!inFunction) throw error(at, "return outside function");
            st = new Statement(at, Action.RETURN);
            if (!atEnd()) {
                if (initializer) throw error(at, "init cannot return a value");
                st.value = expression();
            }
        } else {
            Expr left = expression();
            if (take("=")) {
                if (left.form != Form.NAME && left.form != Form.FIELD && left.form != Form.INDEX)
                    throw error(at, "invalid assignment target");
                st = new Statement(at, Action.ASSIGN);
                st.target = left;
                lines();
                st.value = expression();
            } else {
                if (left.form != Form.CALL) throw error(at, "expected assignment or call");
                st = new Statement(at, Action.CALL);
                st.value = left;
            }
        }
        if (st.body == null) end();
        scope.statements.add(st);
    }

    private static int precedence(Token op) {
        if (op.kind != Kind.SYMBOL) return 0;
        switch (op.text) {
            case "||": return 1;
            case "&&": return 2;
            case "|": return 3;
            case "^": return 4;
            case "&": return 5;
            case "==": case "!=": return 6;
            case "<": case ">": case "<=": case ">=": return 7;
            case "<<": case ">>": case ">>>": return 8;
            case "+": case "-": return 9;
            case "*": case "/": case "div": case "%": return 10;
            default: return 0;
        }
    }

    private Expr expression() {
        return expression(1);
    }

    private Expr expression(int minimum) {
        enter();
        Expr left = prefix();
        while (precedence(token) >= minimum) {
            Token op = advance();
            lines();
            left = new Expr(op, Form.BINARY, left, expression(precedence(op) + 1));
        }
        nesting--;
        if (left.height > 96) throw error(left.at, "expression too deep");
        return left;
    }

    private Expr prefix() {
        Token at = token;
        Expr expr;
        if (is("-") || is("!") || is("~")) {
            advance();
            if (at.text.equals("-") && token.kind == Kind.NUMBER && token.text.equals("9223372036854775808")) {
                advance();
                expr = new Expr(at, Form.LITERAL);
                expr.literal = Long.MIN_VALUE;
            } else return new Expr(at, Form.UNARY, expression(11));
        } else if (take("(")) {
            expr = expression();
            expect(")");
        } else if (take("[")) {
            expr = arguments(at, null, "]");
        } else if (take("self")) {
            if (!inClass) throw error(at, "self outside class");
            expr = new Expr(at, Form.SELF);
        } else if (token.kind == Kind.NAME) {
            expr = new Expr(advance(), Form.NAME);
            Block here = scope;
            Expr ref = expr;
            checks.add(() -> resolve(here, ref));
        } else if (token.kind == Kind.STRING || token.kind == Kind.NUMBER || is("null") || is("true") || is("false")) {
            expr = new Expr(advance(), Form.LITERAL);
            if (at.kind == Kind.STRING) expr.literal = at.text;
            else if (at.kind == Kind.NUMBER) expr.literal = number(at);
            else if (!at.text.equals("null")) expr.literal = Boolean.valueOf(at.text);
        } else throw error(at, "expected expression");

        while (true) {
            Token op = token;
            if (take("[")) {
                expr = new Expr(op, Form.INDEX, expr, expression());
                expect("]");
            } else if (take(".")) {
                expr = new Expr(name(), Form.FIELD, expr);
            } else if (take("(")) {
                if (expr.form != Form.NAME && expr.form != Form.FIELD) throw error(op, "expected function or method");
                expr = arguments(expr.at, expr, ")");
            } else return expr;
        }
    }

    private Expr arguments(Token at, Expr callee, String close) {
        List<Expr> args = new ArrayList<>();
        if (callee != null) args.add(callee);
        if (!is(close)) {
            do { args.add(expression()); } while (take(","));
        }
        expect(close);
        return new Expr(at, callee == null ? Form.LIST : Form.CALL, args.toArray(new Expr[0]));
    }

    private void resolve(Block block, Expr ref) {
        String name = ref.at.text;
        while (block != null) {
            ref.binding = block.locals.get(name);
            if (ref.binding != null) return;
            ref.distance++;
            block = block.parent;
        }
        if (!name.equals("PI") && !callable(name)) throw error(ref.at, "unknown name " + name);
    }

    private Number number(Token at) {
        String s = at.text;
        try {
            if (s.startsWith("0x") || s.startsWith("0X")) return Long.parseUnsignedLong(s.substring(2), 16);
            if (s.startsWith("0b") || s.startsWith("0B")) return Long.parseUnsignedLong(s.substring(2), 2);
            if (s.indexOf('.') < 0 && s.indexOf('e') < 0 && s.indexOf('E') < 0) return Long.valueOf(s);
            double value = Double.parseDouble(s);
            if (Double.isFinite(value)) return value;
        } catch (NumberFormatException ignored) {
            // Report the source location for malformed and out-of-range literals alike.
        }
        throw error(at, "invalid or out-of-range number");
    }
}
