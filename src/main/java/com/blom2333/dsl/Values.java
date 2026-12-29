package com.blom2333.dsl;

import java.util.ArrayList;

// Java 8 must round every floating-point operation to binary64.
strictfp final class Values {
    static final int BUDGET = 10_000_000;
    int steps;
    int assertions;
    private int remaining = 1_000_000;

    static final class Sequence {
        final ArrayList<Object> items;
        int readers;

        Sequence(int length) {
            items = new ArrayList<>(length);
        }

        int index(Object key) {
            long index = integer(key);
            if (index < 0 || index >= items.size()) throw new IllegalArgumentException("index out of bounds: " + index);
            return (int) index;
        }
    }

    void charge(int amount) {
        if (amount > BUDGET - steps) throw new IllegalArgumentException("execution budget exhausted");
        steps += amount;
    }

    void allocate(int units) {
        if (units > remaining) throw new IllegalArgumentException("allocation limit exceeded");
        remaining -= units;
    }

    static boolean bool(Object value) {
        if (value instanceof Boolean) return (Boolean) value;
        throw new IllegalArgumentException("expected Bool");
    }

    static long integer(Object value) {
        if (value instanceof Long) return (Long) value;
        throw new IllegalArgumentException("expected Int");
    }

    private static double number(Object value) {
        if (value instanceof Number) return ((Number) value).doubleValue();
        throw new IllegalArgumentException("expected number");
    }

    private static double finite(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("non-finite result");
        return value;
    }

    static Sequence list(Object value) {
        if (value instanceof Sequence) return (Sequence) value;
        throw new IllegalArgumentException("expected list");
    }

    static Object unary(String op, Object value) {
        switch (op) {
            case "!": return !bool(value);
            case "~": return ~integer(value);
            case "-":
                if (value instanceof Long) return -(long) value;
                return -number(value);
            default: throw new AssertionError(op);
        }
    }

    Object binary(String op, Object a, Object b) {
        if (op.equals("==") || op.equals("!=")) {
            boolean equal;
            if (a instanceof Number && b instanceof Number && (a instanceof Double || b instanceof Double)) {
                equal = number(a) == number(b);
            } else {
                if (a instanceof String && b instanceof String) charge(Math.min(((String) a).length(), ((String) b).length()));
                equal = a == b || (a != null && a.equals(b));
            }
            return op.equals("==") == equal;
        }
        if (op.equals("+") && a instanceof String && b instanceof String) {
            int length = ((String) a).length() + ((String) b).length();
            charge(length);
            allocate(length + 1);
            return ((String) a).concat((String) b);
        }
        switch (op) {
            case "&": return integer(a) & integer(b);
            case "|": return integer(a) | integer(b);
            case "^": return integer(a) ^ integer(b);
            case ">>": return integer(a) >> integer(b);
            case ">>>": return integer(a) >>> integer(b);
            case "<<": return integer(a) << integer(b);
            case "div": case "%":
                long x = integer(a), y = integer(b);
                if (y == 0) throw new IllegalArgumentException("division by zero");
                return op.equals("div") ? x / y : x % y;
        }
        // Keep comparisons and arithmetic in long even beyond 2^53.
        if (a instanceof Long && b instanceof Long) {
            long x = (Long) a, y = (Long) b;
            switch (op) {
                case "+": return x + y;
                case "-": return x - y;
                case "*": return x * y;
                case "<": return x < y;
                case ">": return x > y;
                case "<=": return x <= y;
                case ">=": return x >= y;
            }
        }
        double x = number(a), y = number(b);
        switch (op) {
            case "+": return finite(x + y);
            case "-": return finite(x - y);
            case "*": return finite(x * y);
            case "/":
                if (y == 0) throw new IllegalArgumentException("division by zero");
                return finite(x / y);
            case "<": return x < y;
            case ">": return x > y;
            case "<=": return x <= y;
            case ">=": return x >= y;
            default: throw new AssertionError(op);
        }
    }

    static int arity(String name) {
        switch (name) {
            case "push": case "atan2": return 2;
            case "len": case "pop": case "int": case "float": case "sqrt":
            case "sin": case "cos": case "assert": return 1;
            default: return -1;
        }
    }

    Object builtin(String name, Object[] args) {
        Object a = args[0];
        switch (name) {
            case "assert":
                if (!bool(a)) throw new IllegalArgumentException("assertion failed");
                assertions++;
                return null;
            case "len": return (long) list(a).items.size();
            case "push": case "pop":
                Sequence seq = list(a);
                if (seq.readers != 0) throw new IllegalArgumentException("cannot resize list during iteration");
                charge(1);
                if (name.equals("push")) {
                    allocate(1);
                    seq.items.add(args[1]);
                    return null;
                }
                if (seq.items.isEmpty()) throw new IllegalArgumentException("pop from empty list");
                return seq.items.remove(seq.items.size() - 1);
            case "int":
                if (a instanceof Long) return a;
                double n = number(a);
                if (n < -0x1p63 || n >= 0x1p63) throw new IllegalArgumentException("Int out of range");
                return (long) n;
            case "float": return number(a);
            case "sqrt":
                if (number(a) < 0) throw new IllegalArgumentException("negative square root");
                return StrictMath.sqrt(number(a));
            case "sin": return StrictMath.sin(number(a));
            case "cos": return StrictMath.cos(number(a));
            case "atan2": return StrictMath.atan2(number(a), number(args[1]));
            default: throw new AssertionError(name);
        }
    }
}
