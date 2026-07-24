package com.custompickaxe.utils;

import java.util.LinkedList;

/**
 * Evaluates dynamic formula strings such as "level * 0.1", "* 2", "level * 5".
 *
 * Supported tokens:
 *   - "level" → the player's current enchantment level (as a double)
 *   - "*"     → when a formula starts with "*" it is treated as "base * <rest>"
 *               where base is a context-provided base value (e.g. base tokens)
 *   - numeric literals and standard arithmetic operators (+ - * / % parentheses)
 *
 * This is a self-contained recursive-descent parser — no external script engine
 * is used, so it works on every Java version (Nashorn was removed in Java 15+).
 */
public final class FormulaUtil {

    private FormulaUtil() {}

    /**
     * Evaluate a formula string.
     *
     * @param formula the formula text (may be null or blank)
     * @param level  the player's current enchantment level
     * @param base   a base value used when the formula begins with "*"
     * @return the evaluated result as a double, or 0 if evaluation fails
     */
    public static double evaluate(String formula, int level, double base) {
        if (formula == null || formula.trim().isEmpty()) return 0;
        try {
            String expr = formula.trim();

            // "*" prefix → multiply the provided base by the remainder.
            if (expr.startsWith("*")) {
                String rest = expr.substring(1).trim();
                if (rest.isEmpty()) return base;
                double subValue = new Parser(rest, level, base).parse();
                return base * subValue;
            }

            return new Parser(expr, level, base).parse();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Minimal recursive-descent parser for arithmetic with "level" and "base". */
    private static final class Parser {
        private final LinkedList<Character> tokens;
        private final int level;
        private final double base;

        Parser(String expr, int level, double base) {
            this.tokens = new LinkedList<>();
            for (char c : expr.toCharArray()) {
                if (!Character.isWhitespace(c)) tokens.addLast(c);
            }
            this.level = level;
            this.base = base;
        }

        double parse() {
            double v = exprAddSub();
            if (!tokens.isEmpty()) throw new IllegalStateException("trailing input");
            return v;
        }

        private double exprAddSub() {
            double v = exprMulDiv();
            while (peek() == '+' || peek() == '-') {
                char op = next();
                double rhs = exprMulDiv();
                v = (op == '+') ? v + rhs : v - rhs;
            }
            return v;
        }

        private double exprMulDiv() {
            double v = exprUnary();
            while (peek() == '*' || peek() == '/' || peek() == '%') {
                char op = next();
                double rhs = exprUnary();
                if (op == '*') v *= rhs;
                else if (op == '/') v = (rhs == 0 ? 0 : v / rhs);
                else v = (rhs == 0 ? 0 : v % rhs);
            }
            return v;
        }

        private double exprUnary() {
            if (peek() == '-') { next(); return -exprUnary(); }
            if (peek() == '+') { next(); return exprUnary(); }
            return exprPrimary();
        }

        private double exprPrimary() {
            char c = peek();
            if (c == '(') {
                next();
                double v = exprAddSub();
                if (peek() != ')') throw new IllegalStateException("missing )");
                next();
                return v;
            }
            if (Character.isDigit(c) || c == '.') return number();
            if (Character.isLetter(c)) return identifier();
            throw new IllegalStateException("unexpected: " + c);
        }

        private double number() {
            StringBuilder sb = new StringBuilder();
            while (!tokens.isEmpty()) {
                char c = tokens.peek();
                if (Character.isDigit(c) || c == '.') { sb.append(next()); }
                else break;
            }
            return Double.parseDouble(sb.toString());
        }

        private double identifier() {
            StringBuilder sb = new StringBuilder();
            while (!tokens.isEmpty()) {
                char c = tokens.peek();
                if (Character.isLetterOrDigit(c) || c == '_') { sb.append(next()); }
                else break;
            }
            String name = sb.toString();
            if (name.equalsIgnoreCase("level")) return level;
            if (name.equalsIgnoreCase("base")) return base;
            throw new IllegalStateException("unknown variable: " + name);
        }

        private char peek() { return tokens.isEmpty() ? '\0' : tokens.peek(); }

        private char next() { return tokens.isEmpty() ? '\0' : tokens.remove(); }
    }
}
