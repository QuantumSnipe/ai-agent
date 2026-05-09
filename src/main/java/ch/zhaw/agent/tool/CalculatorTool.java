package ch.zhaw.agent.tool;

import com.google.gson.JsonObject;

import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;

/**
 * The CalculatorTool class implements the Tool interface and provides functionalities
 * to evaluate mathematical expressions and return the computed result. It supports
 * standard Java mathematical operations, Math.* functions (e.g., Math.sqrt, Math.pow),
 * and constants like Math.PI and Math.E.
 */
public class CalculatorTool implements Tool {

    @Override
    public String getName() {
        return "calculator";
    }

    @Override
    public String getDescription() {
        return "Evaluates a mathematical expression and returns the result. " +
               "Use this for any arithmetic, e.g. '2 + 2', '(15 * 3.14) / 2', 'Math.sqrt(144)'. " +
               "Supports standard Java math operations and Math.* functions.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();
        JsonObject expression = new JsonObject();
        expression.addProperty("type", "string");
        expression.addProperty("description", "The math expression to evaluate, e.g. '(10 + 5) * 3'");
        properties.add("expression", expression);

        schema.add("properties", properties);

        com.google.gson.JsonArray required = new com.google.gson.JsonArray();
        required.add("expression");
        schema.add("required", required);

        return schema;
    }

    @Override
    public String execute(JsonObject input) {
        String expr = input.get("expression").getAsString();
        try {
            // Use JavaScript engine for safe expression evaluation
            // (Nashorn in Java 11-14, or GraalJS if available)
            // Fallback: we can parse manually, but this is simpler for a demo
            double result = evaluateExpression(expr);
            return String.valueOf(result);
        } catch (Exception e) {
            return "Error evaluating expression '" + expr + "': " + e.getMessage();
        }
    }

    private double evaluateExpression(String expr) throws Exception {
        // Simple recursive descent parser for basic math
        // Handles: +, -, *, /, parentheses, Math.sqrt, Math.pow, etc.
        expr = expr.replaceAll("Math\\.sqrt\\(([^)]+)\\)", "sqrt($1)");
        expr = expr.replaceAll("Math\\.pow\\(([^,]+),([^)]+)\\)", "pow($1,$2)");
        expr = expr.replaceAll("Math\\.PI", String.valueOf(Math.PI));
        expr = expr.replaceAll("Math\\.E", String.valueOf(Math.E));

        return new ExpressionParser(expr).parse();
    }

    /**
     * A utility class for parsing and evaluating mathematical expressions from string input.
     * Supports basic arithmetic operations, parentheses for grouping, and mathematical functions.
     */
    private static class ExpressionParser {
        private final String input;
        private int pos = 0;

        ExpressionParser(String input) {
            this.input = input.replaceAll("\\s+", "");
        }

        double parse() throws Exception {
            double result = parseExpression();
            if (pos < input.length()) {
                throw new Exception("Unexpected character: " + input.charAt(pos));
            }
            return result;
        }

        private double parseExpression() throws Exception {
            double left = parseTerm();
            while (pos < input.length() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
                char op = input.charAt(pos++);
                double right = parseTerm();
                left = (op == '+') ? left + right : left - right;
            }
            return left;
        }

        private double parseTerm() throws Exception {
            double left = parseUnary();
            while (pos < input.length() && (input.charAt(pos) == '*' || input.charAt(pos) == '/')) {
                char op = input.charAt(pos++);
                double right = parseUnary();
                left = (op == '*') ? left * right : left / right;
            }
            return left;
        }

        private double parseUnary() throws Exception {
            if (pos < input.length() && input.charAt(pos) == '-') {
                pos++;
                return -parsePrimary();
            }
            return parsePrimary();
        }

        private double parsePrimary() throws Exception {
            if (pos < input.length() && input.charAt(pos) == '(') {
                pos++; // skip '('
                double result = parseExpression();
                if (pos < input.length() && input.charAt(pos) == ')') {
                    pos++; // skip ')'
                }
                return result;
            }

            // Handle function calls like sqrt(...), pow(...)
            if (pos < input.length() && Character.isLetter(input.charAt(pos))) {
                return parseFunction();
            }

            return parseNumber();
        }

        private double parseFunction() throws Exception {
            StringBuilder name = new StringBuilder();
            while (pos < input.length() && Character.isLetter(input.charAt(pos))) {
                name.append(input.charAt(pos++));
            }
            if (pos < input.length() && input.charAt(pos) == '(') {
                pos++; // skip '('
                double arg1 = parseExpression();
                if (name.toString().equals("sqrt")) {
                    if (pos < input.length() && input.charAt(pos) == ')') pos++;
                    return Math.sqrt(arg1);
                } else if (name.toString().equals("pow")) {
                    if (pos < input.length() && input.charAt(pos) == ',') pos++;
                    double arg2 = parseExpression();
                    if (pos < input.length() && input.charAt(pos) == ')') pos++;
                    return Math.pow(arg1, arg2);
                } else if (name.toString().equals("abs")) {
                    if (pos < input.length() && input.charAt(pos) == ')') pos++;
                    return Math.abs(arg1);
                }
            }
            throw new Exception("Unknown function: " + name);
        }

        private double parseNumber() throws Exception {
            int start = pos;
            while (pos < input.length() && (Character.isDigit(input.charAt(pos)) || input.charAt(pos) == '.')) {
                pos++;
            }
            if (start == pos) {
                throw new Exception("Expected number at position " + pos);
            }
            return Double.parseDouble(input.substring(start, pos));
        }
    }
}
