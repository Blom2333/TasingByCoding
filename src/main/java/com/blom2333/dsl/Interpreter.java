package com.blom2333.dsl;

import com.blom2333.dsl.Lexer.Token;
import com.blom2333.dsl.Syntax.*;
import com.blom2333.dsl.Values.Sequence;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.blom2333.dsl.Values.*;

final class Interpreter {
    private static final Object UNSET = new Object();

    private static final class Frame {
        final Frame parent;
        final Object[] slots;
        int initialized;

        Frame(Block block, Frame parent) {
            this.parent = parent;
            slots = new Object[block.locals.size()];
            Arrays.fill(slots, UNSET);
        }

        Object[] slots(Expr ref) {
            Frame frame = this;
            for (int n = ref.distance; n > 0; n--) frame = frame.parent;
            return frame.slots;
        }

        void resetLoop() {
            // Declarations run in slot order. A continue may skip most of them.
            Arrays.fill(slots, 0, initialized, UNSET);
            initialized = 0;
        }
    }

    private static final class Instance {
        final ClassDef type;
        final Object[] fields;

        Instance(ClassDef type) {
            this.type = type;
            fields = new Object[type.fields.size()];
            Arrays.fill(fields, UNSET);
        }

        Binding field(String name) {
            Statement field = type.fields.get(name);
            if (field == null) throw new IllegalArgumentException("unknown field " + name);
            return field.binding;
        }
    }

    private final String file;
    private final Syntax program;
    private final Frame globals;
    private final Values values = new Values();
    private final List<Token> calls = new ArrayList<>();
    private Token current;
    private int depth;
    private Instance self;
    private Object returned;

    Interpreter(String file, Syntax program) {
        this.file = file;
        this.program = program;
        globals = newFrame(program.main, null);
    }

    private Frame newFrame(Block block, Frame parent) {
        values.allocate(block.locals.size());
        return new Frame(block, parent);
    }

    TasScript.Result run() {
        try {
            execute(program.main, globals);
            return new TasScript.Result(values.assertions, values.steps);
        } catch (IllegalArgumentException failure) {
            StringBuilder message = new StringBuilder(current.position(file)).append(": ").append(failure.getMessage());
            for (int i = calls.size() - 1; i >= 0; i--) {
                Token call = calls.get(i);
                message.append("\n  at ").append(call.text).append(" (").append(call.position(file)).append(')');
            }
            throw new TasScript.Error(message.toString());
        }
    }

    private void step(Token at) {
        current = at;
        values.charge(1);
    }

    private void enter(Token at) {
        step(at);
        if (++depth > 256) throw new IllegalArgumentException("evaluation depth exceeded");
    }

    // A non-null action propagates a transfer of control to the nearest loop or call.
    private Action execute(Block block, Frame frame) {
        for (Statement st : block.statements) {
            enter(st.at);
            Action flow = statement(st, frame);
            depth--;
            if (flow != null) return flow;
        }
        return null;
    }

    private Action statement(Statement st, Frame frame) {
        switch (st.action) {
            case DECLARE:
                frame.slots[st.binding.slot] = eval(st.value, frame);
                frame.initialized = st.binding.slot + 1;
                break;
            case CALL:
                eval(st.value, frame);
                break;
            case ASSIGN:
                assign(st.target, st.value, frame);
                break;
            case IF:
                Block branch = bool(eval(st.value, frame)) ? st.body : st.otherwise;
                if (branch != null) return execute(branch, newFrame(branch, frame));
                break;
            case WHILE: case FOR:
                return loop(st, frame);
            case RETURN:
                returned = st.value == null ? null : eval(st.value, frame);
                return Action.RETURN;
            case BREAK: case CONTINUE:
                return st.action;
        }
        return null;
    }

    private Action loop(Statement st, Frame frame) {
        Frame local = newFrame(st.body, frame);
        long index = 0, end = 0;
        Sequence sequence = null;
        if (st.action == Action.FOR) {
            Object start = eval(st.value, frame);
            if (st.rangeEnd != null) {
                index = integer(start);
                end = integer(eval(st.rangeEnd, frame));
            } else {
                sequence = list(start);
                sequence.readers++;
                end = sequence.items.size();
            }
        }
        Action result = null;
        while (true) {
            step(st.at);
            if (st.action == Action.WHILE) {
                if (!bool(eval(st.value, frame))) break;
            } else if (index >= end) break;
            local.resetLoop();
            if (st.action == Action.FOR) {
                local.slots[0] = sequence == null ? Long.valueOf(index) : sequence.items.get((int) index);
                index++;
            }
            Action flow = execute(st.body, local);
            if (flow == Action.BREAK) break;
            if (flow == Action.RETURN) {
                result = flow;
                break;
            }
        }
        if (sequence != null) sequence.readers--;
        return result;
    }

    private static Instance instance(Object value) {
        if (value instanceof Instance) return (Instance) value;
        throw new IllegalArgumentException("expected instance");
    }

