package com.blom2333.dsl;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public final class ScriptChecks {
    public static void main(String[] args) throws Exception {
        example("loop", 1);
        example("random", 10);
        example("aim", 6);
        // Independently integrate the selected throw, including the sin/cos conversion.
        String aim = new String(Files.readAllBytes(scriptPath("aim")), StandardCharsets.UTF_8);
        pass(aim + "\nlet yaw = result[0]*PI/180; let pitch = result[1]*PI/180\n"
                + "var vx = -sin(yaw)*cos(pitch)*1.5; var vy = -sin(pitch)*1.5; var vz = cos(yaw)*cos(pitch)*1.5\n"
                + "var x = 0.0; var y = 0.0; var z = -30.0\n"
                + "for t in 0..<result[2] { x = x+vx; y = y+vy; z = z+vz\n"
                + "vx = vx*0.99; vy = vy*0.99-0.03; vz = vz*0.99 }\n"
                + "let error = sqrt(x*x+y*y+z*z) - result[3]; assert(error > -1e-8 && error < 1e-8)", 7);
        pass("assert(true)", 1, 3);
        pass("while false {}", 0, 3);
        pass("for n in 0..<2 {}", 0, 6);
        pass("assert(true || false)", 1, 4);
        pass("assert(false && (1 div 0 == 1) || true)", 1, 6);
        pass("let a = [1, 2]", 0, 6);
        pass("let x = 0xFFFFFFFFFFFFFFFF; assert(x == -1); assert(x >>> 63 == 1)\n"
                + "assert(0b101 << 65 == 10 && ~x == 0 && 1 << -1 == -9223372036854775808)\n"
                + "assert(9223372036854775807 + 1 == 0x8000000000000000)\n"
                + "assert(-9223372036854775808 div -1 == -9223372036854775808)\n"
                + "assert(-7 div 3 == -2 && -7 % 3 == -1 && 3 / 2 == 1.5)\n"
                + "assert(9007199254740992 < 9007199254740993 && 9007199254740993 == 9007199254740992.0)\n"
                + "assert(int(-1.9) == -1 && float(1) == 1e0 && -0.0 == 0.0)", 8);
        pass("\uFEFFlet 数组 = [\r\n1, 2, [3]] // 注释\r\n"
                + "数组[2][0] = 数组[0] +\n 2 * 3; assert(数组[2][0] == 7)\n"
                + "assert(\"\\n\\t\\\"\" + \"\\\\\" == \"\\n\\t\\\"\\\\\")\n"
                + "assert(数组 != [1,2,[7]] && 数组 == 数组 && true != 1 && null == null)", 3);
        pass("let x = 3; if true { let x = 10; assert(f(4) == 72) }\n"
                + "fn f(n) { if n == 0 { return x } else if n < 0 { return } \nelse { return n * f(n-1) } }\n"
                + "fn noop() {} assert(noop() == null && f(-1) == null)", 2);
        pass("var n = 0; let a = [0,1]; fn i() { n = n + 1; return 0 }\n"
                + "fn v() { assert(n == 1); return 2 } a[i()] = v(); assert(n == 1 && a[0] == 2)\n"
                + "for x in a { if x == 2 { a[1] = 7; continue } assert(x == 7); break }\n"
                + "for x in 5..<2 { assert(false) } for x in 0..<n { n = 4; assert(x == 0) }\n"
                + "push(a, a); assert(pop(a) == a)", 5);
        pass("class Box { let xs = []; var x = len(self.xs); fn init(n) { self.x = n }\n"
                + " fn add(n) { push(self.xs, n); return self } }\n"
                + "let a = Box(1); let b = Box(2); assert(a.add(4).xs[0] == 4)\n"
                + "assert(len(b.xs) == 0 && b.x == 2 && a.x == 1 && a != b)", 2);

        fail("let a = 1\na = 2", "2:1: read-only");
        fail("let a = [1]; a[-1] = 3", "index out of bounds");
        fail("let a = [1]; a[0] = pop(a)", "index no longer valid");
        fail("let a = [1]; for x in a { push(a, 1) }", "resize");
        fail("for x in 0..<1 { x = 1 }", "read-only");
        fail("class A { let x = 1 } A().x = 2", "read-only");
        fail("class A { let x = self.y; let y = 1 } A()", "uninitialized y");
        fail("fn f(x) {} f()", "expects 1");
        fail("fn f() { return f() } f()", "call depth");
        fail("fn f() { return x } f(); let x = 2", "uninitialized x");
        fail("for i in 0..<2 { if i == 1 { assert(x) } let x = true }", "uninitialized x");
        fail("fn f() { assert(false) }\nfn g() { f() }\ng()", "1:10: assertion failed", "at f (test.tas:2:10)", "at g (test.tas:3:1)");
        fail("assert(false)\nlet x =", "2:8: expected expression");
        fail("if false { break }", "outside loop");
        fail("return", "outside function");
        fail("let a = 1; var a = 2", "duplicate");
        fail("if 0 {}", "expected Bool");
        fail("let x = 0 || true", "expected Bool");
        fail("let x = 1 div 0", "division by zero");
        fail("let x = 1 / -0.0", "division by zero");
        fail("let x = 1e300 * 1e300", "non-finite");
        fail("let x = int(0x8000000000000000 * -1.0)", "out of range");
        fail("let x = 0x10000000000000000", "out-of-range");
        fail("let x = sqrt(-1)", "negative square root");
        fail("let x = \"\\z\"", "invalid escape");
        fail("let x = " + new String(new char[2000]).replace("\0", "!") + "true", "nesting limit");
        fail("while true {}", "1:7: execution budget");
        fail("var s = \"a\"; while true { s = s + s }", "allocation limit");
        System.out.println("TBC DSL PASS");
    }

    private static Path scriptPath(String name) throws Exception {
        return Paths.get(ScriptChecks.class.getResource("/dsl/" + name + ".tas").toURI());
    }

    private static void example(String name, int assertions) throws Exception {
        TasScript script = TasScript.load(scriptPath(name));
        TasScript.Result first = script.run();
        verify(script.run(), assertions, first.steps);
        verify(first, assertions, first.steps);
        System.out.println(name + ": " + first.assertions + " assertions, " + first.steps + " steps");
    }

    private static void pass(String source, int assertions) {
        pass(source, assertions, -1);
    }

    private static void pass(String source, int assertions, int steps) {
        verify(new TasScript("test.tas", source).run(), assertions, steps);
    }

    private static void verify(TasScript.Result result, int assertions, int steps) {
        if (result.assertions != assertions || (steps >= 0 && result.steps != steps)) {
            throw new AssertionError(result.assertions + " assertions, " + result.steps + " steps");
        }
    }

    private static void fail(String source, String... fragments) {
        try {
            new TasScript("test.tas", source).run();
        } catch (TasScript.Error error) {
            if (!error.getMessage().startsWith("test.tas:")) throw error;
            for (String expected : fragments) {
                if (!error.getMessage().contains(expected)) throw new AssertionError(expected, error);
            }
            return;
        }
        throw new AssertionError("accepted: " + source);
    }
}