    private static Object read(Object value, Token at) {
        if (value == UNSET) throw new IllegalArgumentException("uninitialized " + at.text);
        return value;
    }

    private void assign(Expr target, Expr rhs, Frame frame) {
        step(target.at);
        if (target.form == Form.INDEX) {
            Sequence seq = list(eval(target.args[0], frame));
            Object key = eval(target.args[1], frame);
            current = target.at;
            int index = seq.index(key);
            Object value = eval(rhs, frame);
            current = target.at;
            if (index >= seq.items.size()) throw new IllegalArgumentException("assignment index no longer valid");
            seq.items.set(index, value);
            return;
        }
        Object[] slots;
        Binding binding;
        if (target.form == Form.FIELD) {
            Instance owner = instance(eval(target.args[0], frame));
            current = target.at;
            binding = owner.field(target.at.text);
            slots = owner.fields;
        } else {
            binding = target.binding;
            if (binding == null) throw new IllegalArgumentException("read-only " + target.at.text);
            slots = frame.slots(target);
        }
        if (!binding.mutable) throw new IllegalArgumentException("read-only " + target.at.text);
        read(slots[binding.slot], target.at);
        slots[binding.slot] = eval(rhs, frame);
    }

    private Object eval(Expr expr, Frame frame) {
        enter(expr.at);
        Object value = evaluate(expr, frame);
        depth--;
        current = expr.at;
        return value;
    }

    private Object evaluate(Expr expr, Frame frame) {
        Expr[] args = expr.args;
        String name = expr.at.text;
        switch (expr.form) {
            case LITERAL: return expr.literal;
            case SELF: return self;
            case NAME:
                if (expr.binding != null) return read(frame.slots(expr)[expr.binding.slot], expr.at);
                if (name.equals("PI")) return StrictMath.PI;
                throw new IllegalArgumentException("expected call to " + name);
            case LIST:
                values.allocate(8 + args.length);
                values.charge(args.length);
                Sequence seq = new Sequence(args.length);
                for (Expr arg : args) seq.items.add(eval(arg, frame));
                return seq;
            case INDEX:
                Sequence xs = list(eval(args[0], frame));
                Object key = eval(args[1], frame);
                current = expr.at;
                return xs.items.get(xs.index(key));
            case FIELD:
                Instance owner = instance(eval(args[0], frame));
                current = expr.at;
                return read(owner.fields[owner.field(name).slot], expr.at);
            case CALL: return call(expr, frame);
            case UNARY:
                Object value = eval(args[0], frame);
                current = expr.at;
                return unary(name, value);
            case BINARY:
                Object left = eval(args[0], frame);
                if (name.equals("&&")) return bool(left) && bool(eval(args[1], frame));
                if (name.equals("||")) return bool(left) || bool(eval(args[1], frame));
                Object right = eval(args[1], frame);
                current = expr.at;
                return values.binary(name, left, right);
            default: throw new AssertionError(expr.form);
        }
    }

    private Object call(Expr expr, Frame caller) {
        Expr callee = expr.args[0];
        String name = callee.at.text;
        Instance receiver = null;
        ClassDef type = null;
        Function fn;
        int expected;
        if (callee.form == Form.FIELD) {
            receiver = instance(eval(callee.args[0], caller));
            current = callee.at;
            fn = receiver.type.methods.get(name);
            if (fn == null) throw new IllegalArgumentException("unknown method " + name);
            expected = fn.arity;
        } else {
            if (callee.binding != null || name.equals("PI")) throw new IllegalArgumentException("not callable: " + name);
            type = program.classes.get(name);
            fn = type == null ? program.functions.get(name) : type.methods.get("init");
            expected = fn != null ? fn.arity : type != null ? 0 : Values.arity(name);
        }
        if (expr.args.length - 1 != expected)
            throw new IllegalArgumentException(name + " expects " + expected + " argument(s)");
        Object[] args = new Object[expected];
        for (int i = 0; i < expected; i++) args[i] = eval(expr.args[i + 1], caller);
        current = expr.at;
        if (type == null && fn == null) return values.builtin(name, args);

        if (calls.size() >= 64) throw new IllegalArgumentException("call depth exceeded");
        calls.add(expr.at);
        Instance previous = self;
        if (type != null) {
            values.allocate(8 + type.fields.size());
            self = new Instance(type);
            for (Statement field : type.fields.values()) {
                step(field.at);
                self.fields[field.binding.slot] = eval(field.value, globals);
            }
        } else self = receiver;
        Object result = null;
        if (fn != null) {
            Frame local = newFrame(fn.body, globals);
            System.arraycopy(args, 0, local.slots, 0, expected);
            if (execute(fn.body, local) == Action.RETURN) result = returned;
        }
        if (type != null) result = self;
        self = previous;
        calls.remove(calls.size() - 1);
        return result;
    }
}
